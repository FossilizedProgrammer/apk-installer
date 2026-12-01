package com.niloofar.apkinstaller;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.format.Formatter;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int REQ_PICK = 1001;
    private static final int REQ_UNKNOWN_SOURCES = 1002;

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private Button btnLanguage;
    private Button btnPick;
    private Button btnInstall;
    private Button btnPermission;
    private Button btnShare;
    private Button btnCopy;
    private Button btnClear;
    private TextView tvFile;
    private TextView tvStatus;
    private TextView tvLog;

    private File selectedApk;
    private String selectedName;
    private ApkInspector.ApkInfo selectedInfo;
    private boolean installing;
    private Runnable installTimeout;
    private Runnable installPoller;

    private final BroadcastReceiver resultReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (InstallResultReceiver.ACTION_RESULT.equals(intent.getAction())) {
                if (installTimeout != null) {
                    main.removeCallbacks(installTimeout);
                    installTimeout = null;
                }
                if (installPoller != null) {
                    main.removeCallbacks(installPoller);
                    installPoller = null;
                }
                installing = false;
                btnInstall.setEnabled(selectedApk != null && canInstallPackages());
                refreshLog();
                tvStatus.setText(R.string.status_result_updated);
            }
        }
    };

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        btnLanguage = findViewById(R.id.btnLanguage);
        btnPick = findViewById(R.id.btnPick);
        btnInstall = findViewById(R.id.btnInstall);
        btnPermission = findViewById(R.id.btnPermission);
        btnShare = findViewById(R.id.btnShare);
        btnCopy = findViewById(R.id.btnCopy);
        btnClear = findViewById(R.id.btnClear);
        tvFile = findViewById(R.id.tvFile);
        tvStatus = findViewById(R.id.tvStatus);
        tvLog = findViewById(R.id.tvLog);

        updateLanguageButton();
        btnLanguage.setOnClickListener(v -> showLanguageDialog());

        InstallLog.setListener(text -> main.post(() -> {
            tvLog.setText(text.isEmpty()
                    ? getString(R.string.no_log_yet) : text);
            boolean has = InstallLog.hasLog();
            btnShare.setEnabled(has);
            btnCopy.setEnabled(has);
            btnClear.setEnabled(has);
        }));

        btnPick.setOnClickListener(v -> pickApk());
        btnInstall.setOnClickListener(v -> startInstall());
        btnPermission.setOnClickListener(v -> openUnknownSourcesSettings());
        btnShare.setOnClickListener(v -> startActivity(InstallLog.shareIntent(this)));
        btnCopy.setOnClickListener(v -> {
            InstallLog.copyToClipboard(this);
            Toast.makeText(this, R.string.log_copied, Toast.LENGTH_SHORT).show();
        });
        btnClear.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(R.string.clear_log_title)
                .setMessage(R.string.clear_log_message)
                .setPositiveButton(R.string.yes, (d, w) -> {
                    InstallLog.clear(this);
                    Toast.makeText(this, R.string.log_cleared, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.no, null)
                .show());

        handleIntent(getIntent());
        refreshPermissionUi();
        refreshLog();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(InstallResultReceiver.ACTION_RESULT);
        // This broadcast is internal to our own package. Android 13+ requires the
        // exported flag for dynamically registered receivers.
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(resultReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(resultReceiver, filter);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        try {
            unregisterReceiver(resultReceiver);
        } catch (IllegalArgumentException ignored) {
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshPermissionUi();
        refreshLog();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (installTimeout != null) main.removeCallbacks(installTimeout);
        if (installPoller != null) main.removeCallbacks(installPoller);
        InstallLog.setListener(null);
        io.shutdownNow();
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        Uri uri = null;
        String action = intent.getAction();
        if (Intent.ACTION_VIEW.equals(action)) {
            uri = intent.getData();
        } else if (Intent.ACTION_SEND.equals(action)) {
            Object extra = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (extra instanceof Uri) uri = (Uri) extra;
            if (uri == null && intent.getClipData() != null && intent.getClipData().getItemCount() > 0) {
                uri = intent.getClipData().getItemAt(0).getUri();
            }
        }
        if (uri != null) {
            loadApk(uri);
        }
    }

    private void pickApk() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/vnd.android.package-archive",
                "application/octet-stream",
                "application/zip"
        });
        try {
            startActivityForResult(i, REQ_PICK);
        } catch (ActivityNotFoundException e) {
            InstallLog.e(this, getString(R.string.file_picker_missing), e);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK && resultCode == Activity.RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri != null) loadApk(uri);
        } else if (requestCode == REQ_UNKNOWN_SOURCES) {
            refreshPermissionUi();
            if (selectedApk != null && !installing) {
                tvStatus.setText(R.string.status_permission_granted);
            }
        }
    }

    private void loadApk(Uri uri) {
        tvStatus.setText(R.string.reading_apk);
        io.execute(() -> {
            File cache = new File(getCacheDir(), "selected.apk");
            //noinspection ResultOfMethodCallIgnored
            cache.delete();
            String displayName = queryDisplayName(uri);
            if (displayName == null || displayName.isEmpty()) displayName = "selected.apk";
            ApkInspector.ApkInfo info = null;
            String copyError = null;
            try {
                try (InputStream in = getContentResolver().openInputStream(uri);
                     FileOutputStream out = new FileOutputStream(cache)) {
                    if (in == null) throw new IllegalStateException("ContentResolver.openInputStream returned null");
                    byte[] buf = new byte[8192];
                    int r;
                    while ((r = in.read(buf)) >= 0) out.write(buf, 0, r);
                    out.flush();
                }
                info = ApkInspector.inspectFile(this, cache);
            } catch (Throwable t) {
                copyError = t.getClass().getName() + ": " + t.getMessage();
            }

            final File finalCache = cache;
            final String finalName = displayName;
            final ApkInspector.ApkInfo finalInfo = info;
            final String finalError = copyError;
            main.post(() -> {
                if (finalError != null) {
                    selectedApk = null;
                    selectedInfo = null;
                    tvFile.setText(R.string.read_failed);
                    tvStatus.setText(getString(R.string.error_prefix, finalError));
                    InstallLog.e(this, getString(R.string.read_failed_log, finalError), null);
                    return;
                }
                selectedApk = finalCache;
                selectedName = finalName;
                selectedInfo = finalInfo;
                tvFile.setText(getString(R.string.selected_file, finalName,
                        Formatter.formatFileSize(this, finalCache.length())));
                ApkInspector.logApkInfo(this, finalInfo);
                if (finalInfo != null) ApkInspector.logInstalledComparison(this, finalInfo);
                getSharedPreferences("installer", MODE_PRIVATE).edit()
                        .putString("selected_path", finalCache.getAbsolutePath())
                        .putString("selected_name", finalName)
                        .apply();
                if (finalInfo != null && finalInfo.error != null) {
                    tvStatus.setText(getString(R.string.apk_inspect_warning, finalInfo.error));
                } else if (finalInfo != null && finalInfo.minSdk > 0
                        && finalInfo.minSdk > Build.VERSION.SDK_INT) {
                    tvStatus.setText(getString(R.string.apk_incompatible_sdk,
                            finalInfo.minSdk, Build.VERSION.SDK_INT));
                } else if (finalInfo != null && finalInfo.signingDigestHex != null
                        && finalInfo.signingDigestHex.startsWith("(")) {
                    tvStatus.setText(R.string.apk_signature_warning);
                } else {
                    tvStatus.setText(R.string.apk_ready);
                }
                btnInstall.setEnabled(!installing && canInstallPackages());
            });
        });
    }

    private String queryDisplayName(Uri uri) {
        String name = null;
        try (Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) name = c.getString(idx);
            }
        } catch (Throwable ignored) {
        }
        return name;
    }

    private boolean canInstallPackages() {
        if (Build.VERSION.SDK_INT >= 26) {
            return getPackageManager().canRequestPackageInstalls();
        }
        return true;
    }

    private void refreshPermissionUi() {
        boolean allowed = canInstallPackages();
        btnPermission.setVisibility(allowed ? View.GONE : View.VISIBLE);
        btnInstall.setEnabled(selectedApk != null && !installing && allowed);
        if (!allowed) {
            tvStatus.setText(R.string.permission_required);
        }
    }

    private void openUnknownSourcesSettings() {
        Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + getPackageName()));
        try {
            startActivityForResult(intent, REQ_UNKNOWN_SOURCES);
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS));
            } catch (Throwable t) {
                InstallLog.e(this, getString(R.string.open_settings_failed), t);
            }
        }
    }

    private void startInstall() {
        if (selectedApk == null || selectedInfo == null) {
            Toast.makeText(this, R.string.select_apk_first, Toast.LENGTH_SHORT).show();
            return;
        }
        if (installing) return;
        if (!canInstallPackages()) {
            openUnknownSourcesSettings();
            return;
        }

        // Do not hand obviously incompatible/unreadable APKs to the system
        // installer: on some devices that produces an empty install window and
        // no result broadcast, leaving the log without any explanation.
        if (selectedInfo.error != null) {
            tvStatus.setText(getString(R.string.apk_inspect_warning, selectedInfo.error));
            InstallLog.e(this, getString(R.string.apk_inspect_warning, selectedInfo.error), null);
            return;
        }
        if (selectedInfo.minSdk > 0 && selectedInfo.minSdk > Build.VERSION.SDK_INT) {
            tvStatus.setText(getString(R.string.apk_incompatible_sdk,
                    selectedInfo.minSdk, Build.VERSION.SDK_INT));
            InstallLog.w(this, getString(R.string.apk_incompatible_sdk,
                    selectedInfo.minSdk, Build.VERSION.SDK_INT));
            return;
        }

        installing = true;
        btnInstall.setEnabled(false);
        tvStatus.setText(R.string.installing_status);
        getSharedPreferences("installer", MODE_PRIVATE).edit()
                .putString("last_package", selectedInfo.packageName)
                .apply();

        InstallLog.i(this, getString(R.string.install_start));
        InstallLog.i(this, getString(R.string.log_file, selectedName, selectedApk.length()));
        if (selectedInfo != null) {
            InstallLog.i(this, getString(R.string.log_package, selectedInfo.packageName));
            InstallLog.i(this, getString(R.string.log_versions, selectedInfo.versionName,
                    selectedInfo.versionCode));
            InstallLog.i(this, getString(R.string.log_sdk, selectedInfo.minSdk,
                    selectedInfo.targetSdk, Build.VERSION.SDK_INT));
            InstallLog.i(this, getString(R.string.log_apk_signature, selectedInfo.signingDigestHex));
        }
        InstallLog.i(this, getString(R.string.log_device, Build.VERSION.RELEASE,
                Build.VERSION.SDK_INT, Build.MANUFACTURER, Build.MODEL));
        InstallLog.i(this, getString(R.string.log_unknown_sources,
                canInstallPackages() ? getString(R.string.enabled) : getString(R.string.disabled)));

        io.execute(() -> {
            int sessionId = -1;
            try {
                PackageManager pm = getPackageManager();
                PackageInstaller installer = pm.getPackageInstaller();
                PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                        PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                if (selectedInfo != null && selectedInfo.packageName != null) {
                    params.setAppPackageName(selectedInfo.packageName);
                }
                // For split bundles (.apks) the size hint must reflect the total
                // size of the APKs that will be written, not the (compressed)
                // container size. A wrong hint can leave the system installer
                // waiting for data and showing a blank confirmation screen.
                long sizeHint = selectedApk.length();
                if (selectedInfo != null && selectedInfo.isSplit) {
                    long total = 0;
                    try (java.util.zip.ZipFile zf = new java.util.zip.ZipFile(selectedApk)) {
                        java.util.Enumeration<? extends java.util.zip.ZipEntry> en = zf.entries();
                        while (en.hasMoreElements()) {
                            java.util.zip.ZipEntry e = en.nextElement();
                            if (e.getName().toLowerCase().endsWith(".apk") && e.getSize() > 0) {
                                total += e.getSize();
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                    if (total > 0) sizeHint = total;
                }
                if (sizeHint <= 0) sizeHint = -1;
                params.setSize(sizeHint);
                sessionId = installer.createSession(params);
                PackageInstaller.Session session = installer.openSession(sessionId);
                try {
                    if (selectedInfo != null && selectedInfo.isSplit) {
                        try (java.util.zip.ZipFile zf = new java.util.zip.ZipFile(selectedApk)) {
                            java.util.Enumeration<? extends java.util.zip.ZipEntry> en = zf.entries();
                            while (en.hasMoreElements()) {
                                java.util.zip.ZipEntry entry = en.nextElement();
                                if (!entry.getName().toLowerCase().endsWith(".apk")) continue;
                                String entryName = new java.io.File(entry.getName()).getName();
                                long entrySize = entry.getSize();
                                try (InputStream in = zf.getInputStream(entry);
                                     OutputStream out = session.openWrite(entryName, 0,
                                             entrySize > 0 ? entrySize : -1)) {
                                    byte[] buf = new byte[65536];
                                    int r;
                                    while ((r = in.read(buf)) >= 0) out.write(buf, 0, r);
                                    session.fsync(out);
                                }
                                InstallLog.i(this, getString(R.string.log_file, entryName,
                                        entrySize > 0 ? entrySize : 0));
                            }
                        }
                    } else {
                        try (InputStream in = new java.io.FileInputStream(selectedApk);
                             OutputStream out = session.openWrite("base.apk", 0, selectedApk.length())) {
                            byte[] buf = new byte[65536];
                            int r;
                            while ((r = in.read(buf)) >= 0) out.write(buf, 0, r);
                            session.fsync(out);
                        }
                    }
                    Intent resultIntent = new Intent(this, InstallResultReceiver.class);
                    resultIntent.setAction(InstallResultReceiver.ACTION_RESULT);
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                    if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
                    PendingIntent pi = PendingIntent.getBroadcast(this, sessionId, resultIntent, flags);
                    session.commit(pi.getIntentSender());
                    InstallLog.i(this, getString(R.string.log_session_commit, sessionId));
                    final int committedSessionId = sessionId;
                    main.post(() -> {
                        installTimeout = () -> {
                            if (installing) {
                                installing = false;
                                btnInstall.setEnabled(selectedApk != null && canInstallPackages());
                                tvStatus.setText(R.string.install_result_timeout);
                                InstallLog.w(this, getString(R.string.install_result_timeout_log,
                                        committedSessionId));
                            }
                        };
                        main.postDelayed(installTimeout, 60000);

                        // Poll for completion, since the system often does not send
                        // a final result broadcast after the user confirms the
                        // install dialog.
                        final long pollStart = System.currentTimeMillis();
                        installPoller = new Runnable() {
                            @Override
                            public void run() {
                                boolean done = false;
                                if (selectedInfo != null && selectedInfo.packageName != null) {
                                    try {
                                        android.content.pm.PackageInfo pi =
                                                getPackageManager().getPackageInfo(
                                                        selectedInfo.packageName, 0);
                                        long vc = (Build.VERSION.SDK_INT >= 28)
                                                ? pi.getLongVersionCode() : pi.versionCode;
                                        if (vc >= selectedInfo.versionCode) {
                                            done = true;
                                            InstallLog.i(MainActivity.this,
                                                    getString(R.string.install_poll_success,
                                                            selectedInfo.packageName));
                                        }
                                    } catch (PackageManager.NameNotFoundException ignored) {
                                        // Not installed yet.
                                    } catch (Throwable ignored) {
                                    }
                                }
                                long elapsed = System.currentTimeMillis() - pollStart;
                                if (done) {
                                    if (installTimeout != null) {
                                        main.removeCallbacks(installTimeout);
                                        installTimeout = null;
                                    }
                                    installing = false;
                                    btnInstall.setEnabled(selectedApk != null
                                            && canInstallPackages());
                                    tvStatus.setText(R.string.status_result_updated);
                                    refreshLog();
                                    installPoller = null;
                                    return;
                                }
                                if (elapsed >= 60000) {
                                    if (installTimeout != null) {
                                        main.removeCallbacks(installTimeout);
                                        installTimeout = null;
                                    }
                                    // Timeout handled by installTimeout runnable.
                                    installPoller = null;
                                    return;
                                }
                                main.postDelayed(this, 3000);
                            }
                        };
                        main.postDelayed(installPoller, 3000);
                    });
                } finally {
                    session.close();
                }
            } catch (Throwable t) {
                installing = false;
                main.post(() -> {
                    btnInstall.setEnabled(selectedApk != null && canInstallPackages());
                    tvStatus.setText(getString(R.string.install_commit_error, t.getMessage()));
                });
                InstallLog.e(this, getString(R.string.install_commit_error, t.getMessage()), t);
            }
        });
    }

    private void refreshLog() {
        String text = InstallLog.getText();
        tvLog.setText(text.isEmpty() ? getString(R.string.no_log_yet) : text);
        boolean has = InstallLog.hasLog();
        btnShare.setEnabled(has);
        btnCopy.setEnabled(has);
        btnClear.setEnabled(has);
    }

    private void updateLanguageButton() {
        btnLanguage.setText(getString(R.string.language_button,
                LocaleHelper.nativeName(LocaleHelper.getLanguage(this))));
    }

    private void showLanguageDialog() {
        String[] names = new String[LocaleHelper.CODES.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = LocaleHelper.nativeName(LocaleHelper.CODES[i]);
        }
        int checked = LocaleHelper.indexOf(LocaleHelper.getLanguage(this));
        new AlertDialog.Builder(this)
                .setTitle(R.string.language_dialog_title)
                .setSingleChoiceItems(names, checked, (dialog, which) -> {
                    dialog.dismiss();
                    String code = LocaleHelper.CODES[which];
                    if (!code.equals(LocaleHelper.getLanguage(MainActivity.this))) {
                        LocaleHelper.setLanguage(MainActivity.this, code);
                        recreate();
                    }
                })
                .setNegativeButton(R.string.no, null)
                .show();
    }
}