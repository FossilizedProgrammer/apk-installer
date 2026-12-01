package com.niloofar.apkinstaller;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.net.Uri;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Reads APK metadata and compares it with an already-installed package to give
 * actionable diagnostics before/after install failures.
 */
public final class ApkInspector {
    public static final class ApkInfo {
        String packageName;
        String versionName;
        long versionCode;
        int minSdk = -1;
        int targetSdk = -1;
        String signingDigestHex;
        long fileSize = -1;
        String error;
        boolean isSplit;
        int splitCount;
    }

    private ApkInspector() {
    }

    public static ApkInfo inspectUri(Context context, Uri uri) {
        File tmp = null;
        try {
            tmp = copyToCache(context, uri);
            return inspectFile(context, tmp);
        } catch (Throwable t) {
            ApkInfo info = new ApkInfo();
            info.error = t.getClass().getName() + ": " + t.getMessage();
            return info;
        } finally {
            if (tmp != null) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        }
    }

    public static ApkInfo inspectFile(Context context, File apk) {
        ApkInfo info = new ApkInfo();
        try {
            info.fileSize = apk.length();
            if (isSplitApks(apk)) {
                info.isSplit = true;
                info.splitCount = countApks(apk);
                File base = extractBaseApk(context, apk);
                try {
                    ApkInfo baseInfo = inspectSingleApk(context, base);
                    info.packageName = baseInfo.packageName;
                    info.versionName = baseInfo.versionName;
                    info.versionCode = baseInfo.versionCode;
                    info.minSdk = baseInfo.minSdk;
                    info.targetSdk = baseInfo.targetSdk;
                    info.signingDigestHex = baseInfo.signingDigestHex;
                    info.error = baseInfo.error;
                } finally {
                    //noinspection ResultOfMethodCallIgnored
                    base.delete();
                }
                return info;
            }
            return inspectSingleApk(context, apk);
        } catch (Throwable t) {
            info.error = t.getClass().getName() + ": " + t.getMessage();
            return info;
        }
    }

    private static ApkInfo inspectSingleApk(Context context, File apk) {
        ApkInfo info = new ApkInfo();
        try {
            info.fileSize = apk.length();
            PackageManager pm = context.getPackageManager();
            // Parse the manifest with no signature flags first. This keeps metadata
            // readable even for APKs signed only with schemes the running Android
            // version cannot verify (e.g. v3-only APKs on Android 8.x).
            PackageInfo pi = pm.getPackageArchiveInfo(apk.getAbsolutePath(), 0);
            if (pi == null) {
                info.error = context.getString(R.string.apk_unreadable);
                return info;
            }
            if (pi.applicationInfo != null) {
                pi.applicationInfo.sourceDir = apk.getAbsolutePath();
                pi.applicationInfo.publicSourceDir = apk.getAbsolutePath();
            }
            info.packageName = pi.packageName;
            info.versionName = pi.versionName;
            info.versionCode = getVersionCode(pi);
            if (pi.applicationInfo != null) {
                info.minSdk = pi.applicationInfo.minSdkVersion;
                info.targetSdk = pi.applicationInfo.targetSdkVersion;
            }
            // Signatures are read separately; on older Android versions this may
            // fail for v3-only APKs, which is reported but does not block metadata.
            try {
                int flags = 0;
                if (Build.VERSION.SDK_INT >= 28) flags |= PackageManager.GET_SIGNING_CERTIFICATES;
                else flags |= PackageManager.GET_SIGNATURES;
                PackageInfo piSig = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
                if (piSig != null) {
                    info.signingDigestHex = signingDigest(piSig);
                } else {
                    info.signingDigestHex = "(unavailable on this Android version)";
                }
            } catch (Throwable t) {
                info.signingDigestHex = "(signature-read-failed: " + t.getMessage() + ")";
            }
        } catch (Throwable t) {
            info.error = t.getClass().getName() + ": " + t.getMessage();
        }
        return info;
    }

    private static boolean isSplitApks(File f) {
        String name = f.getName().toLowerCase();
        if (name.endsWith(".apks")) return true;
        try (ZipFile zf = new ZipFile(f)) {
            return zf.getEntry("base.apk") != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static int countApks(File apks) {
        int n = 0;
        try (ZipFile zf = new ZipFile(apks)) {
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                if (en.nextElement().getName().toLowerCase().endsWith(".apk")) n++;
            }
        } catch (Throwable ignored) {
        }
        return n;
    }

    private static File extractBaseApk(Context context, File apks) throws java.io.IOException {
        try (ZipFile zf = new ZipFile(apks)) {
            ZipEntry e = zf.getEntry("base.apk");
            if (e == null) {
                Enumeration<? extends ZipEntry> en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry cand = en.nextElement();
                    if (cand.getName().toLowerCase().endsWith(".apk")) { e = cand; break; }
                }
            }
            if (e == null) throw new java.io.IOException("no base apk found in split bundle");
            File out = File.createTempFile("base-", ".apk", context.getCacheDir());
            try (InputStream in = zf.getInputStream(e);
                 FileOutputStream fos = new FileOutputStream(out)) {
                byte[] buf = new byte[8192];
                int r;
                while ((r = in.read(buf)) >= 0) fos.write(buf, 0, r);
                fos.flush();
            }
            return out;
        }
    }

    public static void logApkInfo(Context context, ApkInfo info) {
        if (info == null) return;
        if (info.error != null) {
            InstallLog.w(context, context.getString(R.string.log_inspection_prefix, info.error));
            return;
        }
        InstallLog.i(context, context.getString(R.string.log_package, info.packageName));
        InstallLog.i(context, context.getString(R.string.log_versions, info.versionName, info.versionCode));
        InstallLog.i(context, context.getString(R.string.log_sdk, info.minSdk,
                info.targetSdk, Build.VERSION.SDK_INT));
        InstallLog.i(context, context.getString(R.string.log_apk_size, info.fileSize));
        InstallLog.i(context, context.getString(R.string.log_apk_signature, info.signingDigestHex));
        if (info.isSplit) {
            InstallLog.i(context, context.getString(R.string.log_split_count, info.splitCount));
        }
        if (info.signingDigestHex != null && info.signingDigestHex.startsWith("(")) {
            InstallLog.w(context, context.getString(R.string.log_signature_unavailable,
                    info.signingDigestHex));
        }
        if (info.minSdk > Build.VERSION.SDK_INT) {
            InstallLog.w(context, context.getString(R.string.log_min_sdk_warning,
                    info.minSdk, Build.VERSION.SDK_INT));
        }
    }

    public static void logInstalledComparison(Context context, ApkInfo apk) {
        if (apk == null || apk.packageName == null) return;
        PackageManager pm = context.getPackageManager();
        try {
            int flags = 0;
            if (Build.VERSION.SDK_INT >= 28) flags |= PackageManager.GET_SIGNING_CERTIFICATES;
            else flags |= PackageManager.GET_SIGNATURES;
            PackageInfo installed = pm.getPackageInfo(apk.packageName, flags);
            long installedVc = getVersionCode(installed);
            String installedSig = signingDigest(installed);
            InstallLog.i(context, context.getString(R.string.log_installed_exists,
                    installed.versionName, installedVc));
            InstallLog.i(context, context.getString(R.string.log_installed_signature, installedSig));
            if (apk.signingDigestHex != null && installedSig != null
                    && !apk.signingDigestHex.equals(installedSig)) {
                InstallLog.w(context, context.getString(R.string.log_signature_mismatch));
            }
            if (installedVc > apk.versionCode) {
                InstallLog.w(context, context.getString(R.string.log_downgrade,
                        installedVc, apk.versionCode));
            }
        } catch (PackageManager.NameNotFoundException e) {
            InstallLog.i(context, context.getString(R.string.log_not_installed, apk.packageName));
        } catch (Throwable t) {
            InstallLog.w(context, context.getString(R.string.log_installed_read_failed, String.valueOf(t)));
        }
    }

    private static long getVersionCode(PackageInfo pi) {
        if (Build.VERSION.SDK_INT >= 28) {
            return pi.getLongVersionCode();
        }
        return pi.versionCode;
    }

    private static String signingDigest(PackageInfo pi) {
        try {
            Signature[] sigs = null;
            if (Build.VERSION.SDK_INT >= 28) {
                SigningInfo si = pi.signingInfo;
                if (si != null) {
                    sigs = si.hasMultipleSigners() ? si.getApkContentsSigners() : si.getSigningCertificateHistory();
                }
            }
            if (sigs == null) {
                sigs = pi.signatures;
            }
            if (sigs == null || sigs.length == 0) return "(no-signature)";
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(sigs[0].toByteArray());
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) sb.append(String.format("%02X", b));
            if (sigs.length > 1) sb.append(" (+").append(sigs.length - 1).append(" more)");
            return sb.toString();
        } catch (Throwable t) {
            return "(signing-read-failed: " + t.getMessage() + ")";
        }
    }

    private static File copyToCache(Context context, Uri uri) throws Exception {
        File dir = new File(context.getCacheDir(), "apk-inspect");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        File out = File.createTempFile("inspect-", ".apk", dir);
        try (InputStream in = context.getContentResolver().openInputStream(uri);
             FileOutputStream fos = new FileOutputStream(out)) {
            if (in == null) throw new IOException("ContentResolver.openInputStream returned null for " + uri);
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) >= 0) {
                fos.write(buf, 0, r);
            }
            fos.flush();
        }
        return out;
    }
}
