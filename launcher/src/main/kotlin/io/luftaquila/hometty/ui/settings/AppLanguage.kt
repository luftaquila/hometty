package io.luftaquila.hometty.ui.settings

import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import io.luftaquila.hometty.core.*
import io.luftaquila.hometty.resources.R as TextR
import io.luftaquila.hometty.resources.text

/** The app's language, kept by Android (per-app language) rather than in the settings. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun AppLanguage() {
    val context = LocalContext.current
    val manager = remember { context.getSystemService(LocaleManager::class.java) }
    // Empty: follow the system. The names stay in their own language, as Android shows them.
    val choices =
        listOf(
            "" to context.getString(TextR.string.language_system_default),
            "en" to "English",
            "ko" to "한국어",
        )
    val current = manager.applicationLocales.toLanguageTags().substringBefore('-')
    var choosing by remember { mutableStateOf(false) }
    SettingsLink(
        context.getString(TextR.string.label_app_language),
        choices.firstOrNull { it.first == current }?.second ?: choices.first().second,
    ) {
        choosing = true
    }
    if (choosing)
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(context.getString(TextR.string.label_app_language)) },
            text = {
                Column(Modifier.fillMaxWidth().selectableGroup()) {
                    choices.forEach { (tag, label) ->
                        RadioChoice(label, tag == current, Modifier.testTag("appLanguage:$tag")) {
                            choosing = false
                            // Android recreates the screens in the new language.
                            manager.applicationLocales = LocaleList.forLanguageTags(tag)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { choosing = false }) {
                    Text(context.getString(TextR.string.label_cancel))
                }
            },
        )
}
