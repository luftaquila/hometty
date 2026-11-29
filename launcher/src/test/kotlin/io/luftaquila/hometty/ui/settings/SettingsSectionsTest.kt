package io.luftaquila.hometty.ui.settings

import io.luftaquila.hometty.core.Settings
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSectionsTest {
    @Test
    fun everySearchableSettingOpensAPage() {
        for (definition in Settings.terminalUi) {
            val page = settingsRoute(definition.key).page
            assertTrue(definition.key, page == "colors" || settingsSection(page) != null)
        }
    }

    @Test
    fun everyConfigCategoryHasAPage() {
        for (category in Settings.categories) assertTrue(category, settingsSection(category) != null)
    }
}
