package io.luftaquila.hometty

import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.luftaquila.hometty.core.get
import io.luftaquila.hometty.resources.R as TextR
import io.luftaquila.hometty.resources.text
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeRoleTest : LauncherTest() {
    @Test
    fun defaultHomeButtonGrantsRoleThroughSystemPicker(): Unit = runBlocking {
        val previous = homeRoleHolder()
        val roles = context.getSystemService(android.app.role.RoleManager::class.java)
        if (roles.isRoleHeld(android.app.role.RoleManager.ROLE_HOME))
            shell(
                "cmd role remove-role-holder --user 0 android.app.role.HOME ${context.packageName} 0"
            )
        suspend fun click(
            predicate: (android.view.accessibility.AccessibilityNodeInfo) -> Boolean
        ) {
            waitFor("a node to click in the role picker", millis = 8000) {
                var node = findNode(automation.rootInActiveWindow, predicate)
                while (node != null && !node.isClickable) node = node.parent
                node?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) == true
            }
        }
        val label = context.applicationInfo.loadLabel(context.packageManager).toString()
        // The picker lists home apps by name alone.
        assertOnlyPackageNamed(
            android.content.Intent(android.content.Intent.ACTION_MAIN)
                .addCategory(android.content.Intent.CATEGORY_HOME),
            label,
            context.packageName,
        )
        try {
            openDefaultHomePicker()
            click {
                it.text?.toString() == label &&
                    it.packageName?.toString()?.contains("permissioncontroller") == true
            }
            click { it.viewIdResourceName == "android:id/button1" }
            waitFor("the HOME role", millis = 8000) {
                roles.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)
            }
            // Granting HOME can replace the rule's activity: check the system HOME instead.
            val homeIntent =
                android.content
                    .Intent(android.content.Intent.ACTION_MAIN)
                    .addCategory(android.content.Intent.CATEGORY_HOME)
            assertEquals(
                context.packageName,
                context.packageManager
                    .resolveActivity(
                        homeIntent,
                        android.content.pm.PackageManager.MATCH_DEFAULT_ONLY,
                    )
                    ?.activityInfo
                    ?.packageName,
            )
        } finally {
            restoreHomeRole(previous)
        }
    }

    @Test
    fun cancellingDefaultHomePickerLeavesCurrentHomeUnchanged(): Unit = runBlocking {
        val previous = homeRoleHolder()
        if (previous == context.packageName)
            shell(
                "cmd role remove-role-holder --user 0 android.app.role.HOME ${context.packageName} 0"
            )
        val expected = homeRoleHolder()
        try {
            openDefaultHomePicker()
            waitFor("the role picker") {
                automation.rootInActiveWindow?.packageName?.toString()?.contains("permissioncontroller") == true
            }
            waitFor("its cancel button") {
                findNode(automation.rootInActiveWindow) { it.viewIdResourceName == "android:id/button2" }
                    ?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) == true
            }
            compose.waitUntil(5000) {
                runCatching {
                        compose
                            .onAllNodesWithTag("defaultHomeStatus")
                            .fetchSemanticsNodes()
                            .isNotEmpty()
                    }
                    .getOrDefault(false)
            }
            compose
                .onNodeWithTag("defaultHomeStatus")
                .assertTextEquals(context.getString(TextR.string.home_default_unchanged))
            assertEquals(expected, homeRoleHolder())
        } finally {
            if (previous.isNotBlank()) restoreHomeRole(previous)
        }
    }
}
