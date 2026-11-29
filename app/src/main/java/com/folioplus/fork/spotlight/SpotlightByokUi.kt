package com.folioplus.fork.spotlight

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.folioplus.fork.glass.LiquidGlassLook
import com.folioplus.fork.glass.LiquidGlassToneRegistry
import com.mccal.folio.DuolioPrismalResolver
import com.mccal.folio.FolioColors
import com.mccal.folio.FolioGlass
import com.mccal.folio.FolioRadius
import com.mccal.folio.FolioSpace
import com.mccal.folio.FolioTouch
import com.mccal.folio.FolioType
import com.mccal.folio.IosChip
import com.mccal.folio.LocalDuolioLiquidGlassSettings
import com.mccal.folio.LocalReduceMotion
import com.mccal.folio.R

internal enum class ClipboardQuickAction {
    TRANSLATE,
    SUMMARIZE,
    EXPLAIN,
}

@Immutable
internal data class SpotlightAiUiState(
    val active: Boolean = false,
    val promptLabel: String = "",
    val queryToRun: String = "",
    val systemPrompt: String = "",
    val turns: List<ByokTurn> = emptyList(),
    val streamingText: String = "",
    val isThinking: Boolean = false,
    val error: ByokErrorKind? = null,
    val errorDetail: String? = null,
) {
    val aiSessionActive: Boolean
        get() = active && (isThinking || turns.isNotEmpty() || streamingText.isNotEmpty() || error != null)

    val latestAnswerText: String
        get() = streamingText.ifEmpty {
            turns.lastOrNull { it.role == ByokRole.ASSISTANT }?.text.orEmpty()
        }
}

/** Safe Spotlight clipboard length bounds & IME-dismiss guard for active BYOK sessions. */
internal object SpotlightByokPolicy {
    const val MIN_CLIPBOARD_LEN = 4
    const val MAX_CLIPBOARD_LEN = 2000

    fun shouldAutoCloseOnImeDismiss(
        aiSessionActive: Boolean,
        imeVisible: Boolean,
        windowFocused: Boolean,
    ): Boolean = !aiSessionActive && !imeVisible && windowFocused

    fun usableClipboardText(raw: CharSequence?): String? {
        val text = raw?.toString()?.trim() ?: return null
        return if (text.length in MIN_CLIPBOARD_LEN..MAX_CLIPBOARD_LEN) text else null
    }

    fun stripQuestionPrefix(rawQuery: String): String? {
        val trimmed = rawQuery.trim()
        return if (trimmed.startsWith("?")) trimmed.removePrefix("?").trim().takeIf { it.isNotEmpty() } else null
    }

    /** Lightweight inline formatting entry point delegating to [ByokMarkdownParser]. */
    fun formatMarkdownSpans(text: String): AnnotatedString = ByokMarkdownParser.parseInline(text)
}

/**
 * Horizontal Clipboard Quick Chips (`Translate`, `Summarize`, `Explain`) displayed below Spotlight's search bar
 * when the query is blank, BYOK is configured, and readable clipboard text is available (#Track D4).
 */
@Composable
internal fun SpotlightClipboardQuickChips(
    clipboardText: String,
    look: LiquidGlassLook,
    onAction: (ClipboardQuickAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .testTag("spotlight-clipboard-chips"),
        verticalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = FolioSpace.TINY.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp),
        ) {
            Icon(Icons.Rounded.ContentPaste, null, tint = FolioGlass.secondary, modifier = Modifier.size(13.dp))
            Text(
                text = stringResource(R.string.byok_clipboard_preview, clipboardText.replace('\n', ' ')),
                color = FolioGlass.secondary,
                fontSize = FolioType.CAPTION.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
        ) {
            ClipboardActionChip(
                icon = Icons.Rounded.Translate,
                label = stringResource(R.string.byok_chip_translate),
                look = look,
                tag = "byok-chip-translate",
            ) { onAction(ClipboardQuickAction.TRANSLATE) }
            ClipboardActionChip(
                icon = Icons.Rounded.Summarize,
                label = stringResource(R.string.byok_chip_summarize),
                look = look,
                tag = "byok-chip-summarize",
            ) { onAction(ClipboardQuickAction.SUMMARIZE) }
            ClipboardActionChip(
                icon = Icons.Rounded.Lightbulb,
                label = stringResource(R.string.byok_chip_explain),
                look = look,
                tag = "byok-chip-explain",
            ) { onAction(ClipboardQuickAction.EXPLAIN) }
        }
    }
}

@Composable
private fun ClipboardActionChip(
    icon: ImageVector,
    label: String,
    look: LiquidGlassLook,
    tag: String,
    onClick: () -> Unit,
) {
    val darkTheme = LiquidGlassToneRegistry.isDarkActive(
        LocalDuolioLiquidGlassSettings.current.toneMode,
        androidx.compose.foundation.isSystemInDarkTheme(),
    )
    val (fill, border) = DuolioPrismalResolver.nestedChildFillAndBorder(darkTheme)
    Box(
        modifier = Modifier
            .heightIn(min = 38.dp)
            .clip(CircleShape)
            .background(fill, CircleShape)
            .border(0.75.dp, border, CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.padding(horizontal = FolioSpace.COMFY.dp, vertical = FolioSpace.SNUG.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp),
        ) {
            Icon(icon, null, tint = FolioColors.Cyan, modifier = Modifier.size(16.dp))
            Text(label, color = Color.White, fontSize = FolioType.COMPACT.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/** Prominent Ask AI trigger pill surfaced cleanly at the top of active search results when BYOK is configured. */
@Composable
internal fun SpotlightAskAiTriggerCard(
    query: String,
    modelBadge: String,
    look: LiquidGlassLook,
    onAsk: () -> Unit,
) {
    val darkTheme = LiquidGlassToneRegistry.isDarkActive(
        LocalDuolioLiquidGlassSettings.current.toneMode,
        androidx.compose.foundation.isSystemInDarkTheme(),
    )
    val (fill, border) = DuolioPrismalResolver.nestedChildFillAndBorder(darkTheme)
    val shape = RoundedCornerShape(FolioRadius.GROUPED_CARD.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(fill, shape)
            .border(0.75.dp, border, shape)
            .clickable(role = Role.Button, onClick = onAsk)
            .testTag("spotlight-ask-ai-trigger"),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = FolioTouch.MIN.dp)
                .padding(horizontal = FolioSpace.MEDIUM.dp, vertical = FolioSpace.SMALL.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
        ) {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(FolioRadius.CONTROL.dp))
                    .background(FolioColors.Blue.copy(alpha = 0.24f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = FolioColors.Cyan, modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.byok_ask_ai_prompt_row, query),
                    color = Color.White,
                    fontSize = FolioType.SUBHEAD.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = modelBadge,
                    color = FolioGlass.secondary,
                    fontSize = FolioType.CAPTION.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Inline Spotlight BYOK Streaming Answer Card using strictly [GlassSurfaceRole.OVERLAY_FROSTED_GLASS]
 * (never samples unblurred wallpaper directly).
 */
@Composable
internal fun SpotlightByokAnswerCard(
    state: SpotlightAiUiState,
    providerModelBadge: String,
    copied: Boolean,
    look: LiquidGlassLook,
    onStop: () -> Unit,
    onCopy: () -> Unit,
    onCopyCode: (String) -> Unit,
    onRegenerate: () -> Unit,
    onFollowUp: (String) -> Unit,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduceMotion = LocalReduceMotion.current
    val bodyScroll = rememberScrollState()
    var followUpDraft by remember(state.active) { mutableStateOf("") }

    val pulseAlpha = if (state.isThinking && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "byok-pulse") // english-only
        val animated by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
            label = "byok-dot", // english-only
        )
        animated
    } else {
        1f
    }

    LaunchedEffect(state.streamingText.length, state.turns.size, state.isThinking) {
        if (state.isThinking && bodyScroll.maxValue > 0) {
            bodyScroll.scrollTo(bodyScroll.maxValue)
        }
    }

    val darkTheme = LiquidGlassToneRegistry.isDarkActive(
        LocalDuolioLiquidGlassSettings.current.toneMode,
        androidx.compose.foundation.isSystemInDarkTheme(),
    )
    val (fill, border) = DuolioPrismalResolver.nestedChildFillAndBorder(darkTheme)
    val cardShape = RoundedCornerShape(FolioRadius.GROUPED_CARD.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(fill, cardShape)
            .border(0.75.dp, border, cardShape)
            .testTag("spotlight-byok-answer-card"),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(FolioSpace.MEDIUM.dp),
            verticalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
        ) {
            // Header row: Sparkle + Provider/Model badge + pulsing dot + Stop / Dismiss button
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FolioSpace.SNUG.dp),
            ) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = FolioColors.Cyan, modifier = Modifier.size(18.dp))
                Text(
                    text = providerModelBadge,
                    color = Color.White,
                    fontSize = FolioType.FOOTNOTE.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (state.isThinking) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(FolioColors.Green.copy(alpha = pulseAlpha)),
                    )
                    AiFooterPill(
                        icon = Icons.Rounded.Stop,
                        label = stringResource(R.string.byok_stop),
                        tint = FolioColors.RedSoft,
                        tag = "byok-stop-btn",
                        onClick = onStop,
                    )
                } else {
                    Box(
                        Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(FolioGlass.raised)
                            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.close), onClick = onDismiss)
                            .testTag("byok-dismiss-btn"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Close, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }

            if (state.promptLabel.isNotEmpty() && state.turns.size <= 1) {
                Text(
                    text = state.promptLabel,
                    color = FolioGlass.secondary,
                    fontSize = FolioType.CAPTION.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Body: multi-turn conversation + streaming Markdown content inside 340dp max height scroll area
            val hasBody = state.turns.any { it.role == ByokRole.ASSISTANT } ||
                state.streamingText.isNotEmpty() ||
                state.turns.size > 1
            if (hasBody) {
                val singleQuestion = state.turns.size <= 1
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 340.dp)
                        .verticalScroll(bodyScroll),
                    verticalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
                ) {
                    state.turns.forEachIndexed { idx, turn ->
                        when (turn.role) {
                            ByokRole.USER -> {
                                val showUserPill = !(idx == 0 && singleQuestion && state.promptLabel.isNotEmpty())
                                if (showUserPill) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(FolioRadius.CARD.dp))
                                            .background(FolioGlass.raised)
                                            .padding(horizontal = FolioSpace.COMPACT.dp, vertical = FolioSpace.SNUG.dp),
                                    ) {
                                        Text(
                                            text = if (idx == 0 && state.promptLabel.isNotEmpty()) state.promptLabel else turn.text,
                                            color = Color.White.copy(alpha = 0.90f),
                                            fontSize = FolioType.CAPTION.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }

                            ByokRole.ASSISTANT -> {
                                ByokMarkdownContent(
                                    text = turn.text,
                                    textColor = Color.White,
                                    onCopyCode = onCopyCode,
                                )
                            }
                        }
                    }
                    if (state.streamingText.isNotEmpty()) {
                        ByokMarkdownContent(
                            text = state.streamingText,
                            textColor = Color.White,
                            onCopyCode = onCopyCode,
                        )
                    } else if (state.isThinking) {
                        Text(
                            text = stringResource(R.string.byok_thinking),
                            color = FolioGlass.secondary,
                            fontSize = FolioType.COMPACT.sp,
                        )
                    }
                }
            } else if (state.isThinking) {
                Text(
                    text = stringResource(R.string.byok_thinking),
                    color = FolioGlass.secondary,
                    fontSize = FolioType.COMPACT.sp,
                )
            }

            // Inline error banner with direct link to BYOK Settings
            state.error?.let { kind ->
                val msg = when (kind) {
                    ByokErrorKind.MISSING_KEY -> stringResource(R.string.byok_err_missing_key)
                    ByokErrorKind.INVALID_KEY -> stringResource(R.string.byok_err_invalid_key)
                    ByokErrorKind.INVALID_MODEL_OR_URL -> stringResource(R.string.byok_err_endpoint)
                    ByokErrorKind.RATE_LIMITED -> stringResource(R.string.byok_err_rate_limit)
                    ByokErrorKind.SERVER_ERROR -> stringResource(R.string.byok_err_server)
                    ByokErrorKind.NETWORK_ERROR -> stringResource(R.string.byok_err_network)
                    ByokErrorKind.INVALID_RESPONSE -> stringResource(R.string.byok_err_response)
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(FolioRadius.CARD.dp))
                        .background(FolioColors.Red.copy(alpha = 0.16f))
                        .padding(FolioSpace.SMALL.dp),
                    verticalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(FolioSpace.SNUG.dp)) {
                        Icon(Icons.Rounded.Warning, null, tint = FolioColors.Warning, modifier = Modifier.size(16.dp))
                        Text(msg, color = Color.White, fontSize = FolioType.CAPTION.sp, modifier = Modifier.weight(1f))
                    }
                    AiFooterPill(
                        icon = null,
                        label = stringResource(R.string.byok_open_settings),
                        tint = FolioColors.BlueOnDark,
                        tag = "byok-open-settings-btn",
                        onClick = onOpenSettings,
                    )
                }
            }

            // Compact in-session Follow-up input pill + footer actions once settled
            val latest = state.latestAnswerText
            if (!state.isThinking && (latest.isNotEmpty() || state.error != null)) {
                val followShape = RoundedCornerShape(FolioRadius.FLOATING.dp)
                val submitFollowUp = {
                    val clean = followUpDraft.trim()
                    if (clean.isNotEmpty()) {
                        followUpDraft = ""
                        onFollowUp(clean)
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(followShape)
                        .background(FolioGlass.raised)
                        .border(0.75.dp, FolioGlass.outerContrastRim.copy(alpha = 0.25f), followShape)
                        .padding(start = FolioSpace.COMFY.dp, end = FolioSpace.TINY.dp, top = FolioSpace.TINY.dp, bottom = FolioSpace.TINY.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
                ) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (followUpDraft.isEmpty()) {
                            Text(
                                text = stringResource(R.string.byok_followup_hint),
                                color = FolioGlass.secondary,
                                fontSize = FolioType.COMPACT.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = followUpDraft,
                            onValueChange = { followUpDraft = it },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { submitFollowUp() }),
                            textStyle = TextStyle(color = Color.White, fontSize = FolioType.COMPACT.sp),
                            cursorBrush = SolidColor(FolioColors.Cyan),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("byok-followup-input"),
                        )
                    }
                    Box(
                        Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(if (followUpDraft.isNotBlank()) FolioColors.Blue else FolioGlass.raised)
                            .clickable(
                                enabled = followUpDraft.isNotBlank(),
                                role = Role.Button,
                                onClickLabel = stringResource(R.string.byok_followup_send),
                                onClick = submitFollowUp,
                            )
                            .testTag("byok-followup-send-btn"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.ArrowUpward,
                            contentDescription = stringResource(R.string.byok_followup_send),
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (latest.isNotEmpty()) {
                        AiFooterPill(
                            icon = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            label = stringResource(if (copied) R.string.byok_copied else R.string.byok_copy),
                            tint = if (copied) FolioColors.Green else Color.White,
                            tag = "byok-copy-btn",
                            onClick = onCopy,
                        )
                    }
                    AiFooterPill(
                        icon = Icons.Rounded.Refresh,
                        label = stringResource(R.string.byok_regenerate),
                        tint = Color.White,
                        tag = "byok-regen-btn",
                        onClick = onRegenerate,
                    )
                    Spacer(Modifier.weight(1f))
                    AiFooterPill(
                        icon = Icons.Rounded.Close,
                        label = stringResource(R.string.byok_clear),
                        tint = FolioGlass.secondary,
                        tag = "byok-footer-dismiss-btn",
                        onClick = onDismiss,
                    )
                }
            }
        }
    }
}

@Composable
private fun AiFooterPill(
    icon: ImageVector?,
    label: String,
    tint: Color,
    tag: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .heightIn(min = 32.dp)
            .clip(CircleShape)
            .background(FolioGlass.raised)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = FolioSpace.COMPACT.dp, vertical = FolioSpace.TINY.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp),
    ) {
        if (icon != null) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(14.dp))
        }
        Text(label, color = tint, fontSize = FolioType.CAPTION.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun byokTestStatusText(result: ByokTestResult): String = when (result) {
    is ByokTestResult.Success -> stringResource(R.string.byok_test_success, result.latencyMs)
    is ByokTestResult.Failure -> when (result.kind) {
        ByokErrorKind.MISSING_KEY -> stringResource(R.string.byok_err_missing_key)
        ByokErrorKind.INVALID_KEY -> stringResource(R.string.byok_err_invalid_key)
        ByokErrorKind.INVALID_MODEL_OR_URL -> stringResource(R.string.byok_err_endpoint)
        ByokErrorKind.RATE_LIMITED -> stringResource(R.string.byok_err_rate_limit)
        ByokErrorKind.SERVER_ERROR -> stringResource(R.string.byok_err_server)
        ByokErrorKind.NETWORK_ERROR -> stringResource(R.string.byok_err_network)
        ByokErrorKind.INVALID_RESPONSE -> stringResource(R.string.byok_err_response)
    }
}

/**
 * Apple Dark Grouped BYOK configuration fields hosted inside `CustomizationPage.SEARCH` (#Track D3):
 * masked AndroidKeyStore API key box (never echoes secrets in backups or logs), model & endpoint inputs,
 * and optional system prompt override.
 */
@Composable
internal fun ByokConfigFields(
    config: ByokConfig,
    hasSavedKey: Boolean,
    keyDraft: String,
    onKeyDraftChange: (String) -> Unit,
    onCommitKey: (String) -> Unit,
    onClearKey: () -> Unit,
    onRevealSavedKey: suspend () -> String?,
    onConfigChange: (ByokConfig) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var showKey by remember(config.provider) { mutableStateOf(false) }

    var modelDraft by remember(config.provider, config.geminiModel, config.openAiModel) {
        mutableStateOf(
            when (config.provider) {
                ByokProvider.GEMINI -> config.geminiModel
                ByokProvider.OPENAI_COMPATIBLE -> config.openAiModel
                ByokProvider.OFF -> ""
            },
        )
    }
    var baseUrlDraft by remember(config.provider, config.openAiBaseUrl) {
        mutableStateOf(config.openAiBaseUrl)
    }
    var systemDraft by remember(config.provider, config.systemPrompt) {
        mutableStateOf(config.systemPrompt)
    }

    LaunchedEffect(keyDraft, config.provider) {
        if (keyDraft.isNotBlank()) {
            delay(350)
            onCommitKey(keyDraft)
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = FolioSpace.SMALL.dp),
        verticalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
    ) {
        // API Key row + Keystore encryption badge
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp),
            ) {
                Icon(Icons.Rounded.Key, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                Text(
                    stringResource(R.string.byok_api_key_label),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = FolioType.FOOTNOTE.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Text(
                stringResource(if (hasSavedKey) R.string.byok_key_saved_keystore else R.string.byok_key_not_set),
                color = if (hasSavedKey) FolioColors.Green else FolioColors.Warning,
                fontSize = FolioType.CAPTION.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        val fieldShape = RoundedCornerShape(FolioRadius.CONTROL.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(fieldShape)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f))
                .padding(horizontal = FolioSpace.COMFY.dp, vertical = FolioSpace.SMALL.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(FolioSpace.SNUG.dp),
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (keyDraft.isEmpty()) {
                    Text(
                        stringResource(
                            if (hasSavedKey) R.string.byok_api_key_saved_placeholder else R.string.byok_api_key_hint,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = FolioType.SUBHEAD.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = keyDraft,
                    onValueChange = onKeyDraftChange,
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = {
                        if (keyDraft.isNotBlank()) onCommitKey(keyDraft)
                    }),
                    textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = FolioType.SUBHEAD.sp),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focus ->
                            if (!focus.isFocused && keyDraft.isNotBlank()) onCommitKey(keyDraft)
                        }
                        .testTag("byok-api-key-input"),
                )
            }
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = stringResource(if (showKey) R.string.byok_hide_key else R.string.byok_show_key),
                    ) {
                        val next = !showKey
                        showKey = next
                        if (next && keyDraft.isEmpty() && hasSavedKey) {
                            scope.launch {
                                val loaded = onRevealSavedKey()
                                if (!loaded.isNullOrEmpty()) onKeyDraftChange(loaded)
                            }
                        }
                    }
                    .testTag("byok-toggle-key-visibility"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = stringResource(if (showKey) R.string.byok_hide_key else R.string.byok_show_key),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (keyDraft.isNotEmpty() || hasSavedKey) {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.byok_clear_key),
                        ) {
                            showKey = false
                            onKeyDraftChange("")
                            onClearKey()
                        }
                        .testTag("byok-clear-key"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.byok_clear_key),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        // OpenAI-compatible Base URL input + HTTPS validation indicator
        if (config.provider == ByokProvider.OPENAI_COMPATIBLE) {
            val normalizedUrl = remember(baseUrlDraft) { ByokClient.normalizeOpenAiEndpoint(baseUrlDraft) }
            ByokSettingsTextField(
                label = stringResource(R.string.byok_base_url_label),
                value = baseUrlDraft,
                placeholder = stringResource(R.string.byok_base_url_hint),
                tag = "byok-base-url-input",
                onValueChange = { next ->
                    baseUrlDraft = next
                    onConfigChange(config.copy(openAiBaseUrl = next))
                },
            )
            Text(
                stringResource(if (normalizedUrl != null) R.string.byok_url_valid else R.string.byok_url_invalid),
                color = if (normalizedUrl != null) FolioColors.Green else FolioColors.RedSoft,
                fontSize = FolioType.CAPTION.sp,
            )
        }

        // Model ID input + quick presets for Gemini
        ByokSettingsTextField(
            label = stringResource(R.string.byok_model_label),
            value = modelDraft,
            placeholder = stringResource(R.string.byok_model_hint),
            tag = "byok-model-input",
            onValueChange = { next ->
                modelDraft = next
                val updated = when (config.provider) {
                    ByokProvider.GEMINI -> config.copy(geminiModel = next)
                    ByokProvider.OPENAI_COMPATIBLE -> config.copy(openAiModel = next)
                    ByokProvider.OFF -> config
                }
                onConfigChange(updated)
            },
        )
        if (config.provider == ByokProvider.GEMINI) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
            ) {
                listOf(ByokConfig.DEFAULT_GEMINI_MODEL, ByokConfig.DEFAULT_GEMINI_PRO_MODEL).forEach { preset ->
                    IosChip(
                        selected = modelDraft.trim() == preset,
                        onClick = {
                            modelDraft = preset
                            onConfigChange(config.copy(geminiModel = preset))
                        },
                        label = { Text(preset, fontSize = FolioType.CAPTION.sp) }, // english-only
                    )
                }
            }
        }

        // Optional System Prompt override
        ByokSettingsTextField(
            label = stringResource(R.string.byok_system_prompt_label),
            value = systemDraft,
            placeholder = stringResource(R.string.byok_system_prompt_hint),
            singleLine = false,
            tag = "byok-system-prompt-input",
            onValueChange = { next ->
                systemDraft = next
                onConfigChange(config.copy(systemPrompt = next))
            },
        )
    }
}

@Composable
private fun ByokSettingsTextField(
    label: String,
    value: String,
    placeholder: String,
    tag: String,
    singleLine: Boolean = true,
    onValueChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(FolioSpace.TINY.dp)) {
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = FolioType.FOOTNOTE.sp,
            fontWeight = FontWeight.Medium,
        )
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(FolioRadius.CONTROL.dp))
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f))
                .padding(horizontal = FolioSpace.COMFY.dp, vertical = FolioSpace.SMALL.dp),
        ) {
            if (value.isEmpty()) {
                Text(
                    placeholder,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = FolioType.SUBHEAD.sp,
                    maxLines = if (singleLine) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                maxLines = if (singleLine) 1 else 3,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = FolioType.SUBHEAD.sp),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth().testTag(tag),
            )
        }
    }
}
