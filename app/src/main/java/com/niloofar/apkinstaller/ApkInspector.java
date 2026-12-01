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
            PackageManager pm = context.getPackageManager();
            int flags = 0;
            if (Build.VERSION.SDK_INT >= 28) flags |= PackageManager.GET_SIGNING_CERTIFICATES;
            else flags |= PackageManager.GET_SIGNATURES;
            PackageInfo pi = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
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
            info.signingDigestHex = signingDigest(pi);
        } catch (Throwable t) {
            info.error = t.getClass().getName() + ": " + t.getMessage();
        }
        return info;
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
