package io.github.nideta231.hermesremote.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import io.github.nideta231.hermesremote.ChatState
import io.github.nideta231.hermesremote.data.ChatItem
import io.github.nideta231.hermesremote.ui.ChatActions
import io.github.nideta231.hermesremote.ui.ChatScreen
import io.github.nideta231.hermesremote.ui.HermesTheme
import io.github.nideta231.hermesremote.ui.LinkHealth
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A chat opened at the bottom stays at the bottom: no "Jump to latest" button until the user scrolls back. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h880dp-xxhdpi")
class ChatFollowTest {
    @get:Rule val rule = createComposeRule()

    private fun history(n: Int) = (1..n).flatMap {
        listOf(ChatItem.User("u$it", "Question number $it about the build"),
            ChatItem.Assistant("a$it", "Answer number $it. " + "Some longer text so each answer takes a few lines. ".repeat(3)))
    }

    private val actions = ChatActions(send = {}, stop = {}, steer = {}, approve = {}, answerClarify = {}, draft = {},
        togglePin = {}, newChat = {}, openDrawer = {}, openSettings = {}, loadModels = {}, chooseModel = { _, _ -> },
        dismissConfirm = {}, setReasoning = {}, modelPickerOpened = {})

    @Test fun staysAtBottomAndFollowsNewText() {
        var state by mutableStateOf(ChatState(sessionId = "s1", runtimeId = "r1", title = "Long chat", items = history(20)))
        rule.setContent {
            HermesTheme {
                ChatScreen(state = state, health = LinkHealth.LAN, catalog = null, model = null, reasoning = null,
                    suggestions = emptyList(), openModelPicker = false, confirm = null, showMenuButton = true, actions = actions)
            }
        }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Jump to latest").assertDoesNotExist()
        rule.onNodeWithText("Answer number 20", substring = true).assertIsDisplayed()

        // New turns arrive: the list follows them.
        repeat(3) { i ->
            state = state.copy(items = state.items + ChatItem.Assistant("n$i", "Streamed reply $i " + "more words ".repeat(20)), status = "working")
            rule.waitForIdle()
        }
        rule.onNodeWithContentDescription("Jump to latest").assertDoesNotExist()
        rule.onNodeWithText("Streamed reply 2", substring = true).assertIsDisplayed()

        // The user scrolls back: following stops and the jump button appears.
        rule.onRoot().performTouchInput { swipeDown(startY = centerY - 300f, endY = centerY + 600f) }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Jump to latest").assertExists()
    }
}
