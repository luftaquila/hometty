package io.luftaquila.hometty.platform

import io.luftaquila.hometty.resources.R as TextR
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.*
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.net.Uri
import android.os.*
import androidx.core.content.ContextCompat
import io.luftaquila.hometty.data.Storage
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

/** Dependencies for components Android creates itself, from the application. */
interface PlatformDependencies {
    val storage: Storage
    val notifications: NotificationHub
    val network: NetworkData
}

sealed interface PlatformRequest {
    data class Launch(val intent: Intent) : PlatformRequest

    data class Permission(val names: List<String>) : PlatformRequest

    data object OpenDocument : PlatformRequest
}

class DeviceAccess(private val context: Context) {
    private val requests = Channel<PlatformRequest>(Channel.BUFFERED)
    val events = requests.receiveAsFlow()

    /** Whether the launcher's window is started; screens open only then. */
    @Volatile var shown = false

    fun request(request: PlatformRequest) {
        check(shown) { context.getString(TextR.string.message_launcher_not_open) }
        check(requests.trySend(request).isSuccess) { context.getString(TextR.string.message_action_queue_full) }
    }

    fun launch(intent: Intent) = request(PlatformRequest.Launch(intent))

    /** Whether every one of [names] is granted, without asking for any. */
    fun granted(vararg names: String): Boolean =
        names.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    fun permission(vararg names: String): Boolean {
        val missing =
            names.filter {
                ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
            }
        if (missing.isNotEmpty()) request(PlatformRequest.Permission(missing))
        return missing.isEmpty()
    }

    fun settings(action: String, packageSpecific: Boolean = false) =
        launch(
            Intent(action).apply {
                if (packageSpecific) data = Uri.parse("package:${context.packageName}")
            }
        )

    data class App(
        val id: String,
        val label: String,
        val packageName: String,
        val component: ComponentName,
        val user: UserHandle,
    )

    fun apps(): List<App> {
        val manager = context.getSystemService(LauncherApps::class.java)
        val users = context.getSystemService(UserManager::class.java)
        val profiles =
            manager.profiles.flatMap { user ->
                runCatching {
                        manager.getActivityList(null, user).map { info ->
                            App(
                                info.componentName.flattenToString() +
                                    "@" +
                                    users.getSerialNumberForUser(user),
                                info.label.toString(),
                                info.applicationInfo.packageName,
                                info.componentName,
                                user,
                            )
                        }
                    }
                    .getOrDefault(emptyList())
            }
        // The current user's launcher activities, apart from LauncherApps.
        val user = Process.myUserHandle()
        val ownApps =
            context.packageManager
                .queryIntentActivities(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                    0,
                )
                .map { info ->
                    val component =
                        ComponentName(info.activityInfo.packageName, info.activityInfo.name)
                    App(
                        component.flattenToString() + "@" + users.getSerialNumberForUser(user),
                        info.loadLabel(context.packageManager).toString(),
                        info.activityInfo.packageName,
                        component,
                        user,
                    )
                }
        return (profiles + ownApps)
            // Names reach the terminal and the shell's PATH: printable, on one line.
            .map { it.copy(label = io.luftaquila.hometty.core.printable(it.label).replace('\n', ' ').trim()) }
            .distinctBy { it.id }
            .filter { it.packageName != context.packageName }
            .sortedBy { it.label.lowercase() }
    }

    fun launchApp(app: App) {
        context
            .getSystemService(LauncherApps::class.java)
            .startMainActivity(app.component, app.user, null, null)
    }

    /** Opens what a notification opens when tapped: its [intent], else its app. */
    fun openNotification(intent: PendingIntent?, packageName: String, user: UserHandle, app: String) {
        if (intent != null) {
            // The intent's app is usually in the background: start it with the launcher's leave.
            val options = ActivityOptions.makeBasic()
            if (Build.VERSION.SDK_INT >= 36)
                options.setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
                )
            else if (Build.VERSION.SDK_INT >= 34)
                @Suppress("DEPRECATION")
                options.setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                )
            try {
                intent.send(context, 0, null, null, null, null, options.toBundle())
                return
            } catch (_: PendingIntent.CanceledException) {}
        }
        val launcher = context.getSystemService(LauncherApps::class.java)
        val activity =
            launcher.getActivityList(packageName, user).firstOrNull()
                ?: error(context.getString(TextR.string.message_cannot_open_app, app))
        launcher.startMainActivity(activity.componentName, user, null, null)
    }

    fun open(url: String) {
        val uri = Uri.parse(url)
        require(uri.scheme in setOf("https", "http", "mailto", "tel", "geo")) {
            context.getString(TextR.string.message_unsupported_url_scheme, url)
        }
        launch(Intent(Intent.ACTION_VIEW, uri))
    }

    fun share(text: String) =
        launch(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
                context.getString(TextR.string.label_share),
            )
        )

    fun copy(text: String) {
        context
            .getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("hometty", text))
    }
}
