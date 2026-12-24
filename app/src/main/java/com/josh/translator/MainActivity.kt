package com.josh.translator

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// TingDong 聽懂 identity palette. Vars (not vals) so the dark theme can
// swap the whole set at the start of composition; single-activity app.
internal val Blue = Color(0xFF2563EB)
internal val Amber = Color(0xFFF59E0B)
internal val ListenRed = Color(0xFFDC2626)
internal var DeepBlue = Color(0xFF1E40AF)
internal var WarmBg = Color(0xFFFFF8F0)
internal var WarmCard = Color(0xFFFFF1DE)
internal var SoftBlueCard = Color(0xFFE3EDFF)
internal var CardBg = Color.White
internal var OutputTint = Color(0xFFF4F7FF)
internal var HeaderBg = Color(0xFF1E40AF)
internal var PillBg = Color(0xFF2B4C9B)
internal var Ink = Color(0xFF1F2430)
internal var Muted = Color(0xFF6B7280)
internal var PlaceholderInk = Color(0xFF8A8FA3)

private fun applyPalette(dark: Boolean) {
    if (dark) {
        DeepBlue = Color(0xFF93B8FF)
        WarmBg = Color(0xFF171310)
        WarmCard = Color(0xFF332619)
        SoftBlueCard = Color(0xFF1D2A47)
        CardBg = Color(0xFF241D17)
        OutputTint = Color(0xFF1D2A47)
        HeaderBg = Color(0xFF1D2A47)
        PillBg = Color(0xFF2B4C9B)
        Ink = Color(0xFFF5EFE6)
        Muted = Color(0xFFB8AC9C)
        PlaceholderInk = Color(0xFF9A8F80)
    } else {
        DeepBlue = Color(0xFF1E40AF)
        WarmBg = Color(0xFFFFF8F0)
        WarmCard = Color(0xFFFFF1DE)
        SoftBlueCard = Color(0xFFE3EDFF)
        CardBg = Color.White
        OutputTint = Color(0xFFF4F7FF)
        HeaderBg = Color(0xFF1E40AF)
        PillBg = Color(0xFF2B4C9B)
        Ink = Color(0xFF1F2430)
        Muted = Color(0xFF6B7280)
        PlaceholderInk = Color(0xFF8A8FA3)
    }
}

private const val PREFS_NAME = "translator_prefs"
private const val PREF_EXAMPLES_DISMISSED = "examples_dismissed"
private const val PREF_AUTO_SPEAK = "auto_speak"

private data class HistoryItem(val direction: Direction, val input: String, val output: String)

private enum class VoiceAction(val label: String) {
    INSTALL_TTS_VOICE("Install voice"),
    OPEN_TTS_SETTINGS("TTS settings"),
    OPEN_APP_SETTINGS("App settings"),
    OPEN_VOICE_SETTINGS("Voice settings")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        try {
            setContent {
                val dark = isSystemInDarkTheme()
                applyPalette(dark)
                MaterialTheme(
                    colorScheme = if (dark) {
                        darkColorScheme(
                            primary = Blue,
                            onPrimary = Color.White,
                            background = WarmBg,
                            surface = CardBg,
                            onSurface = Ink
                        )
                    } else {
                        lightColorScheme(
                            primary = Blue,
                            onPrimary = Color.White,
                            background = WarmBg,
                            surface = CardBg,
                            onSurface = Ink
                        )
                    }
                ) {
                    Surface(modifier = Modifier.fillMaxSize(), color = WarmBg) {
                        AppRoot()
                    }
                }
            }
        } catch (t: Throwable) {
            // Last-resort fallback: the app must open and explain itself
            // instead of crashing, whatever went wrong above.
            val fallback = android.widget.TextView(this).apply {
                text = "TingDong 聽懂 could not start its main screen.\n\n" +
                    "${t.javaClass.simpleName}: ${t.message ?: "unknown error"}\n\n" +
                    "Please screenshot this and send it to the developer."
                textSize = 18f
                setPadding(48, 48, 48, 48)
            }
            setContentView(fallback)
        }
    }
}

/**
 * v0.3 layout: compact header + status pill, direction row, then the input
 * window immediately followed by the output window — both stay visible
 * together without scrolling (the scrollable area below only holds the
 * temporary examples demo, recent history, and footer). Examples are a
 * demo only: they auto-hide after the first successful translation and
 * stay hidden (persisted), with a tiny footer link to reopen them.
 */
/**
 * v0.7 account gate: public build requires an account (Google or
 * email/password — guest mode removed). A stored
 * session goes straight to the offline translator. If Firebase
 * config is missing/broken, AuthScreen shows a friendly setup/retry
 * screen — never a crash, never a silent guest entry. The owner
 * build bypasses auth entirely as "Josh · Owner".
 */
@Composable
private fun AppRoot() {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    // Clear the retired v0.6 guest flag so old installs can't
    // bypass the account gate.
    remember {
        runCatching { prefs.edit().remove("guest_mode").apply() }
        true
    }
    // Defensive startup: any auth/config/Keystore failure shows
    // the sign-in/retry screen, never crashes at launch.
    var session by remember {
        mutableStateOf(runCatching { SessionStore.load(context) }.getOrNull())
    }
    var showAccount by remember { mutableStateOf(false) }

    // Best-effort lastActiveAt sync when online; no-op offline.
    // Throttled inside the client; never crash for analytics.
    LaunchedEffect(session?.uid) {
        session?.let {
            runCatching { FirebaseAuthClient.touchLastActive(context, it) }
        }
    }

    val owner = remember {
        runCatching { OwnerBuild.isOwner(context) }.getOrDefault(false)
    }

    when {
        owner && showAccount -> OwnerProfileScreen(
            onBack = { showAccount = false }
        )
        owner -> TranslatorScreen(
            accountLabel = "Josh · Owner",
            onAccount = { showAccount = true }
        )
        showAccount && session != null -> ProfileScreen(
            session = session!!,
            onBack = { showAccount = false },
            onSignedOut = {
                session = null
                showAccount = false
            }
        )
        session == null -> AuthScreen(
            onSignedIn = { signedIn ->
                session = signedIn
                showAccount = false
            }
        )
        else -> TranslatorScreen(
            accountLabel = session!!.let {
                it.name.ifBlank { it.email }.substringBefore("@")
            },
            onAccount = { showAccount = true }
        )
    }
}

@Composable
private fun TranslatorScreen(
    accountLabel: String = "Sign in",
    onAccount: () -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    // Engine creation is guarded: if ML Kit cannot initialize on this
    // device, the screen still opens and shows the error as a status.
    var engine by remember {
        mutableStateOf<TranslationEngine?>(
            runCatching { MlKitTranslationEngine() }.getOrNull()
        )
    }

    var direction by remember { mutableStateOf(Direction.EN_TO_ZH) }
    var input by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var status by remember { mutableStateOf(ModelStatus.UNKNOWN) }
    var statusMessage by remember { mutableStateOf("Checking offline models…") }
    var statusExpanded by remember { mutableStateOf(false) }
    var requireWifi by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    val history = remember { mutableStateListOf<HistoryItem>() }

    // Examples are a temporary demo, not a permanent section.
    var showExamples by remember {
        mutableStateOf(!prefs.getBoolean(PREF_EXAMPLES_DISMISSED, false))
    }
    var examplesReopenedManually by remember { mutableStateOf(false) }

    // Voice state.
    var autoSpeak by remember {
        mutableStateOf(prefs.getBoolean(PREF_AUTO_SPEAK, false))
    }
    var listening by remember { mutableStateOf(false) }
    var listeningNote by remember { mutableStateOf("") }
    // v0.7.3: live mic level + elapsed time while listening, so a
    // long utterance visibly keeps hearing instead of cutting off.
    var listeningLevel by remember { mutableStateOf(0f) }
    var listeningElapsedSec by remember { mutableStateOf(0L) }
    var speakingOutput by remember { mutableStateOf(false) }
    var voiceMessage by remember { mutableStateOf<String?>(null) }
    var voiceAction by remember { mutableStateOf<VoiceAction?>(null) }

    val speaker = remember { Speaker(context) }
    val speechListener = remember { SpeechListener(context) }
    // v0.4: Mandarin hearing is app-owned (Vosk model downloaded once
    // into the app) because this phone offers no zh-TW offline pack.
    val mandarinListener = remember { MandarinListener(context) }
    var mandarinPackInstalled by remember {
        mutableStateOf(MandarinPack.isInstalled(context))
    }
    var packDownloading by remember { mutableStateOf(false) }
    var packProgress by remember { mutableStateOf(0f) }
    var packMessage by remember { mutableStateOf<String?>(null) }
    var packDownloadJob by remember { mutableStateOf<Job?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            // v0.7.1: navigating to Profile disposes this screen.
            // Detach callbacks first so late TTS/recognizer events
            // can't touch disposed state, and never close ML Kit
            // while a translation may still be in flight natively
            // (closing under an in-flight call can crash the
            // process minutes later). Leaking one engine on a
            // busy dispose is safer than a native crash.
            speaker.onSpeakingChanged = null
            speaker.onError = null
            speechListener.onPartial = null
            speechListener.onFinal = null
            speechListener.onErrorMessage = null
            speechListener.onListeningChanged = null
            speechListener.onLevel = null
            mandarinListener.onPartial = null
            mandarinListener.onFinal = null
            mandarinListener.onErrorMessage = null
            mandarinListener.onListeningChanged = null
            mandarinListener.onLevel = null
            runCatching { speaker.shutdown() }
            runCatching { speechListener.destroy() }
            runCatching { mandarinListener.destroy() }
            runCatching { packDownloadJob?.cancel() }
            if (!busy) runCatching { engine?.close() }
        }
    }

    fun obtainEngine(): TranslationEngine =
        engine ?: runCatching { MlKitTranslationEngine() }
            .getOrElse { e ->
                throw IllegalStateException(
                    "Translation engine could not start: ${e.message ?: e.javaClass.simpleName}",
                    e
                )
            }
            .also { engine = it }

    fun showVoiceError(message: String, action: VoiceAction?) {
        voiceMessage = message
        voiceAction = action
    }

    fun speakText(text: String, speechTag: String, isOutput: Boolean) {
        if (text.isBlank()) return
        speechListener.cancel()
        mandarinListener.cancel()
        speakingOutput = isOutput
        speaker.speak(text, speechTag)
    }

    // Wire voice callbacks once; they only touch state setters.
    LaunchedEffect(Unit) {
        speaker.onSpeakingChanged = { speaking ->
            if (!speaking) speakingOutput = false
        }
        speaker.onError = { message, missingData ->
            speakingOutput = false
            showVoiceError(
                message,
                if (missingData) VoiceAction.INSTALL_TTS_VOICE
                else VoiceAction.OPEN_TTS_SETTINGS
            )
        }
        speechListener.onListeningChanged = { isListening ->
            listening = isListening
            if (!isListening) {
                listeningNote = ""
                listeningLevel = 0f
            }
        }
        speechListener.onLevel = { level -> listeningLevel = level }
        speechListener.onPartial = { partial -> input = partial }
        speechListener.onErrorMessage = { message ->
            val action = when {
                message.contains("permission", ignoreCase = true) ->
                    VoiceAction.OPEN_APP_SETTINGS
                message.contains("pack", ignoreCase = true) ||
                    message.contains("not available", ignoreCase = true) ->
                    VoiceAction.OPEN_VOICE_SETTINGS
                else -> null
            }
            showVoiceError(message, action)
        }
        mandarinListener.onListeningChanged = { isListening ->
            listening = isListening
            if (!isListening) {
                listeningNote = ""
                listeningLevel = 0f
            }
        }
        mandarinListener.onLevel = { level -> listeningLevel = level }
        mandarinListener.onPartial = { partial -> input = partial }
        mandarinListener.onErrorMessage = { message ->
            showVoiceError(message, null)
        }
        // onFinal is set below, once translate() exists.
    }

    // Elapsed listening clock (v0.7.3): long speech shows 0:07,
    // 0:23, … so the speaker knows TingDong is still hearing.
    LaunchedEffect(listening) {
        if (listening) {
            listeningElapsedSec = 0L
            val startedAt = System.currentTimeMillis()
            while (true) {
                delay(250)
                listeningElapsedSec =
                    (System.currentTimeMillis() - startedAt) / 1000
            }
        } else {
            listeningElapsedSec = 0L
            listeningLevel = 0f
        }
    }

    LaunchedEffect(Unit) {
        runCatching { obtainEngine().checkModelsDownloaded() }
            .onSuccess { downloaded ->
                if (downloaded) {
                    status = ModelStatus.READY
                    statusMessage = "Offline models ready. Translation works without internet."
                } else {
                    status = ModelStatus.NOT_DOWNLOADED
                    statusMessage =
                        "Models not downloaded yet. One-time download (about 30 MB per language), then translation works fully offline."
                }
            }
            .onFailure { e ->
                status = ModelStatus.ERROR
                statusMessage =
                    "Could not check models yet (${e.javaClass.simpleName}: " +
                        "${e.message ?: "unknown error"}). " +
                        "Tap Download models when you are online."
            }
    }

    fun dismissExamples(persist: Boolean) {
        showExamples = false
        examplesReopenedManually = false
        if (persist) {
            prefs.edit().putBoolean(PREF_EXAMPLES_DISMISSED, true).apply()
        }
    }

    fun downloadModels() {
        if (busy) return
        busy = true
        status = ModelStatus.DOWNLOADING
        statusMessage = if (requireWifi) {
            "Downloading models… waiting for Wi-Fi if needed."
        } else {
            "Downloading models…"
        }
        scope.launch {
            runCatching { obtainEngine().downloadModels(requireWifi) }
                .onSuccess {
                    status = ModelStatus.READY
                    statusMessage =
                        "Offline models ready. Try airplane mode — translation still works."
                }
                .onFailure { e ->
                    status = ModelStatus.ERROR
                    statusMessage =
                        "Download failed: ${e.message ?: "unknown error"}. " +
                            "Check your connection" +
                            if (requireWifi) " and Wi-Fi, then try again." else " and try again."
                }
            busy = false
        }
    }

    fun translate(textOverride: String? = null, fromVoice: Boolean = false) {
        val text = (textOverride ?: input).trim()
        if (text.isEmpty() || busy) return
        val dir = direction
        busy = true
        copied = false
        scope.launch {
            runCatching {
                if (status != ModelStatus.READY) {
                    status = ModelStatus.DOWNLOADING
                    statusMessage = "Downloading models first…"
                    obtainEngine().downloadModels(requireWifi)
                    status = ModelStatus.READY
                    statusMessage = "Offline models ready. Translation works without internet."
                }
                obtainEngine().translate(text, dir)
            }.onSuccess { result ->
                output = result
                history.add(0, HistoryItem(dir, text, result))
                while (history.size > 5) history.removeAt(history.lastIndex)
                // Demo done: examples retire after the first success
                // (unless deliberately reopened from the footer).
                if (showExamples && !examplesReopenedManually) {
                    dismissExamples(persist = true)
                }
                // Speak the result when auto-speak is on, and always after
                // voice input so a spoken conversation flows hands-free.
                if (autoSpeak || fromVoice) {
                    speakText(result, dir.targetSpeechTag, isOutput = true)
                }
            }.onFailure { e ->
                status = ModelStatus.ERROR
                statusExpanded = true
                statusMessage =
                    "Translation failed: ${e.message ?: "unknown error"}. " +
                        "If models are not downloaded yet, connect once and tap Download models."
            }
            busy = false
        }
    }

    // Voice input final result -> fill input and auto-translate.
    LaunchedEffect(Unit) {
        val onHeard: (String) -> Unit = { heard ->
            input = heard
            voiceMessage = null
            voiceAction = null
            translate(textOverride = heard, fromVoice = true)
        }
        speechListener.onFinal = onHeard
        mandarinListener.onFinal = onHeard
    }

    fun startListeningNow() {
        speaker.stop()
        speakingOutput = false
        voiceMessage = null
        voiceAction = null
        if (direction == Direction.ZH_TO_EN) {
            // Mandarin: app-owned offline recognizer (Vosk). Audio never
            // leaves the phone; works in airplane mode after the
            // one-time pack download.
            if (!mandarinPackInstalled) {
                packMessage =
                    "Download the Mandarin listening pack below first " +
                        "(${MandarinPack.DISPLAY_SIZE}, one time, Wi-Fi " +
                        "recommended). After that, Mandarin listening " +
                        "works fully offline — no phone language pack needed."
                return
            }
            if (mandarinListener.start()) {
                listeningNote =
                    "Listening offline in Mandarin… speak as long as you " +
                        "need; pause briefly and I keep listening. " +
                        "Tap mic to stop."
            }
            return
        }
        val tag = direction.sourceSpeechTag
        val started = speechListener.start(tag)
        if (started) {
            listeningNote = when (speechListener.mode) {
                SpeechListener.Mode.ON_DEVICE ->
                    "Listening offline in ${direction.sourceLabel}… speak " +
                        "as long as you need; pause briefly and I keep " +
                        "listening. Tap mic to stop."
                else ->
                    "Listening in ${direction.sourceLabel}… speak as long " +
                        "as you need; pause briefly and I keep listening. " +
                        "Tap mic to stop. (This phone's recognizer may " +
                        "use internet or need a language pack.)"
            }
        }
    }

    fun downloadMandarinPack() {
        if (packDownloading) return
        packDownloading = true
        packProgress = 0f
        packMessage = null
        packDownloadJob = scope.launch {
            runCatching {
                MandarinPack.download(context) { fraction ->
                    packProgress = fraction
                }
            }.onSuccess {
                mandarinPackInstalled = true
                packMessage =
                    "Mandarin listening pack installed. Tap the mic in " +
                        "中文 → English and speak — it works offline, " +
                        "even in airplane mode."
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) {
                    packMessage =
                        "Download paused. Tap Download again to resume " +
                            "where it stopped."
                } else {
                    packMessage = e.message
                        ?: "Download failed. Check your connection and try again."
                }
            }
            packDownloading = false
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startListeningNow()
        } else {
            val activity = context as? Activity
            val canAskAgain = activity?.shouldShowRequestPermissionRationale(
                Manifest.permission.RECORD_AUDIO
            ) ?: false
            showVoiceError(
                if (canAskAgain) {
                    "Microphone permission is needed so the app can hear you. " +
                        "Tap the mic again and allow it, or type instead."
                } else {
                    "Microphone permission is off. Turn it on in App settings " +
                        "so the app can hear you, or type instead."
                },
                VoiceAction.OPEN_APP_SETTINGS
            )
        }
    }

    fun onMicTap() {
        if (listening) {
            speechListener.stop()
            mandarinListener.stop()
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startListeningNow()
        } else {
            voiceMessage =
                "Microphone permission lets you speak instead of typing. " +
                    "Mandarin is recognized inside this app; English uses " +
                    "your phone's on-device speech service."
            voiceAction = null
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun runVoiceAction(action: VoiceAction) {
        val intent = when (action) {
            VoiceAction.INSTALL_TTS_VOICE ->
                Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
            VoiceAction.OPEN_TTS_SETTINGS ->
                Intent("com.android.settings.TTS_SETTINGS")
            VoiceAction.OPEN_APP_SETTINGS -> Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            )
            VoiceAction.OPEN_VOICE_SETTINGS ->
                Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
        }
        val opened = runCatching { context.startActivity(intent) }.isSuccess
        if (!opened) {
            val fallback = runCatching {
                context.startActivity(Intent(Settings.ACTION_SETTINGS))
            }.isSuccess
            if (!fallback) {
                voiceMessage =
                    "Could not open settings from here. Open your phone " +
                        "Settings and search for \"text-to-speech\" or \"voice input\"."
                voiceAction = null
            }
        }
    }

    fun swapDirection() {
        speaker.stop()
        speechListener.cancel()
        mandarinListener.cancel()
        speakingOutput = false
        direction = direction.swapped()
        val oldInput = input
        input = output
        output = oldInput
        copied = false
    }

    val showStatusDetails = statusExpanded || status != ModelStatus.READY

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // TingDong header: icon mark + name + tagline, status pill below.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(listOf(HeaderBg, Blue)),
                    RoundedCornerShape(20.dp)
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Icon mark: same geometric mark as the launcher icon —
                // cream disc with three symmetric listening bars,
                // blue sides and an amber center bar.
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .background(Color(0xFFFFF8F0), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .size(width = 5.dp, height = 14.dp)
                                .background(Blue, RoundedCornerShape(50))
                        )
                        Box(
                            Modifier
                                .size(width = 5.dp, height = 24.dp)
                                .background(Amber, RoundedCornerShape(50))
                        )
                        Box(
                            Modifier
                                .size(width = 5.dp, height = 14.dp)
                                .background(Blue, RoundedCornerShape(50))
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "TingDong 聽懂",
                        color = Color.White,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Text(
                        "Understand by listening",
                        color = Color(0xFFDCE8FF),
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .background(PillBg, RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            when (status) {
                                ModelStatus.READY -> "● Offline ready"
                                ModelStatus.DOWNLOADING -> "● Downloading"
                                ModelStatus.ERROR -> "● Needs attention"
                                ModelStatus.UNKNOWN -> "● Checking…"
                                else -> "● Not downloaded"
                            },
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                        if (busy) {
                            Spacer(Modifier.width(6.dp))
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = onAccount,
                    modifier = Modifier.heightIn(min = 36.dp)
                ) {
                    Text(
                        accountLabel,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                TextButton(
                    onClick = { statusExpanded = !statusExpanded },
                    modifier = Modifier.heightIn(min = 36.dp)
                ) {
                    Text(
                        if (showStatusDetails) "Hide models" else "Models",
                        color = Color(0xFFDCE8FF),
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Model details only when needed (not ready) or expanded.
        if (showStatusDetails) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = SoftBlueCard),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Text(statusMessage, fontSize = 13.sp, color = Ink)
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = requireWifi,
                            onCheckedChange = { requireWifi = it }
                        )
                        Text(
                            "  Wi-Fi only",
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { downloadModels() },
                            enabled = !busy
                        ) {
                            Text(
                                if (status == ModelStatus.READY) "Check models"
                                else "Download models",
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }

        // Direction row with swap in the middle.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(WarmCard, RoundedCornerShape(50))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DirectionButton(
                label = "English → 中文",
                selected = direction == Direction.EN_TO_ZH,
                modifier = Modifier.weight(1f)
            ) { if (direction != Direction.EN_TO_ZH) swapDirection() }
            IconButton(
                onClick = { swapDirection() },
                modifier = Modifier
                    .size(44.dp)
                    .background(CardBg, CircleShape)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_swap),
                    contentDescription = "Swap direction",
                    tint = DeepBlue,
                    modifier = Modifier.size(22.dp)
                )
            }
            DirectionButton(
                label = "中文 → English",
                selected = direction == Direction.ZH_TO_EN,
                modifier = Modifier.weight(1f)
            ) { if (direction != Direction.ZH_TO_EN) swapDirection() }
        }

        // Input window.
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = CardBg),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        direction.sourceLabel,
                        fontWeight = FontWeight.Bold,
                        color = DeepBlue,
                        modifier = Modifier.weight(1f)
                    )
                    // Hear: microphone for the source language.
                    val pulse = rememberInfiniteTransition(label = "micPulse")
                    val pulseScale by pulse.animateFloat(
                        initialValue = 1f,
                        targetValue = if (listening) 1.18f else 1f,
                        animationSpec = infiniteRepeatable(
                            tween(550),
                            RepeatMode.Reverse
                        ),
                        label = "micPulseScale"
                    )
                    Box(contentAlignment = Alignment.Center) {
                        if (listening) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .scale(pulseScale)
                                    .background(
                                        ListenRed.copy(alpha = 0.25f),
                                        CircleShape
                                    )
                            )
                        }
                        IconButton(
                            onClick = { onMicTap() },
                            modifier = Modifier
                                .size(48.dp)
                                .background(
                                    if (listening) ListenRed else Blue,
                                    CircleShape
                                )
                        ) {
                        Icon(
                            painter = painterResource(
                                if (listening) R.drawable.ic_stop else R.drawable.ic_mic
                            ),
                            contentDescription = if (listening) {
                                "Stop listening"
                            } else {
                                "Speak in ${direction.sourceLabel}"
                            },
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    // Speak the input text.
                    IconButton(
                        onClick = {
                            speakText(input, direction.sourceSpeechTag, isOutput = false)
                        },
                        enabled = input.isNotBlank()
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_speaker),
                            contentDescription = "Speak input",
                            tint = if (input.isNotBlank()) DeepBlue else Muted,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            speaker.stop()
                            speechListener.cancel()
                            mandarinListener.cancel()
                            speakingOutput = false
                            input = ""
                            output = ""
                            copied = false
                        },
                        enabled = input.isNotBlank() || output.isNotBlank()
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Clear",
                            tint = DeepBlue,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp, max = 110.dp),
                    minLines = 2,
                    placeholder = {
                        Text(
                            if (direction == Direction.EN_TO_ZH) {
                                "Type English, or tap the mic…"
                            } else {
                                "輸入中文，或點麥克風說話…"
                            }
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 19.sp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { translate() })
                )
                if (listening && listeningNote.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ListeningWave(listeningLevel)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${formatElapsed(listeningElapsedSec)} · " +
                                listeningNote,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = ListenRed
                        )
                    }
                }
            }
        }

        // Translate + auto-speak toggle.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { translate() },
                enabled = !busy && input.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Blue),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Text(
                    if (busy) "Working…" else "Translate",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Switch(
                    checked = autoSpeak,
                    onCheckedChange = { value ->
                        autoSpeak = value
                        prefs.edit().putBoolean(PREF_AUTO_SPEAK, value).apply()
                    }
                )
                Text("Auto-speak", fontSize = 11.sp, color = Muted)
            }
        }

        // Output window — immediately below input, no scrolling to see it.
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = SoftBlueCard),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        direction.targetLabel,
                        fontWeight = FontWeight.Bold,
                        color = DeepBlue,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            if (output.isNotBlank()) {
                                clipboard.setText(AnnotatedString(output))
                                copied = true
                            }
                        },
                        enabled = output.isNotBlank()
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_copy),
                            contentDescription = "Copy translation",
                            tint = if (output.isNotBlank()) DeepBlue else Muted,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    if (copied) {
                        Text("Copied ✓", fontSize = 12.sp, color = Muted)
                        Spacer(Modifier.width(6.dp))
                    }
                    // Prominent speak button for the translation.
                    Button(
                        onClick = {
                            if (speakingOutput) {
                                speaker.stop()
                                speakingOutput = false
                            } else {
                                speakText(
                                    output,
                                    direction.targetSpeechTag,
                                    isOutput = true
                                )
                            }
                        },
                        enabled = output.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (speakingOutput) Amber else Blue
                        ),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(
                            painter = painterResource(
                                if (speakingOutput) R.drawable.ic_stop
                                else R.drawable.ic_speaker
                            ),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (speakingOutput) "Stop" else "Speak",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                SelectionContainer {
                    Text(
                        text = output.ifBlank { "Translation will appear here." },
                        fontSize = 24.sp,
                        lineHeight = 31.sp,
                        color = if (output.isBlank()) PlaceholderInk else Ink,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 58.dp, max = 150.dp)
                            .background(CardBg, RoundedCornerShape(14.dp))
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Powered by Google Translate · Voice input always speaks the translation",
                    fontSize = 11.sp,
                    color = Muted
                )
            }
        }

        // Mandarin listening pack (v0.4): shown until installed, while
        // downloading, or when there is a pack message to report.
        if (!mandarinPackInstalled || packDownloading || packMessage != null) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = SoftBlueCard),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        if (mandarinPackInstalled) {
                            "Mandarin listening: offline pack installed ✓"
                        } else {
                            "Mandarin listening pack"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = DeepBlue
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        packMessage ?: (
                            "Your phone has no Mandarin offline speech pack, " +
                                "so the app brings its own. Download once " +
                                "(${MandarinPack.DISPLAY_SIZE}, Wi-Fi " +
                                "recommended), then Mandarin listening works " +
                                "fully offline in airplane mode. Audio never " +
                                "leaves this phone."
                            ),
                        fontSize = 13.sp,
                        color = Ink
                    )
                    if (packDownloading) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { packProgress },
                            modifier = Modifier.fillMaxWidth(),
                            color = Blue
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Downloading… ${(packProgress * 100).toInt()}%",
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { packDownloadJob?.cancel() }) {
                                Text("Pause", fontSize = 13.sp)
                            }
                        }
                    } else if (!mandarinPackInstalled) {
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = { downloadMandarinPack() },
                            colors = ButtonDefaults.buttonColors(containerColor = Blue),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(46.dp)
                        ) {
                            Text(
                                "Download Mandarin listening pack (${MandarinPack.DISPLAY_SIZE})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    } else {
                        Row {
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { packMessage = null }) {
                                Text("OK", fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }

        // Voice status / fix-it message.
        if (voiceMessage != null) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = WarmCard),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        voiceMessage ?: "",
                        fontSize = 13.sp,
                        color = Ink,
                        modifier = Modifier.weight(1f)
                    )
                    val action = voiceAction
                    if (action != null) {
                        TextButton(onClick = { runVoiceAction(action) }) {
                            Text(action.label, fontSize = 13.sp)
                        }
                    }
                    IconButton(
                        onClick = {
                            voiceMessage = null
                            voiceAction = null
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Dismiss",
                            tint = DeepBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Below the fold: temporary examples demo, recent, footer.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showExamples) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = WarmCard),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Try an example (demo)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = Ink,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { dismissExamples(persist = true) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription = "Hide examples",
                                    tint = DeepBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val examples = if (direction == Direction.EN_TO_ZH) {
                                listOf(
                                    "Where is the nearest MRT station?",
                                    "I would like a beef noodle soup, not spicy, please.",
                                    "How much is this? Can I pay by card?",
                                    "Sorry, I don't understand. Please speak slowly.",
                                    "No sugar and less ice, thank you."
                                )
                            } else {
                                listOf(
                                    "請問捷運站在哪裡？",
                                    "我要一碗牛肉麵，不要辣，謝謝。",
                                    "這個多少錢？可以刷卡嗎？",
                                    "不好意思，我聽不懂，請說慢一點。",
                                    "無糖，少冰，謝謝。"
                                )
                            }
                            examples.forEach { example ->
                                AssistChip(
                                    onClick = {
                                        input = example
                                        translate(textOverride = example)
                                    },
                                    label = { Text(example, fontSize = 13.sp) }
                                )
                            }
                        }
                    }
                }
            }

            if (history.isNotEmpty()) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = WarmCard),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Recent (this session only)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { history.clear() }) {
                                Text("Clear", fontSize = 13.sp)
                            }
                        }
                        history.forEach { item ->
                            TextButton(onClick = {
                                direction = item.direction
                                input = item.input
                                output = item.output
                                copied = false
                            }) {
                                Text(
                                    "${item.input}  →  ${item.output}",
                                    fontSize = 13.sp,
                                    color = Ink,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!showExamples) {
                    TextButton(onClick = {
                        showExamples = true
                        examplesReopenedManually = true
                    }) {
                        Text("Examples", fontSize = 12.sp)
                    }
                }
                Text(
                    "Private by design: translation and Mandarin listening " +
                        "stay on this phone; English listening uses your " +
                        "phone's on-device speech service.",
                    fontSize = 11.sp,
                    color = Muted,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun DirectionButton(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    if (selected) {
        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(containerColor = Blue),
            shape = RoundedCornerShape(50),
            modifier = modifier.height(44.dp)
        ) {
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            shape = RoundedCornerShape(50),
            modifier = modifier.height(44.dp)
        ) {
            Text(label, fontSize = 14.sp, color = DeepBlue, maxLines = 1)
        }
    }
}

/**
 * Sound-wave bars shown while the mic is listening. Bar height
 * follows the live mic [level] (0f..1f, v0.7.3) on top of a gentle
 * idle animation, so the speaker can see TingDong still hears them
 * through pauses.
 */
@Composable
private fun ListeningWave(level: Float = 0f) {
    val transition = rememberInfiniteTransition(label = "wave")
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(0, 120, 240, 120, 0).forEachIndexed { index, delayMs ->
            val idle by transition.animateFloat(
                initialValue = 6f,
                targetValue = 12f,
                animationSpec = infiniteRepeatable(
                    tween(420, delayMillis = delayMs),
                    RepeatMode.Reverse
                ),
                label = "waveBar"
            )
            // Center bars react most to the live level.
            val weight = when (index) {
                2 -> 1f
                1, 3 -> 0.75f
                else -> 0.5f
            }
            val h = idle + level.coerceIn(0f, 1f) * 16f * weight
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(h.dp)
                    .background(ListenRed, RoundedCornerShape(50))
            )
        }
    }
}
