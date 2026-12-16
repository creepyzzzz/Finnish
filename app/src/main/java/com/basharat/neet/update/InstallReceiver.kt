package com.basharat.neet.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.basharat.neet.AppGraph

/**
 * v0.18.0: result of the update's PackageInstaller session. PENDING_USER_ACTION = show the system's "Update this
 * app?" dialog (the app is in front: the user just tapped Update). SUCCESS replaces the app (the process ends).
 * Anything else goes back to the sheet as a plain message.
 */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirm: Intent? = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            } else {
                @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
            }
            if (confirm != null) {
                runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    .onFailure { AppGraph.get(context).updater.onInstallFinished(PackageInstaller.STATUS_FAILURE, it.message) }
            }
            return
        }
        if (status == PackageInstaller.STATUS_SUCCESS) return
        AppGraph.get(context).updater.onInstallFinished(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }
}
