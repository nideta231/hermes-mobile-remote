package io.github.nideta231.hermesremote.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.nideta231.hermesremote.ui.HermesTheme
import io.github.nideta231.hermesremote.ui.MarkdownText
import io.github.nideta231.hermesremote.ui.columnWidth

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Table cells never split a word across lines ("Workspac / e"), at any width or system font size. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarkdownTableScreenTest {
    @get:Rule val rule = createComposeRule()

    private val table = """
        | Folder | Size | Note |
        |---|---:|---|
        | Workspace | 12 GB | build caches inside |
        | Downloads | 1.2 GB | installers |
        | Supercalifragilistic | 3 GB | a long note that is allowed to wrap onto a second line because it is a sentence |
    """.trimIndent()

    private fun lines(text: String): Int {
        val out = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(text).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(out)
        return out.first().lineCount
    }

    private fun render(name: String, fontScale: Float) {
        RuntimeEnvironment.setFontScale(fontScale)
        rule.setContent {
            HermesTheme { Surface(color = MaterialTheme.colorScheme.background) { Box(Modifier.fillMaxSize()) { MarkdownText(table) } } }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(java.io.File(System.getProperty("roborazzi.output.dir") ?: "build/screens", "$name.png").path)
        for (word in listOf("Folder", "Workspace", "Downloads", "Supercalifragilistic", "installers")) {
            assertEquals("$word at font scale $fontScale", 1, lines(word))
        }
    }

    @Config(qualifiers = "w400dp-h880dp-xxhdpi") @Test fun phoneTable() = render("table-phone", 1f)
    @Config(qualifiers = "w800dp-h1280dp-xhdpi") @Test fun tabletTable() = render("table-tablet", 1f)
    @Config(qualifiers = "w400dp-h880dp-xxhdpi") @Test fun phoneTableLargeFont() = render("table-phone-font130", 1.3f)
    @Config(qualifiers = "w800dp-h1280dp-xhdpi") @Test fun tabletTableLargeFont() = render("table-tablet-font130", 1.3f)

    @Test fun columnWidthRules() {
        assertEquals(56f, columnWidth(20f, 20f))          // tiny column gets the minimum
        assertEquals(240f, columnWidth(900f, 80f))        // a sentence wraps at the cap
        assertEquals(280f, columnWidth(900f, 280f))       // but never inside its longest word
        assertEquals(320f, columnWidth(900f, 2000f))      // a giant token (a hash) still stops somewhere
    }
}
