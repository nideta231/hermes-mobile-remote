package io.github.nideta231.hermesremote.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.nideta231.hermesremote.ChatState
import io.github.nideta231.hermesremote.SessionsState
import io.github.nideta231.hermesremote.ConnectionState
import io.github.nideta231.hermesremote.data.ApprovalRequest
import io.github.nideta231.hermesremote.data.ChatItem
import io.github.nideta231.hermesremote.data.SessionSummary
import io.github.nideta231.hermesremote.data.SystemState
import io.github.nideta231.hermesremote.data.ToolStatus
import io.github.nideta231.hermesremote.data.UpdateState
import io.github.nideta231.hermesremote.ui.ChatActions
import io.github.nideta231.hermesremote.ui.ChatScreen
import io.github.nideta231.hermesremote.ui.HermesTheme
import io.github.nideta231.hermesremote.ui.LinkHealth
import io.github.nideta231.hermesremote.ui.SessionActions
import io.github.nideta231.hermesremote.ui.SessionsPane
import io.github.nideta231.hermesremote.ui.SettingsActions
import io.github.nideta231.hermesremote.ui.SettingsScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The screens he uses most, rendered on the JVM at phone (400 dp) and tablet (800 / 1280 dp) width,
 * so a layout regression shows up as a picture (build/screens) without a device. Layout only:
 * scroll, Back, keyboard and focus are not driven here.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MainScreensTest {
    @get:Rule val rule = createComposeRule()

    private val now = 1_798_000_000_000L

    private val chatItems = listOf(
        ChatItem.User("u1", "Check the disk usage on the PC and tell me what takes the most space", at = now - 120_000),
        ChatItem.Thinking("t1", "The user wants a disk usage summary. I'll run du on the home folder."),
        ChatItem.Tool("tool1", "terminal", "{\"command\": \"du -sh ~/* | sort -h | tail -5\"}",
            result = "1.2G\t/home/me/Downloads\n4.8G\t/home/me/Videos\n12G\t/home/me/Workspace", status = ToolStatus.OK, durationSec = 1.4),
        ChatItem.Assistant("a1", """
            Your home folder uses **18 GB**. The biggest folders:

            | Folder | Size | Note |
            |---|---:|---|
            | Workspace | 12 GB | build caches inside |
            | Videos | 4.8 GB | renders from last week |
            | Downloads | 1.2 GB | installers |

            ```bash
            rm -rf ~/Workspace/*/build ~/Workspace/*/node_modules
            ```
            That alone frees about 7 GB. A very long unbroken path for wrapping: /home/me/Workspace/Personal/some-really-long-project-name/android/app/build/intermediates/
        """.trimIndent(), at = now - 60_000),
        ChatItem.User("u2", "Clean the build caches then", at = now - 30_000),
        ChatItem.Tool("tool2", "terminal", "{\"command\": \"rm -rf ~/Workspace/*/build\"}", status = ToolStatus.RUNNING),
        ChatItem.Approval("ap1", ApprovalRequest("srq-1", "rt1", "rm -rf ~/Workspace/*/build",
            "Recursive delete of several folders", listOf("once", "session", "always", "deny"))),
    )

    private fun chatActions() = ChatActions(send = {}, stop = {}, steer = {}, approve = {}, answerClarify = {}, draft = {},
        togglePin = {}, newChat = {}, openDrawer = {}, openSettings = {}, loadModels = {}, chooseModel = { _, _ -> },
        dismissConfirm = {}, setReasoning = {}, modelPickerOpened = {})

    private fun shot(name: String, content: @Composable () -> Unit) {
        rule.setContent {
            HermesTheme { Surface(color = MaterialTheme.colorScheme.background) { Box(Modifier.fillMaxSize()) { content() } } }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(java.io.File(System.getProperty("roborazzi.output.dir") ?: "build/screens", "$name.png").path)
    }

    private fun chat(name: String, draft: String = "") = shot(name) {
        ChatScreen(
            state = ChatState(sessionId = "s1", runtimeId = "rt1", title = "Disk usage on the PC and what to clean up first",
                items = chatItems, status = "waiting", draft = draft, model = "claude-sonnet-4-6", reasoning = "medium"),
            health = LinkHealth.LAN, catalog = null, model = null, reasoning = "medium", suggestions = emptyList(),
            openModelPicker = false, confirm = null, showMenuButton = true, actions = chatActions(),
        )
    }

    private val sessions = listOf(
        SessionSummary("s1", "Disk usage on the PC and what to clean up first", null, "app", 12, now / 1000.0 - 60, "claude-sonnet-4-6", pinned = true),
        SessionSummary("s2", "Release notes for the next version with a title long enough to need trimming", null, "cli", 40, now / 1000.0 - 3600, null),
        SessionSummary("s3", "Odoo stock report", null, "app", 8, now / 1000.0 - 86400 * 2, null, unread = true),
        SessionSummary("s4", null, "Untitled chat whose preview stands in for a title", "app", 3, now / 1000.0 - 86400 * 9, null),
    )

    private fun drawer(name: String) = shot(name) {
        SessionsPane(state = SessionsState(items = sessions, live = mapOf("s1" to "working")), currentId = "s1",
            actions = SessionActions(open = {}, refresh = {}, loadMore = {}, rename = { _, _ -> }, delete = {},
                setPinned = { _, _ -> }, newChat = {}, openSettings = {}))
    }

    private fun settings(name: String) = shot(name) {
        SettingsScreen(state = SystemState(approvalMode = "manual", defaultModel = "claude-sonnet-4-6", defaultProvider = "anthropic"),
            pairing = null, conn = ConnectionState(activeUrl = "https://pc.example:8650", live = true), update = UpdateState(installed = "1.49.0"),
            actions = SettingsActions(refresh = {}, unpair = {}, setApprovalMode = {}, useTransport = {}, useAuto = {},
                checkUpdate = {}, installUpdate = {}), onBack = {})
    }

    @Config(qualifiers = "w400dp-h880dp-xxhdpi") @Test fun phoneChat() = chat("phone-chat")
    @Config(qualifiers = "w400dp-h880dp-xxhdpi") @Test fun phoneChatDraft() =
        chat("phone-chat-draft", "A long draft that runs over several lines so the composer has to grow: one, two, three, four, five, six, seven, eight")
    @Config(qualifiers = "w800dp-h1280dp-xhdpi") @Test fun tabletChat() = chat("tablet-chat")
    @Config(qualifiers = "w1280dp-h800dp-xhdpi") @Test fun wideChat() = chat("wide-chat")
    @Config(qualifiers = "w400dp-h880dp-xxhdpi") @Test fun phoneDrawer() = drawer("phone-drawer")
    @Config(qualifiers = "w400dp-h880dp-xxhdpi") @Test fun phoneSettings() = settings("phone-settings")
    @Config(qualifiers = "w800dp-h1280dp-xhdpi") @Test fun tabletSettings() = settings("tablet-settings")
}
