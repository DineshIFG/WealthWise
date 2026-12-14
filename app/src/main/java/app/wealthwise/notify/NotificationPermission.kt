package app.wealthwise.notify

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.wealthwise.WealthWiseApp

/** Notification permission state for the UI, re-read each time the screen comes back (e.g. from system settings). */
class NotificationAccess(val allowed: Boolean, val request: () -> Unit, val openSettings: () -> Unit)

/**
 * On Android 13+ asks for POST_NOTIFICATIONS; older versions need no runtime permission.
 * [onResult] gets whether notifications can now be posted.
 */
@Composable
fun rememberNotificationAccess(onResult: (Boolean) -> Unit = {}): NotificationAccess {
    val context = LocalContext.current
    val notifier = (context.applicationContext as WealthWiseApp).container.budgetNotifier
    val latestOnResult by rememberUpdatedState(onResult)
    var allowed by remember { mutableStateOf(notifier.canPost()) }
    LifecycleResumeEffect(Unit) {
        allowed = notifier.canPost()
        onPauseOrDispose { }
    }
    // After a "Don't allow", Android may not show its dialog again: the next tap opens system settings.
    var denied by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = notifier.canPost()
        if (!allowed) denied = true
        latestOnResult(allowed)
    }
    return NotificationAccess(
        allowed = allowed,
        request = {
            when {
                notifier.canPost() -> { allowed = true; onResult(true) }
                Build.VERSION.SDK_INT >= 33 && !denied -> launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                // Switched off in system settings (or denied before): only the user can turn it on there.
                else -> openAppNotificationSettings(context)
            }
        },
        openSettings = { openAppNotificationSettings(context) },
    )
}

fun openAppNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}
