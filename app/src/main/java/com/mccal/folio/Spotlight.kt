@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.mccal.folio

import com.folioplus.fork.glass.GlassSurfaceRole
import com.folioplus.fork.glass.LiquidGlassSurface
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.layout.layout
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/** Spotlight sections that can be turned off in settings. */
internal enum class SpotlightSection(@androidx.annotation.StringRes val title: Int) { SUGGESTIONS(R.string.suggestions), CONTACTS(R.string.contacts), SETTINGS(R.string.phone_settings), CALCULATOR(R.string.calculator), WEB(R.string.search_the_web_ask_ai) }

/** How many of Folio's own settings Spotlight lists; the rest are counted, not listed. */
private const val FOLIO_SETTING_ROWS = 3

/** Below this much room above the keyboard Spotlight uses its compact chrome so the first result shows whole. */
private val SPOTLIGHT_TIGHT_ABOVE_KEYBOARD = 320.dp

/** Below this the field plus one compact result row no longer fits, so the top hit moves into the field. */
private val SPOTLIGHT_INLINE_HIT_ABOVE_KEYBOARD = 170.dp

/**
 * Below this the field plus one row of suggestion icons no longer fits above the keyboard (the 48 dp field, the gaps around it
 * and a 48 dp row), so the empty Spotlight shows the field alone rather than a card the keyboard cuts in half.
 */
internal const val SPOTLIGHT_STRIP_ABOVE_KEYBOARD_DP = 128f

/** How the suggestions are drawn while nothing is typed. */
internal enum class SuggestionsShape { FULL, STRIP, NONE }

/**
 * The suggestions card needs [SPOTLIGHT_TIGHT_ABOVE_KEYBOARD] of room to show whole (its heading, a card of app cells with labels).
 * A flip's cover screen or a phone on its side leaves far less above a keyboard, where that card was drawn half under the keys
 * (seen at 748x720: the field, the heading and the top of a card). With room for one row it becomes a single row of icons; with
 * less than that, nothing, and the field stands alone.
 */
internal fun suggestionsShape(aboveKeyboardDp: Float): SuggestionsShape = when {
    aboveKeyboardDp >= SPOTLIGHT_TIGHT_ABOVE_KEYBOARD.value -> SuggestionsShape.FULL
    aboveKeyboardDp >= SPOTLIGHT_STRIP_ABOVE_KEYBOARD_DP -> SuggestionsShape.STRIP
    else -> SuggestionsShape.NONE
}

/** Remembers the last apps launched from Folio, for Spotlight suggestions. Stays on the device. */
internal object RecentApps {
    private const val KEY = "recent_apps"
    private const val LAUNCHES = "launch_log"
    private const val MAX_LAUNCHES = 300
    private const val HALF_LIFE_MS = 7 * 24 * 60 * 60 * 1000.0

    fun record(context: Context, id: String) {
        val prefs = context.getSharedPreferences("folio", 0)
        val list = (listOf(id) + (prefs.getString(KEY, "") ?: "").split('\n').filter { it.isNotBlank() && it != id }).take(12)
        val log = (listOf("$id|${System.currentTimeMillis()}") + (prefs.getString(LAUNCHES, "") ?: "").split('\n').filter { it.isNotBlank() }).take(MAX_LAUNCHES)
        prefs.edit().putString(KEY, list.joinToString("\n")).putString(LAUNCHES, log.joinToString("\n")).apply()
    }

    /** Empties the recents list and the launch log (Clear Suggestions History). */
    fun clear(context: Context) {
        context.getSharedPreferences("folio", 0).edit().remove(KEY).remove(LAUNCHES).apply()
    }

    fun load(context: Context): List<String> =
        (context.getSharedPreferences("folio", 0).getString(KEY, "") ?: "").split('\n').filter { it.isNotBlank() }

    /** Frecency per app: each launch counts 1, halving every 7 days (idea credited to QuickLaunch). */
    fun frecency(context: Context, now: Long = System.currentTimeMillis()): Map<String, Double> =
        frecencyOf((context.getSharedPreferences("folio", 0).getString(LAUNCHES, "") ?: "").split('\n'), now)

    internal fun frecencyOf(lines: List<String>, now: Long): Map<String, Double> {
        val scores = HashMap<String, Double>()
        lines.forEach { line ->
            val cut = line.lastIndexOf('|'); if (cut <= 0) return@forEach
            val at = line.substring(cut + 1).toLongOrNull() ?: return@forEach
            val age = (now - at).coerceAtLeast(0)
            scores.merge(line.substring(0, cut), Math.pow(0.5, age / HALF_LIFE_MS), Double::plus)
        }
        return scores
    }
}

/** iOS-style Spotlight over Home: suggestions, apps, contacts, settings, calculator, web and AI. */
@Composable
internal fun SpotlightOverlay(visible: Boolean, progress: () -> Float, state: LauncherState, onClose: () -> Unit,
    onLaunch: (AppEntry) -> Unit, onAddToHome: (AppEntry) -> Unit, onOpenFolioSetting: (CustomizationPage, String?) -> Unit = { _, _ -> }) {
    var onStageOneBack by remember { mutableStateOf<(() -> Boolean)?>(null) }
    OverlayBackHandler(visible) {
        if (onStageOneBack?.invoke() != true) onClose()
    }
    // Composed while visible or still animating out; every layer follows the one shared spring,
    // so scrim, content and the blurred Home behind always move together.
    // Composed while visible or animating out. (A pre-warmed hidden copy measured no faster and stole
    // keyboard focus from the visible one, so it was removed.)
    var composed by remember { mutableStateOf(false) }
    if (visible) composed = true
    LaunchedEffect(visible) {
        if (!visible) { snapshotFlow { progress() }.first { it <= .001f }; composed = false }
    }
    if (!composed) return
    val lift = with(androidx.compose.ui.platform.LocalDensity.current) { 24.dp.toPx() }
    // Reduce Motion: the card only fades (the Lab's "Spotlight summon"), no lift and no scale; the back swipe does not preview either.
    val still = LocalReduceMotion.current
    // Light dim only: no full-screen background blur. The sharp Home & wallpaper are sampled by
    // PrismalAGSL's Liquid refraction, which needs a clear scene behind the spotlight card.
    val scrimAlpha = (progress() * 0.16f).coerceIn(0f, 1f)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = scrimAlpha))
        .then(if (visible) Modifier.clickable(remember { MutableInteractionSource() }, null, onClick = onClose) else Modifier))
    Box(Modifier.fillMaxSize().graphicsLayer {
        val p = progress()
        // Moves with the back swipe's preview, fades only as it closes (OverlayBack).
        alpha = OverlayBack.unpreviewed(p)
        if (still) return@graphicsLayer
        translationY = -lift * (1f - p); scaleX = .92f + .08f * p; scaleY = scaleX
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f, 0f)
    }) { SpotlightContent(state, active = visible, onClose, onLaunch, onAddToHome, onOpenFolioSetting) { handler -> onStageOneBack = handler } }
}

@Composable
private fun SpotlightContent(state: LauncherState, active: Boolean, onClose: () -> Unit, onLaunch: (AppEntry) -> Unit, onAddToHome: (AppEntry) -> Unit,
    onOpenFolioSetting: (CustomizationPage, String?) -> Unit, onRegisterStageOneBack: ((() -> Boolean)?) -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val byokScope = rememberCoroutineScope()
    val byokVersion by com.folioplus.fork.spotlight.ByokKeyVault.version.collectAsStateWithLifecycle()
    val byokConfig = remember(byokVersion) { com.folioplus.fork.spotlight.ByokKeyVault.loadConfig(context) }
    val hasByokKey = remember(byokVersion, byokConfig.provider) {
        com.folioplus.fork.core.ForkFeatureFlags.SPOTLIGHT_BYOK_AI &&
            byokConfig.provider != com.folioplus.fork.spotlight.ByokProvider.OFF &&
            com.folioplus.fork.spotlight.ByokKeyVault.hasApiKey(context, byokConfig.provider)
    }
    val byokBadge = when (byokConfig.provider) {
        com.folioplus.fork.spotlight.ByokProvider.GEMINI ->
            "${stringResource(R.string.byok_provider_gemini)} · ${byokConfig.activeModel()}"
        com.folioplus.fork.spotlight.ByokProvider.OPENAI_COMPATIBLE ->
            "${stringResource(R.string.byok_provider_openai)} · ${byokConfig.activeModel()}"
        com.folioplus.fork.spotlight.ByokProvider.OFF -> ""
    }
    var aiState by remember { mutableStateOf(com.folioplus.fork.spotlight.SpotlightAiUiState()) }
    var aiJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var aiCopied by remember { mutableStateOf(false) }
    var clipboardText by remember { mutableStateOf<String?>(null) }
    val aiSessionActive = aiState.aiSessionActive
    val aiActiveState = rememberUpdatedState(aiSessionActive)
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val windowInfo = androidx.compose.ui.platform.LocalWindowInfo.current
    val view = androidx.compose.ui.platform.LocalView.current
    var fieldFocused by remember { mutableStateOf(false) }
    val imeVisible = WindowInsets.isImeVisible

    fun submitByokTurn(
        queryText: String,
        promptLabel: String,
        systemPromptOverride: String? = null,
        resetHistory: Boolean = false,
        turnsOverride: List<com.folioplus.fork.spotlight.ByokTurn>? = null,
    ) {
        aiJob?.cancel()
        aiCopied = false
        val sys = systemPromptOverride ?: byokConfig.systemPrompt
        val nextTurns = turnsOverride ?: if (resetHistory || !aiState.active) {
            listOf(com.folioplus.fork.spotlight.ByokTurn(com.folioplus.fork.spotlight.ByokRole.USER, queryText))
        } else {
            com.folioplus.fork.spotlight.ByokClient.capHistory(
                aiState.turns + com.folioplus.fork.spotlight.ByokTurn(com.folioplus.fork.spotlight.ByokRole.USER, queryText),
            )
        }
        // Flip isThinking + active BEFORE hiding IME so Spotlight never auto-closes on IME dismissal.
        aiState = com.folioplus.fork.spotlight.SpotlightAiUiState(
            active = true,
            promptLabel = promptLabel,
            queryToRun = queryText,
            systemPrompt = sys,
            turns = nextTurns,
            streamingText = "",
            isThinking = true,
            error = null,
            errorDetail = null,
        )
        keyboard?.hide()
        focusManager.clearFocus(force = true)
        aiJob = byokScope.launch {
            val secret = withContext(Dispatchers.IO) {
                com.folioplus.fork.spotlight.ByokKeyVault.readApiKey(context, byokConfig.provider)
            }
            if (secret.isNullOrBlank()) {
                aiState = aiState.copy(isThinking = false, error = com.folioplus.fork.spotlight.ByokErrorKind.MISSING_KEY)
                return@launch
            }
            com.folioplus.fork.spotlight.ByokClient.streamConversation(
                config = byokConfig,
                apiKey = secret,
                turns = nextTurns,
                systemPromptOverride = sys,
            ).collect { event ->
                when (event) {
                    is com.folioplus.fork.spotlight.ByokStreamEvent.Token ->
                        aiState = aiState.copy(streamingText = aiState.streamingText + event.text)
                    com.folioplus.fork.spotlight.ByokStreamEvent.Done -> {
                        val finalAnswer = aiState.streamingText.trim()
                        val updatedTurns = if (finalAnswer.isNotEmpty()) {
                            com.folioplus.fork.spotlight.ByokClient.capHistory(
                                aiState.turns + com.folioplus.fork.spotlight.ByokTurn(
                                    com.folioplus.fork.spotlight.ByokRole.ASSISTANT,
                                    aiState.streamingText,
                                ),
                            )
                        } else aiState.turns
                        aiState = aiState.copy(turns = updatedTurns, streamingText = "", isThinking = false)
                    }
                    is com.folioplus.fork.spotlight.ByokStreamEvent.Error ->
                        aiState = aiState.copy(isThinking = false, error = event.kind, errorDetail = event.detail)
                }
            }
        }
    }

    fun dismissAiSession() {
        aiJob?.cancel()
        aiJob = null
        aiState = com.folioplus.fork.spotlight.SpotlightAiUiState()
        aiCopied = false
    }

    SideEffect {
        onRegisterStageOneBack {
            if (active && aiActiveState.value) {
                dismissAiSession()
                true
            } else {
                false
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose { onRegisterStageOneBack(null) }
    }
    /** Focus the field and raise the keyboard, falling back to the window's IME controller. */
    suspend fun raiseKeyboard() {
        // Android ignores keyboard requests from a window without focus (e.g. right after the side-key
        // picker, a panel or a menu closes), so wait for it first.
        snapshotFlow { windowInfo.isWindowFocused }.first { it }
        withFrameNanos { }
        // Up to about 1.5 s: a busy first frame (just after Home starts) can leave the field unattached for a while.
        repeat(20) { attempt ->
            kotlinx.coroutines.delay(if (attempt == 0) 90 else 70)
            runCatching { focus.requestFocus() }
            if (fieldFocused) {
                keyboard?.show()
                kotlinx.coroutines.delay(260)
                if (!WindowInsetsHolderIme.visible(view)) runCatching {
                    context.asActivity()?.window?.let { w ->
                        androidx.core.view.WindowCompat.getInsetsController(w, view).show(androidx.core.view.WindowInsetsCompat.Type.ime())
                    }
                }
                return
            }
        }
    }
    LaunchedEffect(active) {
        // Keyboard only after Spotlight's first frames are on screen and the field is attached
        // (idea credited to QuickLaunch).
        if (active) raiseKeyboard() else {
            query = ""
            aiJob?.cancel()
            aiJob = null
            aiState = com.folioplus.fork.spotlight.SpotlightAiUiState()
            aiCopied = false
            clipboardText = null
            focusManager.clearFocus(force = true)
        }
    }
    LaunchedEffect(active, windowInfo.isWindowFocused, hasByokKey, byokConfig.clipboardQuickChips) {
        if (active && windowInfo.isWindowFocused && hasByokKey && byokConfig.clipboardQuickChips) {
            clipboardText = runCatching {
                val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                val raw = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)
                com.folioplus.fork.spotlight.SpotlightByokPolicy.usableClipboardText(raw)
            }.getOrNull()
        } else if (!active || !hasByokKey || !byokConfig.clipboardQuickChips) {
            clipboardText = null
        }
    }
    // Coming back to Spotlight (permission prompt, shade, app switch) brings the keyboard back unless an AI answer is active.
    LaunchedEffect(active, windowInfo.isWindowFocused) {
        if (active && windowInfo.isWindowFocused && !imeVisible && !aiActiveState.value) {
            kotlinx.coroutines.delay(150)
            // If focus never landed (the window lost focus while Spotlight opened), try again from the start.
            if (!aiActiveState.value) {
                if (fieldFocused) keyboard?.show() else raiseKeyboard()
            }
        }
    }
    // Hiding the keyboard (Back, or the keyboard's own hide button) dismisses Spotlight too, like iOS: the keyboard is
    // Spotlight's input, so once it's gone the search is over. Paused cleanly while an AI session is active (#Step 4 Track 1).
    val imeTarget = WindowInsets.imeAnimationTarget.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    val imeState = androidx.compose.runtime.rememberUpdatedState(imeVisible || imeTarget)
    val configState = androidx.compose.runtime.rememberUpdatedState(LocalConfiguration.current.let { Triple(it.orientation, it.screenWidthDp, it.screenHeightDp) })
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        var wasUp = false
        var wasAiActive = false
        snapshotFlow { imeState.value to aiActiveState.value }.collectLatest { (up, aiOn) ->
            if (aiOn) {
                wasAiActive = true
                wasUp = up
                return@collectLatest
            }
            if (wasAiActive) {
                // Returning from AI card to Search without IME closing Spotlight prematurely.
                wasAiActive = false
                wasUp = up
                return@collectLatest
            }
            if (up) { wasUp = true; return@collectLatest }
            if (!wasUp) return@collectLatest
            // The keyboard also drops for a moment when folding, rotating or switching to voice typing; only a
            // keyboard that stays down (and a window that kept focus and size) means the user dismissed it.
            val config = configState.value
            kotlinx.coroutines.delay(450)
            if (com.folioplus.fork.spotlight.SpotlightByokPolicy.shouldAutoCloseOnImeDismiss(
                    aiSessionActive = aiActiveState.value,
                    imeVisible = imeState.value,
                    windowFocused = windowInfo.isWindowFocused,
                ) && configState.value == config
            ) {
                wasUp = false; focusManager.clearFocus(force = true); onClose()
            }
        }
    }
    var frecency by remember { mutableStateOf(emptyMap<String, Double>()) }
    LaunchedEffect(active) { if (active) frecency = withContext(Dispatchers.IO) { RecentApps.frecency(context) } }
    val wide = LocalConfiguration.current.fitsRegularHomeLayout()

    val apps = remember(state.apps, state.hiddenApps) { state.apps.filter { it.id !in state.hiddenApps } }
    // Suggestions for this time of day first, then recent and dock apps to fill the row.
    // On opening, a fresh shared ranking shows at once (reading it never waits); the full one follows from the IO thread.
    val timely by produceState(emptyList<AppEntry>(), apps, active) {
        if (!active) return@produceState
        Suggestions.cachedForNow(context, apps)?.let { value = it }
        value = withContext(Dispatchers.IO) { Suggestions.forNow(context, apps) }
    }
    val recent = remember(apps, frecency, timely) {
        val byId = apps.associateBy { it.id }
        (timely + frecency.entries.sortedByDescending { it.value }.mapNotNull { byId[it.key] } +
            RecentApps.load(context).mapNotNull(byId::get) + state.dock.mapNotNull { it?.let(byId::get) }).distinctBy { it.id }.take(8)
    }
    val q = query.trim()
    fun shows(section: SpotlightSection) = section.name !in state.spotlightHidden
    val appHits = remember(q, apps, frecency) { if (q.isEmpty()) emptyList() else rankApps(apps, q, frecency) }
    val configuration = LocalConfiguration.current
    // The room above the keyboard. A flip's cover screen or a phone on its side leaves little more than the field and half a
    // result, so below this the chrome shrinks (less padding, no Top Hit heading, a smaller icon) and a hit shows whole.
    val aboveKeyboard = configuration.screenHeightDp.dp -
        with(androidx.compose.ui.platform.LocalDensity.current) { WindowInsets.imeAnimationTarget.getBottom(this).toDp() }
    val tight = aboveKeyboard < SPOTLIGHT_TIGHT_ABOVE_KEYBOARD
    // Not even one compact row fits: the top hit rides in the field (below) and no row is drawn for the keyboard to cut in half.
    val inlineHit = tight && aboveKeyboard < SPOTLIGHT_INLINE_HIT_ABOVE_KEYBOARD && appHits.isNotEmpty()
    val shortcuts = remember(context, configuration) { systemSettingShortcuts(context) }
    val settingsLabel = stringResource(R.string.settings)
    val settingsVisible = shows(SpotlightSection.SETTINGS)
    val settingHits = remember(q, shortcuts, settingsLabel, settingsVisible) {
        if (settingsVisible) searchSystemSettings(shortcuts, q, settingsLabel) else emptyList()
    }
    // Folio's own settings and pages, found the way Settings search finds them (the same index and gates), under the same Settings switch as the phone's.
    val folioHits = remember(q, settingsVisible, configuration) { if (settingsVisible && q.isNotEmpty()) folioSettingHits(context, q) else emptyList() }
    val math = remember(q) { evaluateMath(q) }
    var contactsGranted by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) }
    val contactsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { contactsGranted = it }
    val contacts by produceState(emptyList<ContactHit>(), q, contactsGranted) {
        if (contactsGranted && q.length >= 2) kotlinx.coroutines.delay(150) // debounce typing
        value = if (contactsGranted && q.length >= 2) withContext(Dispatchers.IO) { queryContacts(context, q) } else emptyList()
    }
    val launch = { app: AppEntry -> onClose(); onLaunch(app) }
    val start = { intent: Intent -> onClose(); runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; Unit }
    fun openSetting(setting: SystemSettingShortcut) {
        if (openSystemSetting(context, setting.action)) onClose()
        else android.widget.Toast.makeText(context, R.string.phone_settings_unavailable, android.widget.Toast.LENGTH_SHORT).show()
    }

    // imeAnimationTarget changes once per keyboard show/hide (not every animation frame), so results
    // re-layout a single time instead of on each frame of the keyboard sliding in.
    // macOS Floating Liquid Glass Command Palette: centered upper-viewport frosted window.
    val paletteTone = com.folioplus.fork.glass.LocalLiquidGlassTone.current
    val glassEnabled = com.folioplus.fork.core.ForkFeatureFlags.SIDEBAR_CONTINUOUS_SCROLL_AND_CAPSULE
    val spotLook = com.folioplus.fork.glass.LiquidGlassLook.resolve(
        level = maxOf(com.folioplus.fork.glass.LocalLiquidGlassLook.current.level, 0.55f),
        onLight = paletteTone.darkModeMix < 0.5f,
        solid = LocalSolidGlass.current,
    ) // [FOLIO+]
    val inkColor = paletteTone.inkColor
    val secondaryInk = inkColor.copy(alpha = 0.62f)
    val fieldScope = rememberCoroutineScope()
    val fieldInteraction = remember { MutableInteractionSource() }
    val aiChipInteraction = remember { MutableInteractionSource() }
    val stillMotion = LocalReduceMotion.current
    val maxWindowHeight = (aboveKeyboard - 32.dp).coerceAtLeast(if (tight) 136.dp else 220.dp)
    val paletteShape = RoundedCornerShape(FolioRadius.FLOATING_SPOTLIGHT.dp)
    FoldAvoidingBox(contentAlignment = Alignment.TopCenter) {
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.folioSafeTop)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.imeAnimationTarget))
                .padding(horizontal = FolioSpace.MEDIUM.dp)
                .padding(top = if (tight) FolioSpace.SMALL.dp else FolioSpace.XL.dp, bottom = FolioSpace.MEDIUM.dp)
                .clickable(remember { MutableInteractionSource() }, null) {
                    focusManager.clearFocus(force = true); keyboard?.hide(); onClose()
                },
            contentAlignment = Alignment.TopCenter,
        ) {
            LiquidGlassSurface(
                role = GlassSurfaceRole.HOME_WALLPAPER_GLASS,
                surfaceKind = com.folioplus.fork.glass.GlassSurfaceKind.SPOTLIGHT_WINDOW,
                cornerRadius = FolioRadius.FLOATING_SPOTLIGHT.dp,
                look = spotLook,
                screenAlignedWindowCoords = true,
                reduceMotion = stillMotion,
                enabled = glassEnabled,
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .wrapContentHeight()
                    .heightIn(max = maxWindowHeight)
                    .animateContentSize(FolioMotion.spring(FolioMotion.Quick))
                    .clip(paletteShape)
                    .then(
                        if (glassEnabled) Modifier
                        else Modifier.background(SpotGlass, paletteShape).border(FolioGlass.edge, paletteShape),
                    )
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .testTag("spotlight"),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    // Unified top search header (macOS Spotlight style) inside the single palette window.
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = if (tight) 48.dp else 56.dp)
                            .liquidGlassSquish(fieldInteraction, intensity = 0.65f)
                            .clickable(fieldInteraction, null) { fieldScope.launch { raiseKeyboard() } }
                            .padding(start = FolioSpace.COMFY.dp, end = FolioSpace.SMALL.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (aiSessionActive) Icons.Rounded.AutoAwesome else Icons.Rounded.Search,
                            contentDescription = null,
                            tint = if (aiSessionActive) LocalAccent.current.ink else inkColor.copy(alpha = 0.78f),
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.weight(1f)) {
                            val submitByokSearch: () -> Boolean = {
                                val p = if (hasByokKey) com.folioplus.fork.spotlight.SpotlightByokPolicy.stripQuestionPrefix(q) else null
                                when {
                                    p != null -> { submitByokTurn(p, p, resetHistory = !aiSessionActive); true }
                                    hasByokKey && aiSessionActive && q.isNotEmpty() -> { query = ""; submitByokTurn(q, q, resetHistory = false); true }
                                    else -> false
                                }
                            }
                            if (query.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.spotlight_placeholder_macos),
                                    color = inkColor.copy(alpha = 0.52f),
                                    fontSize = FolioType.BODY.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focus)
                                    .onFocusChanged { fieldFocused = it.isFocused }
                                    .testTag("spotlight-field"),
                                singleLine = true,
                                textStyle = TextStyle(color = inkColor, fontSize = FolioType.BODY.sp),
                                cursorBrush = SolidColor(inkColor),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = {
                                    when {
                                        submitByokSearch() -> Unit
                                        appHits.isNotEmpty() -> launch(appHits.first())
                                        folioHits.isNotEmpty() -> folioHits.first().let { hit -> onClose(); onOpenFolioSetting(hit.page, hit.focus) }
                                        settingHits.isNotEmpty() -> openSetting(settingHits.first())
                                        q.isNotEmpty() -> { onClose(); openEnterSearch(context, state, q) }
                                    }
                                }),
                            )
                        }
                        if (inlineHit) appHits.firstOrNull()?.let { top ->
                            Box(
                                Modifier
                                    .size(FolioTouch.MIN.dp)
                                    .clip(CircleShape)
                                    .clickable(onClickLabel = top.label) { launch(top) }
                                    .testTag("spotlight-inline-hit"),
                                contentAlignment = Alignment.Center,
                            ) {
                                AppIcon(top, top.label, Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)))
                            }
                        }
                        if (com.folioplus.fork.core.ForkFeatureFlags.SPOTLIGHT_BYOK_AI) {
                            val chipSelected = aiState.active || aiSessionActive
                            Row(
                                Modifier
                                    .padding(horizontal = FolioSpace.HAIR.dp)
                                    .heightIn(min = 32.dp)
                                    .liquidGlassSquish(aiChipInteraction, intensity = 1.0f)
                                    .clip(CircleShape)
                                    .background(
                                        if (chipSelected) LocalAccent.current.ink.copy(alpha = 0.24f)
                                        else inkColor.copy(alpha = 0.12f),
                                        CircleShape,
                                    )
                                    .border(
                                        1.dp,
                                        if (chipSelected) LocalAccent.current.ink.copy(alpha = 0.65f)
                                        else paletteTone.specularTintRgb.copy(alpha = 0.35f),
                                        CircleShape,
                                    )
                                    .clickable(interactionSource = aiChipInteraction, indication = null) {
                                        val clean = com.folioplus.fork.spotlight.SpotlightByokPolicy.stripQuestionPrefix(q) ?: q
                                        when {
                                            !hasByokKey -> {
                                                aiJob?.cancel()
                                                onClose()
                                                onOpenFolioSetting(CustomizationPage.SEARCH, context.getString(R.string.byok_ai_card_title))
                                            }
                                            aiState.active && clean.isEmpty() -> {
                                                dismissAiSession()
                                            }
                                            clean.isNotEmpty() -> {
                                                submitByokTurn(clean, clean, resetHistory = !aiSessionActive)
                                            }
                                            else -> {
                                                if (!query.startsWith("?")) query = "? $query"
                                                fieldScope.launch { raiseKeyboard() }
                                            }
                                        }
                                    }
                                    .padding(horizontal = FolioSpace.COMPACT.dp, vertical = 5.dp)
                                    .testTag("spotlight-ai-chip"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(FolioSpace.HAIR.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = if (chipSelected) LocalAccent.current.ink else inkColor.copy(alpha = 0.85f),
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = stringResource(R.string.spotlight_ai_chip),
                                    color = if (chipSelected) LocalAccent.current.ink else inkColor,
                                    fontSize = FolioType.FOOTNOTE.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        if (query.isNotEmpty()) {
                            Box(
                                Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .clickable { query = "" }
                                    .testTag("spotlight-cancel"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Cancel, stringResource(R.string.clear_text), tint = secondaryInk, modifier = Modifier.size(20.dp))
                            }
                        } else {
                            Box(
                                Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .clickable { focusManager.clearFocus(force = true); keyboard?.hide(); onClose() }
                                    .testTag("spotlight-cancel"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Close, stringResource(R.string.cancel), tint = secondaryInk, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    val resultsState = androidx.compose.foundation.lazy.rememberLazyListState()
                    if (!inlineHit) {
                        androidx.compose.material3.HorizontalDivider(color = inkColor.copy(alpha = 0.14f))
                        LazyColumn(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .edgeFade(resultsState),
                            state = resultsState,
                            verticalArrangement = Arrangement.spacedBy(FolioSpace.COMFY.dp),
                            contentPadding = PaddingValues(FolioSpace.MEDIUM.dp),
                        ) {
                if (aiState.active && com.folioplus.fork.core.ForkFeatureFlags.SPOTLIGHT_BYOK_AI) {
                    item("byok-answer-card") {
                        com.folioplus.fork.spotlight.SpotlightByokAnswerCard(
                            state = aiState,
                            providerModelBadge = byokBadge,
                            copied = aiCopied,
                            look = spotLook,
                            onStop = {
                                aiJob?.cancel()
                                val partial = aiState.streamingText.trim()
                                val updatedTurns = if (partial.isNotEmpty()) {
                                    com.folioplus.fork.spotlight.ByokClient.capHistory(
                                        aiState.turns + com.folioplus.fork.spotlight.ByokTurn(
                                            com.folioplus.fork.spotlight.ByokRole.ASSISTANT,
                                            aiState.streamingText,
                                        ),
                                    )
                                } else aiState.turns
                                aiState = aiState.copy(turns = updatedTurns, streamingText = "", isThinking = false)
                            },
                            onCopy = {
                                val textToCopy = aiState.latestAnswerText
                                if (textToCopy.isNotEmpty()) {
                                    runCatching {
                                        val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("Duolio AI", textToCopy)) // english-only
                                        aiCopied = true
                                    }
                                }
                            },
                            onCopyCode = { code ->
                                runCatching {
                                    val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("Duolio Code", code)) // english-only
                                }
                            },
                            onRegenerate = {
                                val trimmedTurns = if (aiState.turns.lastOrNull()?.role == com.folioplus.fork.spotlight.ByokRole.ASSISTANT) {
                                    aiState.turns.dropLast(1)
                                } else aiState.turns
                                val lastUser = trimmedTurns.lastOrNull { it.role == com.folioplus.fork.spotlight.ByokRole.USER }?.text
                                    ?: aiState.queryToRun
                                if (lastUser.isNotEmpty()) {
                                    submitByokTurn(
                                        queryText = lastUser,
                                        promptLabel = aiState.promptLabel,
                                        systemPromptOverride = aiState.systemPrompt,
                                        turnsOverride = trimmedTurns,
                                    )
                                }
                            },
                            onFollowUp = { followUp ->
                                submitByokTurn(followUp, followUp, resetHistory = false)
                            },
                            onDismiss = {
                                dismissAiSession()
                                fieldScope.launch { raiseKeyboard() }
                            },
                            onOpenSettings = {
                                aiJob?.cancel()
                                onClose()
                                onOpenFolioSetting(CustomizationPage.SEARCH, context.getString(R.string.byok_ai_card_title))
                            },
                        )
                    }
                }
                if (q.isEmpty()) {
                    val clip = clipboardText
                    if (clip != null && hasByokKey && byokConfig.clipboardQuickChips && !aiState.active) {
                        item("clipboard-quick-chips") {
                            com.folioplus.fork.spotlight.SpotlightClipboardQuickChips(
                                clipboardText = clip,
                                look = spotLook,
                                onAction = { action ->
                                    val (chipLabelRes, promptRes) = when (action) {
                                        com.folioplus.fork.spotlight.ClipboardQuickAction.TRANSLATE ->
                                            R.string.byok_chip_translate to R.string.byok_prompt_translate
                                        com.folioplus.fork.spotlight.ClipboardQuickAction.SUMMARIZE ->
                                            R.string.byok_chip_summarize to R.string.byok_prompt_summarize
                                        com.folioplus.fork.spotlight.ClipboardQuickAction.EXPLAIN ->
                                            R.string.byok_chip_explain to R.string.byok_prompt_explain
                                    }
                                    val chipName = context.getString(chipLabelRes)
                                    val label = "$chipName: ${clip.replace('\n', ' ').take(48)}"
                                    submitByokTurn(context.getString(promptRes, clip), label, resetHistory = true)
                                },
                            )
                        }
                    }
                    if (shows(SpotlightSection.SUGGESTIONS) && recent.isNotEmpty()) when (suggestionsShape(aboveKeyboard.value)) {
                        SuggestionsShape.FULL -> item("suggestions") {
                            Section(stringResource(R.string.suggestions)) { AppGrid(recent, launch, fullRows = true) }
                        }
                        SuggestionsShape.STRIP -> item("suggestions-strip") { SuggestionStrip(recent, launch) }
                        SuggestionsShape.NONE -> Unit
                    }
                } else {
                    val askQuery = com.folioplus.fork.spotlight.SpotlightByokPolicy.stripQuestionPrefix(q) ?: q
                    if (hasByokKey && !aiState.active && askQuery.isNotEmpty()) {
                        item("ask-ai-trigger") {
                            com.folioplus.fork.spotlight.SpotlightAskAiTriggerCard(
                                query = askQuery,
                                modelBadge = byokBadge,
                                look = spotLook,
                            ) {
                                submitByokTurn(askQuery, askQuery, resetHistory = true)
                            }
                        }
                    }
                    math?.takeIf { shows(SpotlightSection.CALCULATOR) }?.let { result -> item("math") {
                        Section(stringResource(R.string.calculator)) {
                            ResultRow(Icons.Rounded.Calculate, "= $result", q) {
                                val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                                clip.setPrimaryClip(android.content.ClipData.newPlainText("Result", result))
                            }
                        }
                    } }
                    appHits.firstOrNull()?.let { top -> item("top") {
                        Section(if (tight) null else stringResource(R.string.top_hit)) {
                            TopHit(top, homeOffer(state.layout, top.id), compact = tight, onAdd = { onAddToHome(top) }) { launch(top) }
                        }
                    } }
                    if (appHits.size > 1) item("apps") { Section(stringResource(R.string.apps)) { AppGrid(appHits.drop(1).take(8), launch) } }
                    if (folioHits.isNotEmpty()) item("folio-settings") {
                        Section(stringResource(R.string.folio_settings)) {
                            folioHits.take(FOLIO_SETTING_ROWS).forEach { hit ->
                                ResultRow(Icons.Rounded.Tune, hit.title, hit.where ?: stringResource(R.string.settings)) { onClose(); onOpenFolioSetting(hit.page, hit.focus) }
                            }
                            if (folioHits.size > FOLIO_SETTING_ROWS) Text(stringResource(R.string.more_in_settings, folioHits.size - FOLIO_SETTING_ROWS),
                                color = secondaryInk, fontSize = FolioType.FOOTNOTE.sp, modifier = Modifier.padding(horizontal = FolioSpace.SMALL.dp, vertical = FolioSpace.TINY.dp))
                        }
                    }
                    if (settingHits.isNotEmpty()) item("settings") {
                        Section(stringResource(R.string.phone_settings)) { settingHits.forEach { setting ->
                            ResultRow(Icons.Rounded.Settings, setting.title, stringResource(R.string.phone_settings)) { openSetting(setting) }
                        } }
                    }
                    if (shows(SpotlightSection.CONTACTS) && contacts.isNotEmpty()) item("contacts") {
                        Section(stringResource(R.string.contacts)) { contacts.forEach { c ->
                            ResultRow(Icons.Rounded.Person, c.name, c.address, trailing = c.address?.let { address -> {
                                // iPhone-style quick actions: message (default texting app or OpenBubbles) and call.
                                if (!address.contains('@')) SpotlightRoundAction(Icons.Rounded.Call, "Call ${c.name}") {
                                    start(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", address, null)))
                                }
                                SpotlightRoundAction(Icons.Rounded.ChatBubble, "Message ${c.name}") {
                                    Messaging.conversationIntent(context, state.messagesApp, address)?.let(start)
                                }
                            } }) { start(Intent(Intent.ACTION_VIEW, c.uri)) }
                        } }
                    } else if (shows(SpotlightSection.CONTACTS) && !contactsGranted && q.length >= 2) item("contacts-permission") {
                        Section(stringResource(R.string.contacts)) { ResultRow(Icons.Rounded.PersonSearch, stringResource(R.string.search_your_contacts), stringResource(R.string.allow_contacts_access)) {
                            contactsPermission.launch(Manifest.permission.READ_CONTACTS)
                        } }
                    }
                    if (shows(SpotlightSection.WEB)) item("web") {
                        Section(stringResource(R.string.search_the_web_ask_ai)) {
                            WebSearchChips(WebSearchTarget.chips(state.searchEngine)) { target -> onClose(); openWebSearch(context, target, q) }
                        }
                    }
                    if (!aiState.active && math == null && appHits.isEmpty() && contacts.isEmpty() && settingHits.isEmpty()) item("none") {
                        Text(stringResource(R.string.no_results_on_this_phone), color = secondaryInk, fontSize = FolioType.FOOTNOTE.sp,
                            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
                }
            }
        }
    }
    }
}

@Composable
private fun Section(title: String?, content: @Composable ColumnScope.() -> Unit) {
    val tone = com.folioplus.fork.glass.LocalLiquidGlassTone.current
    val darkTheme = com.folioplus.fork.glass.LiquidGlassToneRegistry.isDarkActive(
        LocalDuolioLiquidGlassSettings.current.toneMode,
        androidx.compose.foundation.isSystemInDarkTheme(),
    )
    val (nestedFill, nestedBorder) = DuolioPrismalResolver.nestedChildFillAndBorder(darkTheme)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp)) {
        if (title != null) Text(
            title,
            color = tone.inkColor.copy(alpha = 0.62f),
            fontSize = FolioType.FOOTNOTE.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = FolioSpace.TINY.dp),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(FolioRadius.GROUPED_CARD.dp))
                .background(nestedFill, RoundedCornerShape(FolioRadius.GROUPED_CARD.dp))
                .border(0.75.dp, nestedBorder, RoundedCornerShape(FolioRadius.GROUPED_CARD.dp)),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(FolioSpace.COMPACT.dp),
                verticalArrangement = Arrangement.spacedBy(FolioSpace.HAIR.dp),
                content = content,
            )
        }
    }
}

/**
 * The chips under a search, in as many lines as the window needs. A single scrolling line cut the last chip off at the edge with
 * nothing to say it scrolled ("Ask ChatGPT" read "Ask ChatGF", 27 Oct sweep F07), and a scrolling row hides the other chips behind a swipe.
 */
@Composable
internal fun WebSearchChips(targets: List<WebSearchTarget>, onPick: (WebSearchTarget) -> Unit) {
    val tone = com.folioplus.fork.glass.LocalLiquidGlassTone.current
    FlowRow(Modifier.fillMaxWidth().testTag("web-search-chips"), horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp),
        verticalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp)) {
        targets.forEach { target ->
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(tone.inkColor.copy(alpha = 0.11f), CircleShape)
                    .border(0.75.dp, tone.specularTintRgb.copy(alpha = 0.28f), CircleShape)
                    .clickable { onPick(target) }
                    .padding(horizontal = FolioSpace.COMFY.dp, vertical = 9.dp)
                    .testTag("web-chip-${target.name}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (target.ai) Icons.Rounded.AutoAwesome else Icons.Rounded.Public, null,
                    tint = tone.inkColor, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(target.label, color = tone.inkColor, fontSize = FolioType.COMPACT.sp)
            }
        }
    }
}

/** One row of suggested apps, icons only, for the room a short window leaves above the keyboard. Each icon says its name to TalkBack. */
@Composable
private fun SuggestionStrip(apps: List<AppEntry>, onLaunch: (AppEntry) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("spotlight-suggestion-strip")) {
        val fit = (maxWidth / (FolioTouch.MIN.dp + FolioSpace.SMALL.dp)).toInt().coerceAtLeast(1)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            apps.take(fit).forEach { app ->
                Box(Modifier.size(FolioTouch.MIN.dp).clip(RoundedCornerShape(FolioRadius.CARD.dp)).clickable(onClickLabel = app.label) { onLaunch(app) },
                    contentAlignment = Alignment.Center) {
                    AppIcon(app, app.label, Modifier.size(40.dp).clip(RoundedCornerShape(FolioRadius.CONTROL.dp)))
                }
            }
        }
    }
}

@Composable
private fun AppGrid(apps: List<AppEntry>, onLaunch: (AppEntry) -> Unit, fullRows: Boolean = false) {
    val inkColor = com.folioplus.fork.glass.LocalLiquidGlassTone.current.inkColor
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // As many ~84dp app cells as fit (four on a phone, up to eight on a wide column).
        val columns = evenColumnsOnHinge((maxWidth / 84.dp).toInt().coerceIn(4, 8), 4)
        // Suggestions show whole rows only, like iOS, so a wide column doesn't end in a lonely pair.
        val shown = if (fullRows && apps.size > columns) apps.take(apps.size / columns * columns) else apps
        Column(verticalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp)) {
            shown.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { app ->
                        val view = androidx.compose.ui.platform.LocalView.current
                        val ctx = LocalContext.current
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(FolioRadius.CARD.dp))
                            .combinedClickable(onClick = { onLaunch(app) }, onLongClick = {
                                // Long-press to drag into split screen beside the app that's open.
                                startSplitDrag(view, ctx, app.component, app.user, app.label, app.icon)
                            }).padding(vertical = FolioSpace.SNUG.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            AppIcon(app, app.label, Modifier.size(52.dp).clip(RoundedCornerShape(13.dp)))
                            Text(app.label, color = inkColor, fontSize = FolioType.CAPTION.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = FolioSpace.TINY.dp, start = FolioSpace.HAIR.dp, end = FolioSpace.HAIR.dp))
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun TopHit(app: AppEntry, offer: HomeOffer, compact: Boolean = false, onAdd: () -> Unit, onClick: () -> Unit) {
    val inkColor = com.folioplus.fork.glass.LocalLiquidGlassTone.current.inkColor
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(FolioRadius.CARD.dp)).clickable(onClick = onClick).padding(if (compact) FolioSpace.TINY.dp else FolioSpace.SMALL.dp),
        verticalAlignment = Alignment.CenterVertically) {
        AppIcon(app, null, Modifier.size(if (compact) 44.dp else 56.dp).clip(RoundedCornerShape(FolioRadius.CARD.dp)))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, color = inkColor, fontSize = FolioType.BODY.sp, fontWeight = FontWeight.SemiBold)
            val kind = if (app.profileLabel == stringResource(R.string.personal)) stringResource(R.string.application) else stringResource(R.string.profile_app, app.profileLabel)
            // Where the app already is, in words, instead of a button that could do nothing.
            val where = when (offer) {
                HomeOffer.Add -> null
                HomeOffer.OnHome -> stringResource(R.string.on_home)
                is HomeOffer.InFolder -> stringResource(R.string.in_folder_name, offer.title)
            }
            // The words fade into each other when the app lands on Home, and the + leaves with a fade and a shrink (a fade alone with
            // Reduce Motion), so the row settles instead of jumping when Open takes its place.
            androidx.compose.animation.AnimatedContent(if (where == null) kind else "$kind · $where", label = "top hit where",
                transitionSpec = { androidx.compose.animation.ContentTransform(
                    androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(FolioMotion.FADE_MS)),
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(FolioMotion.FADE_MS))) }) { text ->
                Text(text, color = inkColor.copy(alpha = .62f), fontSize = FolioType.FOOTNOTE.sp)
            }
        }
        val reduce = LocalReduceMotion.current
        androidx.compose.animation.AnimatedVisibility(offer == HomeOffer.Add,
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(FolioMotion.FADE_MS)) +
                (if (reduce) androidx.compose.animation.EnterTransition.None else androidx.compose.animation.expandHorizontally(FolioMotion.spring(FolioMotion.Quick))),
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(FolioMotion.FADE_MS)) +
                (if (reduce) androidx.compose.animation.ExitTransition.None else androidx.compose.animation.shrinkHorizontally(FolioMotion.spring(FolioMotion.Quick)))) {
            SpotlightRoundAction(Icons.Rounded.Add, stringResource(R.string.add_to_home), onAdd)
        }
        Text(stringResource(R.string.open), color = inkColor, fontSize = FolioType.FOOTNOTE.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(inkColor.copy(alpha = .14f)).padding(horizontal = FolioSpace.COMFY.dp, vertical = FolioSpace.SNUG.dp))
    }
}

@Composable
private fun ResultRow(icon: ImageVector, title: String, subtitle: String?, trailing: (@Composable RowScope.() -> Unit)? = null, onClick: () -> Unit) {
    val inkColor = com.folioplus.fork.glass.LocalLiquidGlassTone.current.inkColor
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(FolioRadius.ROW.dp)).clickable(onClick = onClick).padding(horizontal = FolioSpace.SMALL.dp, vertical = FolioSpace.COMPACT.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(inkColor.copy(alpha = .12f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = inkColor, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = inkColor, fontSize = FolioType.SUBHEAD.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            subtitle?.let { Text(it, color = inkColor.copy(alpha = .62f), fontSize = FolioType.GROUP_LABEL.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        trailing?.let { Row(horizontalArrangement = Arrangement.spacedBy(FolioSpace.SMALL.dp), content = it) }
    }
}

@Composable
private fun SpotlightRoundAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    val inkColor = com.folioplus.fork.glass.LocalLiquidGlassTone.current.inkColor
    // The circle is still 36 dp; the tap is 48 (A11Y-1). The target is the box around it, not the circle.
    Box(Modifier.size(FolioTouch.MIN.dp).clickable(onClickLabel = label, onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(inkColor.copy(alpha = .14f)), contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = inkColor, modifier = Modifier.size(18.dp))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Search logic

/**
 * Whether an app answers to [query] in a plain A–Z list (the App Library, the dock's and an icon stack's choosers):
 * the name you gave it or the one Android gives it, as typed or in pinyin. Spotlight ranks its results, with [rankApps].
 */
internal fun appMatches(app: AppEntry, query: String): Boolean =
    app.label.contains(query, true) || app.systemLabel.contains(query, true) || Pinyin.matches(app.label, query) || Pinyin.matches(app.systemLabel, query)

/**
 * Prefix beats word-start beats substring beats initials ("gm" → Google Maps). An app you renamed is still
 * found by the name Android gives it, after everything matching the name you chose.
 */
internal fun rankApps(apps: List<AppEntry>, query: String, frecency: Map<String, Double> = emptyMap()): List<AppEntry> {
    val boost: (AppEntry) -> Double = { frecency[it.id] ?: 0.0 }
    val hits = rankByLabel(apps, query, boost) { it.label }
    val matched = hits.mapTo(mutableSetOf(), AppEntry::id)
    val renamed = apps.filter { it.label != it.systemLabel && it.id !in matched }
    return if (renamed.isEmpty()) hits else hits + rankByLabel(renamed, query, boost) { it.systemLabel }
}

/** Label ranking used by Spotlight; shorter labels win ties. Pure, so it's unit-tested. */
internal fun <T> rankByLabel(items: List<T>, query: String, boost: (T) -> Double = { 0.0 }, label: (T) -> String): List<T> {
    val q = query.lowercase()
    return items.mapNotNull { item ->
        val text = label(item).lowercase()
        // A Chinese name also answers to its pinyin, joined ("weixin") and by initials ("wx"), like iOS.
        val pinyin = Pinyin.syllables(text)
        val score = listOfNotNull(labelScore(text, text.split(' ', '-', '.', '_').filter { it.isNotEmpty() }, q),
            pinyin.takeIf { it.isNotEmpty() }?.let { labelScore(it.joinToString(""), it, q) }).minOrNull()
        score?.let { Triple(it, item, label(item).length) }
    }.sortedWith(compareBy<Triple<Int, T, Int>>({ it.first }, { -boost(it.second) }, { it.third })).map { it.second }
}

private fun labelScore(text: String, words: List<String>, q: String): Int? = when {
    text == q -> 0
    text.startsWith(q) -> 1
    words.any { it.startsWith(q) } -> 2
    text.contains(q) -> 3
    words.joinToString("") { it.take(1) }.startsWith(q) -> 4
    isSubsequence(q, text) -> 5 // fuzzy: letters in order ("spfy" → Spotify)
    else -> null
}

internal fun isSubsequence(needle: String, hay: String): Boolean {
    if (needle.length < 2) return false
    var i = 0
    for (c in hay) if (i < needle.length && c == needle[i]) i++
    return i == needle.length
}

/** Evaluates simple arithmetic like "12*(3+4)/2". Returns null when the query isn't math. */
internal fun evaluateMath(input: String): String? {
    val text = input.replace('×', '*').replace('÷', '/').replace(" ", "")
    if (text.length < 3 || !text.any { it in "+-*/^%" } || !text.all { it.isDigit() || it in "+-*/^%.()" }) return null
    // Phone numbers and dates ("555-1234", "2026-09-12") aren't sums.
    if (Regex("""^\d+(-\d+)+$""").matches(text)) return null
    return runCatching {
        val parser = MathParser(text)
        val value = parser.expression()
        if (!parser.done || value.isNaN() || value.isInfinite()) null
        else if (value == Math.rint(value) && kotlin.math.abs(value) < 1e15) value.toLong().toString()
        else String.format(java.util.Locale.ROOT, "%.6f", value).trimEnd('0').trimEnd('.')
    }.getOrNull()
}

private class MathParser(private val text: String) {
    private var i = 0
    val done get() = i == text.length
    private fun peek() = text.getOrNull(i)
    fun expression(): Double {
        var v = term()
        while (peek() == '+' || peek() == '-') { val op = text[i++]; val r = term(); v = if (op == '+') v + r else v - r }
        return v
    }
    private fun term(): Double {
        var v = power()
        while (peek() == '*' || peek() == '/' || peek() == '%') {
            val op = text[i++]; val r = power()
            v = when (op) { '*' -> v * r; '/' -> v / r; else -> v % r }
        }
        return v
    }
    private fun power(): Double { val b = unary(); return if (peek() == '^') { i++; Math.pow(b, power()) } else b }
    private fun unary(): Double {
        if (peek() == '-') { i++; return -unary() }
        if (peek() == '(') { i++; val v = expression(); require(peek() == ')'); i++; return v }
        val start = i
        while (peek()?.let { it.isDigit() || it == '.' } == true) i++
        return text.substring(start, i).toDouble()
    }
}

private data class ContactHit(val name: String, val address: String?, val uri: Uri)

private fun queryContacts(context: Context, query: String): List<ContactHit> = runCatching {
    val uri = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_FILTER_URI, Uri.encode(query))
    context.contentResolver.query(uri, arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.LOOKUP_KEY,
        ContactsContract.Contacts.DISPLAY_NAME_PRIMARY), null, null, null)?.use { c ->
        buildList {
            while (c.moveToNext() && size < 5) {
                val id = c.getLong(0)
                add(ContactHit(c.getString(2) ?: continue, contactAddress(context, id),
                    ContactsContract.Contacts.getLookupUri(id, c.getString(1)) ?: ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, id)))
            }
        }
    } ?: emptyList()
}.getOrDefault(emptyList())

/** The contact's primary phone number, else their first email (for Message / Call buttons). */
private fun contactAddress(context: Context, contactId: Long): String? {
    fun first(uri: Uri, column: String, contactColumn: String, primary: String) = runCatching {
        context.contentResolver.query(uri, arrayOf(column), "$contactColumn = ?", arrayOf(contactId.toString()), "$primary DESC")
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()
    return first(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, ContactsContract.CommonDataKinds.Phone.NUMBER,
        ContactsContract.CommonDataKinds.Phone.CONTACT_ID, ContactsContract.CommonDataKinds.Phone.IS_PRIMARY)
        ?: first(ContactsContract.CommonDataKinds.Email.CONTENT_URI, ContactsContract.CommonDataKinds.Email.ADDRESS,
            ContactsContract.CommonDataKinds.Email.CONTACT_ID, ContactsContract.CommonDataKinds.Email.IS_PRIMARY)
}

private val SpotGlass = FolioGlass.card

/** Whether the IME is actually on screen for [view]'s window. */
private object WindowInsetsHolderIme {
    fun visible(view: android.view.View): Boolean =
        androidx.core.view.ViewCompat.getRootWindowInsets(view)?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
}
