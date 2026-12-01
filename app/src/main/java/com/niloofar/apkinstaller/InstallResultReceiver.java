package com.niloofar.apkinstaller;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

public class InstallResultReceiver extends BroadcastReceiver {
    public static final String ACTION_RESULT = "com.niloofar.apkinstaller.INSTALL_RESULT";

    @Override
    public void onReceive(Context context, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1);
        String message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        int sessionId = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1);

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirmation = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirmation != null) {
                confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    context.startActivity(confirmation);
                    InstallLog.i(context, context.getString(
                            R.string.status_pending_user_action, sessionId));
                    // Notify the activity so it can reset its "installing" state
                    // and refresh the log UI even while the system dialog is shown.
                    Intent update = new Intent(ACTION_RESULT);
                    update.setPackage(context.getPackageName());
                    context.sendBroadcast(update);
                    return;
                } catch (Throwable t) {
                    InstallLog.w(context, context.getString(
                            R.string.status_pending_open_failed, String.valueOf(t)));
                    // Fall through and treat it as a failure so the user can see the log.
                }
            } else {
                InstallLog.w(context, context.getString(R.string.status_pending_no_intent));
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append(context.getString(R.string.status_result,
                InstallLog.describeStatus(context, status)));
        if (message != null && !message.trim().isEmpty()) {
            sb.append('\n').append(context.getString(
                    R.string.status_system_message, message.trim()));
        }
        sb.append('\n').append(context.getString(R.string.status_session_id, sessionId));
        if (status == PackageInstaller.STATUS_SUCCESS) {
            sb.append('\n').append(context.getString(R.string.status_success));
        } else {
            sb.append('\n').append(context.getString(R.string.status_failure));
            sb.append('\n').append(context.getString(R.string.status_full_log_hint));
        }
        InstallLog.i(context, sb.toString());

        // Try to enrich the log with the installed package version after a success.
        if (status == PackageInstaller.STATUS_SUCCESS) {
            String pkg = context.getSharedPreferences("installer", Context.MODE_PRIVATE)
                    .getString("last_package", null);
            if (pkg != null) {
                try {
                    context.getPackageManager().getPackageInfo(pkg, 0);
                    InstallLog.i(context, context.getString(R.string.status_package_visible, pkg));
                } catch (Throwable t) {
                    InstallLog.w(context, context.getString(
                            R.string.status_package_not_visible, pkg, String.valueOf(t)));
                }
            }
        }

        Intent update = new Intent(ACTION_RESULT);
        update.setPackage(context.getPackageName());
        context.sendBroadcast(update);
    }
}