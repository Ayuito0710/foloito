package com.folioplus.fork.spotlight

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mccal.folio.FolioColors
import com.mccal.folio.FolioGlass
import com.mccal.folio.FolioRadius
import com.mccal.folio.FolioSpace
import com.mccal.folio.FolioType
import com.mccal.folio.R
import kotlinx.coroutines.delay

internal sealed interface ByokMarkdownBlock {
    data class Paragraph(
        val text: AnnotatedString,
        val isBullet: Boolean = false,
        val indentLevel: Int = 0,
    ) : ByokMarkdownBlock

    data class CodeBlock(
        val language: String,
        val code: String,
    ) : ByokMarkdownBlock
}

/**
 * Pure, zero-dependency streaming-safe Markdown parser supporting bold (`**text**`),
 * inline code (`` `code` ``), bullet lists (`- ` / `* `), and fenced code blocks (```` ``` ````).
 * Unclosed mid-stream tokens degrade cleanly to plain text until closed.
 */
internal object ByokMarkdownParser {
    fun parse(raw: String, inlineCodeBg: Color = FolioGlass.raised): List<ByokMarkdownBlock> {
        if (raw.isEmpty()) return emptyList()
        val blocks = mutableListOf<ByokMarkdownBlock>()
        val paraLines = mutableListOf<String>()
        val codeLines = mutableListOf<String>()
        var inFence = false
        var fenceLang = ""

        fun flushParagraph() {
            if (paraLines.isEmpty()) return
            val joined = paraLines.joinToString("\n")
            paraLines.clear()
            if (joined.isNotBlank()) {
                blocks.add(ByokMarkdownBlock.Paragraph(parseInline(joined, inlineCodeBg)))
            }
        }

        val normalized = raw.replace("\r\n", "\n")
        for (line in normalized.split('\n')) {
            val trimmed = line.trimStart()
            if (trimmed.startsWith("```")) {
                if (!inFence) {
                    flushParagraph()
                    inFence = true
                    fenceLang = trimmed.removePrefix("```").trim()
                    codeLines.clear()
                } else {
                    blocks.add(ByokMarkdownBlock.CodeBlock(fenceLang, codeLines.joinToString("\n")))
                    codeLines.clear()
                    fenceLang = ""
                    inFence = false
                }
                continue
            }
            if (inFence) {
                codeLines.add(line)
                continue
            }
            if (trimmed.isBlank()) {
                flushParagraph()
                continue
            }
            val bulletMatch = extractBullet(line)
            if (bulletMatch != null) {
                flushParagraph()
                val (indent, body) = bulletMatch
                blocks.add(
                    ByokMarkdownBlock.Paragraph(
                        text = parseInline(body, inlineCodeBg),
                        isBullet = true,
                        indentLevel = indent,
                    ),
                )
            } else {
                paraLines.add(line)
            }
        }

        if (inFence) {
            blocks.add(ByokMarkdownBlock.CodeBlock(fenceLang, codeLines.joinToString("\n")))
        } else {
            flushParagraph()
        }
        return blocks
    }

    private fun extractBullet(line: String): Pair<Int, String>? {
        val leadingSpaces = line.indexOfFirst { it != ' ' }.let { if (it < 0) line.length else it }
        val rest = line.substring(leadingSpaces)
        val marker = when {
            rest.startsWith("- ") || rest.startsWith("* ") || rest.startsWith("+ ") -> 2
            else -> return null
        }
        val indent = (leadingSpaces / 2).coerceIn(0, 2)
        return indent to rest.substring(marker)
    }

    fun parseInline(text: String, inlineCodeBg: Color = FolioGlass.raised): AnnotatedString = buildAnnotatedString {
        var idx = 0
        while (idx < text.length) {
            val nextBold = text.indexOf("**", idx)
            val nextCode = text.indexOf('`', idx)
            val candidate = when {
                nextBold >= 0 && nextCode >= 0 -> if (nextBold < nextCode) nextBold else nextCode
                nextBold >= 0 -> nextBold
                nextCode >= 0 -> nextCode
                else -> -1
            }
            if (candidate < 0) {
                append(text.substring(idx))
                break
            }
            if (candidate > idx) append(text.substring(idx, candidate))
            if (candidate == nextCode) {
                val close = text.indexOf('`', candidate + 1)
                val nl = text.indexOf('\n', candidate + 1)
                if (close < 0 || (nl in 0 until close)) {
                    append('`')
                    idx = candidate + 1
                } else {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = inlineCodeBg,
                        ),
                    ) {
                        append(text.substring(candidate + 1, close))
                    }
                    idx = close + 1
                }
            } else {
                val close = text.indexOf("**", candidate + 2)
                if (close < 0) {
                    append("**")
                    idx = candidate + 2
                } else {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                        append(parseInline(text.substring(candidate + 2, close), inlineCodeBg))
                    }
                    idx = close + 2
                }
            }
        }
    }
}

@Composable
internal fun ByokMarkdownContent(
    text: String,
    textColor: Color = Color.White,
    onCopyCode: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val blocks = remember(text) { ByokMarkdownParser.parse(text) }
    val bodyLineHeight = (FolioType.COMPACT.toFloat() * 1.42f).sp
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(FolioSpace.SNUG.dp),
    ) {
        blocks.forEach { block ->
            when (block) {
                is ByokMarkdownBlock.Paragraph -> {
                    if (block.isBullet) {
                        val startPad = (FolioSpace.SNUG + block.indentLevel * FolioSpace.MEDIUM).dp
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = startPad),
                            horizontalArrangement = Arrangement.spacedBy(FolioSpace.SNUG.dp),
                        ) {
                            Text(
                                text = "•", // english-only
                                color = FolioColors.Cyan,
                                fontSize = FolioType.COMPACT.sp,
                                lineHeight = bodyLineHeight,
                            )
                            Text(
                                text = block.text,
                                color = textColor,
                                fontSize = FolioType.COMPACT.sp,
                                lineHeight = bodyLineHeight,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        Text(
                            text = block.text,
                            color = textColor,
                            fontSize = FolioType.COMPACT.sp,
                            lineHeight = bodyLineHeight,
                        )
                    }
                }

                is ByokMarkdownBlock.CodeBlock -> {
                    ByokCodeBlockCard(
                        language = block.language,
                        code = block.code,
                        onCopy = { onCopyCode(block.code) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ByokCodeBlockCard(
    language: String,
    code: String,
    onCopy: () -> Unit,
) {
    var copied by remember(code) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    val shape = RoundedCornerShape(FolioRadius.CONTROL.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(FolioColors.SurfaceLowest.copy(alpha = 0.72f))
            .border(0.75.dp, FolioGlass.outerContrastRim.copy(alpha = 0.25f), shape)
            .padding(FolioSpace.SMALL.dp),
        verticalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = language.ifEmpty { stringResource(R.string.byok_code_label) },
                color = FolioGlass.secondary,
                fontFamily = FontFamily.Monospace,
                fontSize = FolioType.CAPTION.sp,
            )
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(FolioGlass.raised)
                    .clickable(role = Role.Button) {
                        copied = true
                        onCopy()
                    }
                    .padding(horizontal = FolioSpace.SMALL.dp, vertical = FolioSpace.HAIR.dp)
                    .testTag("byok-copy-code-btn"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp),
            ) {
                Icon(
                    imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    tint = if (copied) FolioColors.Green else Color.White,
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = stringResource(if (copied) R.string.byok_copied else R.string.byok_copy),
                    color = if (copied) FolioColors.Green else Color.White,
                    fontSize = FolioType.CAPTION.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            Text(
                text = code,
                color = Color.White,
                fontFamily = FontFamily.Monospace,
                fontSize = FolioType.CAPTION.sp,
                lineHeight = (FolioType.CAPTION.toFloat() * 1.45f).sp,
            )
        }
    }
}
