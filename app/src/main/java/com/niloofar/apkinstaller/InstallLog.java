package com.niloofar.apkinstaller;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Keeps the install log in memory and also mirrors it to a file in cacheDir so
 * the user can share the complete log even after a failure dialog.
 */
public final class InstallLog {
    public interface Listener {
        void onLogChanged(String text);
    }

    private static final StringBuilder LOG = new StringBuilder();
    private static Listener listener;
    private static File logFile;

    private InstallLog() {
    }

    public static synchronized void setListener(Listener l) {
        listener = l;
        if (listener != null) {
            listener.onLogChanged(getText());
        }
    }

    public static synchronized void clear(Context context) {
        LOG.setLength(0);
        logFile = ensureFile(context);
        writeToFile();
        notifyListener();
    }

    public static synchronized void i(Context context, String message) {
        append(context, "INFO", message, null);
    }

    public static synchronized void w(Context context, String message) {
        append(context, "WARN", message, null);
    }

    public static synchronized void e(Context context, String message, Throwable t) {
        append(context, "ERROR", message, t);
    }

    private static void append(Context context, String level, String message, Throwable t) {
        ensureFile(context);
        String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(new Date());
        LOG.append('[').append(ts).append("] [").append(level).append("] ").append(message).append('\n');
        if (t != null) {
            LOG.append("  exception: ").append(t.getClass().getName());
            String msg = t.getMessage();
            if (msg != null && !msg.isEmpty()) {
                LOG.append(": ").append(msg);
            }
            LOG.append('\n');
            for (StackTraceElement el : t.getStackTrace()) {
                LOG.append("    at ").append(el).append('\n');
            }
            Throwable cause = t.getCause();
            while (cause != null) {
                LOG.append("  caused by: ").append(cause.getClass().getName());
                String cmsg = cause.getMessage();
                if (cmsg != null && !cmsg.isEmpty()) {
                    LOG.append(": ").append(cmsg);
                }
                LOG.append('\n');
                for (StackTraceElement el : cause.getStackTrace()) {
                    LOG.append("    at ").append(el).append('\n');
                }
                cause = cause.getCause();
            }
        }
        writeToFile();
        notifyListener();
    }

    private static void notifyListener() {
        if (listener != null) {
            listener.onLogChanged(getText());
        }
    }

    public static synchronized String getText() {
        return LOG.length() == 0 ? "" : LOG.toString();
    }

    public static synchronized boolean hasLog() {
        return LOG.length() > 0;
    }

    public static synchronized File getLogFile(Context context) {
        ensureFile(context);
        writeToFile();
        return logFile;
    }

    public static synchronized void copyToClipboard(Context context) {
        ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("install-log", getText()));
        }
    }

    public static Intent shareIntent(Context context) {
        File f = getLogFile(context);
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.share_log_subject));
        send.putExtra(Intent.EXTRA_TEXT, getText());
        // File is in cache; caller may also save it. We include text so sharing
        // works even without a FileProvider.
        return Intent.createChooser(send, context.getString(R.string.share_log_chooser));
    }

    private static File ensureFile(Context context) {
        if (logFile == null) {
            File dir = new File(context.getCacheDir(), "logs");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            // Use a stable file name so the log survives process death and can be
            // reloaded by a later instance of the app/activity.
            logFile = new File(dir, "install-log.txt");
            // Load any previously persisted log into memory on first use.
            if (LOG.length() == 0 && logFile.exists() && logFile.length() > 0) {
                try (java.io.FileInputStream fis = new java.io.FileInputStream(logFile)) {
                    byte[] buf = new byte[(int) logFile.length()];
                    int off = 0;
                    while (off < buf.length) {
                        int r = fis.read(buf, off, buf.length - off);
                        if (r < 0) break;
                        off += r;
                    }
                    String prev = new String(buf, 0, off, StandardCharsets.UTF_8);
                    if (!prev.isEmpty()) {
                        LOG.append(prev);
                        if (!prev.endsWith("\n")) LOG.append('\n');
                    }
                } catch (IOException ignored) {
                    // Persisted log is best-effort only.
                }
            }
        }
        return logFile;
    }

    private static void writeToFile() {
        if (logFile == null) return;
        try (FileOutputStream out = new FileOutputStream(logFile, false)) {
            out.write(getText().getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
            // Logging must not crash the installer.
        }
    }

    public static String describeStatus(Context context, int status) {
        switch (status) {
            case android.content.pm.PackageInstaller.STATUS_SUCCESS: return context.getString(R.string.status_success_name);
            case android.content.pm.PackageInstaller.STATUS_FAILURE: return context.getString(R.string.status_failure_name);
            case android.content.pm.PackageInstaller.STATUS_FAILURE_BLOCKED: return context.getString(R.string.status_failure_blocked);
            case android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED: return context.getString(R.string.status_failure_aborted);
            case android.content.pm.PackageInstaller.STATUS_FAILURE_INVALID: return context.getString(R.string.status_failure_invalid);
            case android.content.pm.PackageInstaller.STATUS_FAILURE_CONFLICT: return context.getString(R.string.status_failure_conflict);
            case android.content.pm.PackageInstaller.STATUS_FAILURE_STORAGE: return context.getString(R.string.status_failure_storage);
            case android.content.pm.PackageInstaller.STATUS_FAILURE_INCOMPATIBLE: return context.getString(R.string.status_failure_incompatible);
            default: return context.getString(R.string.status_unknown, status);
        }
    }
}
