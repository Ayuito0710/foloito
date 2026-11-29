package com.mccal.folio

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.folioplus.fork.spotlight.ByokClient
import com.folioplus.fork.spotlight.ByokErrorKind
import com.folioplus.fork.spotlight.ByokMarkdownBlock
import com.folioplus.fork.spotlight.ByokMarkdownParser
import com.folioplus.fork.spotlight.ByokRole
import com.folioplus.fork.spotlight.ByokTurn
import com.folioplus.fork.spotlight.SpotlightAiUiState
import com.folioplus.fork.spotlight.SpotlightByokPolicy
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Verifies Step 4 BYOK session survival across IME hide, Markdown parsing, and multi-turn payloads. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SpotlightByokLifecycleTest {
    @Test
    fun `ime dismissal never closes spotlight while a byok session is active`() {
        assertFalse(
            SpotlightByokPolicy.shouldAutoCloseOnImeDismiss(
                aiSessionActive = true,
                imeVisible = false,
                windowFocused = true,
            ),
        )
        assertFalse(
            SpotlightByokPolicy.shouldAutoCloseOnImeDismiss(
                aiSessionActive = true,
                imeVisible = false,
                windowFocused = false,
            ),
        )
        assertTrue(
            SpotlightByokPolicy.shouldAutoCloseOnImeDismiss(
                aiSessionActive = false,
                imeVisible = false,
                windowFocused = true,
            ),
        )
        assertFalse(
            SpotlightByokPolicy.shouldAutoCloseOnImeDismiss(
                aiSessionActive = false,
                imeVisible = true,
                windowFocused = true,
            ),
        )
        assertFalse(
            SpotlightByokPolicy.shouldAutoCloseOnImeDismiss(
                aiSessionActive = false,
                imeVisible = false,
                windowFocused = false,
            ),
        )
    }

    @Test
    fun `ui state activates session immediately on thinking and exposes latest assistant text`() {
        val thinkingState = SpotlightAiUiState(
            active = true,
            promptLabel = "Explain Kotlin Flow",
            isThinking = true,
        )
        assertTrue(thinkingState.aiSessionActive)
        assertEquals("", thinkingState.latestAnswerText)

        val streamingState = thinkingState.copy(
            turns = listOf(
                ByokTurn(ByokRole.USER, "First"),
                ByokTurn(ByokRole.ASSISTANT, "Earlier answer"),
                ByokTurn(ByokRole.USER, "Follow up"),
            ),
            streamingText = "Live **delta**",
        )
        assertTrue(streamingState.aiSessionActive)
        assertEquals("Live **delta**", streamingState.latestAnswerText)

        val completedState = streamingState.copy(
            turns = streamingState.turns + ByokTurn(ByokRole.ASSISTANT, "Final reply"),
            streamingText = "",
            isThinking = false,
        )
        assertEquals("Final reply", completedState.latestAnswerText)

        val errorState = SpotlightAiUiState(
            active = true,
            promptLabel = "Fail",
            error = ByokErrorKind.NETWORK_ERROR,
        )
        assertTrue(errorState.aiSessionActive)
    }

    @Test
    fun `markdown parser handles bold inline code bullets and mid stream fenced blocks safely`() {
        val raw = """
            Intro **important** and `adb devices` check:
            - First **item**
              * Nested item
            ```kotlin
            fun greet() = "hi"
            ```
            Streaming tail **unclosed and `partial
            ```python
            print("unfinished stream")
        """.trimIndent()

        val blocks = ByokMarkdownParser.parse(raw)
        val firstPara = blocks[0] as ByokMarkdownBlock.Paragraph
        assertFalse(firstPara.isBullet)
        assertEquals("Intro important and adb devices check:", firstPara.text.text)
        assertTrue(firstPara.text.spanStyles.any { it.item.fontWeight == FontWeight.SemiBold })
        assertTrue(firstPara.text.spanStyles.any { it.item.fontFamily == FontFamily.Monospace })

        val bullet1 = blocks[1] as ByokMarkdownBlock.Paragraph
        assertTrue(bullet1.isBullet)
        assertEquals(0, bullet1.indentLevel)
        assertEquals("First item", bullet1.text.text)

        val bullet2 = blocks[2] as ByokMarkdownBlock.Paragraph
        assertTrue(bullet2.isBullet)
        assertEquals(1, bullet2.indentLevel)
        assertEquals("Nested item", bullet2.text.text)

        val closedCode = blocks[3] as ByokMarkdownBlock.CodeBlock
        assertEquals("kotlin", closedCode.language)
        assertEquals("fun greet() = \"hi\"", closedCode.code)

        val unclosedPara = blocks[4] as ByokMarkdownBlock.Paragraph
        assertEquals("Streaming tail **unclosed and `partial", unclosedPara.text.text)

        val streamingCode = blocks[5] as ByokMarkdownBlock.CodeBlock
        assertEquals("python", streamingCode.language)
        assertEquals("print(\"unfinished stream\")", streamingCode.code)
    }

    @Test
    fun `multi turn history capping and provider payloads preserve conversation order`() {
        val turns = (1..8).map { index ->
            val role = if (index % 2 == 1) ByokRole.USER else ByokRole.ASSISTANT
            ByokTurn(role, "Turn $index")
        }
        val capped = ByokClient.capHistory(turns, maxTurns = 6)
        assertEquals(6, capped.size)
        assertEquals("Turn 3", capped.first().text)
        assertEquals("Turn 8", capped.last().text)

        val geminiJson = JSONObject(ByokClient.buildGeminiRequestBody(capped, "Be helpful", maxOutputTokens = 128))
        val contents = geminiJson.getJSONArray("contents")
        assertEquals(6, contents.length())
        assertEquals("user", contents.getJSONObject(0).getString("role"))
        assertEquals("model", contents.getJSONObject(1).getString("role"))
        assertEquals("Turn 3", contents.getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text"))

        val openAiJson = JSONObject(ByokClient.buildOpenAiRequestBody("gpt-4o-mini", capped, "Be helpful", maxTokens = 128))
        val messages = openAiJson.getJSONArray("messages")
        assertEquals(7, messages.length())
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertEquals("user", messages.getJSONObject(1).getString("role"))
        assertEquals("assistant", messages.getJSONObject(2).getString("role"))
        assertTrue(openAiJson.getBoolean("stream"))
    }
}
