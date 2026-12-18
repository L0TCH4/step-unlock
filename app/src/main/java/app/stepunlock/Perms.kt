package app.stepunlock

import android.app.AppOpsManager
import android.content.Context
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

object Perms {
    fun usage(c: Context): Boolean =
        c.getSystemService(AppOpsManager::class.java)
            .checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName) ==
            AppOpsManager.MODE_ALLOWED

    fun overlay(c: Context) = Settings.canDrawOverlays(c)
    fun notifications(c: Context) = NotificationManagerCompat.from(c).areNotificationsEnabled()
}
