package io.luftaquila.hometty.shell

import android.app.role.RoleManager
import android.content.Context
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.luftaquila.hometty.core.AppPrefs
import io.luftaquila.hometty.core.EntryStore
import io.luftaquila.hometty.core.Kinds
import io.luftaquila.hometty.runtime.AppCatalog
import io.luftaquila.hometty.runtime.TourHost
import java.io.File
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** The tour in the home terminal. */
class TerminalTourHost
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val catalog: AppCatalog,
    private val entries: EntryStore,
    private val notices: TerminalNotices,
) : TourHost {
    override val isHome
        get() = context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true

    override val readsNotifications
        get() = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    override suspend fun apps(): List<String> {
        // The list is still empty while the launcher starts.
        val apps = withTimeoutOrNull(5000) { catalog.apps.first { it.isNotEmpty() } }.orEmpty()
        val hidden = AppPrefs.hiddenIds(entries.list(Kinds.APP))
        return apps
            .filter { it.id !in hidden && it.packageName != context.packageName }
            .sortedBy { it.packageName != "com.android.chrome" }
            .map { it.label.lowercase(Locale.ROOT) }
    }

    override fun hasProgram(name: String) = File(context.filesDir, "bin/$name").exists()

    override fun tell(text: String) = notices.tell(text)
}
