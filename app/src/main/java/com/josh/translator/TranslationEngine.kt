package com.josh.translator

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout

enum class Direction(val label: String, val sourceLabel: String, val targetLabel: String) {
    EN_TO_ZH("English → Mandarin", "English", "Mandarin (Traditional)"),
    ZH_TO_EN("Mandarin → English", "Mandarin", "English");

    fun swapped(): Direction = if (this == EN_TO_ZH) ZH_TO_EN else EN_TO_ZH

    /** BCP-47 tag for speech recognition / TTS of the source language. */
    val sourceSpeechTag: String
        get() = if (this == EN_TO_ZH) "en-US" else "zh-TW"

    /** BCP-47 tag for speech recognition / TTS of the target language. */
    val targetSpeechTag: String
        get() = if (this == EN_TO_ZH) "zh-TW" else "en-US"
}

enum class ModelStatus {
    UNKNOWN, NOT_DOWNLOADED, DOWNLOADING, READY, ERROR
}

/**
 * Engine interface so a future Bergamot/open engine can sit behind the same
 * UI. This prototype ships one implementation: ML Kit on-device translation.
 *
 * No account, no cloud fallback, no analytics, and user text is never logged
 * or stored by this app.
 */
interface TranslationEngine {
    suspend fun checkModelsDownloaded(): Boolean
    suspend fun downloadModels(requireWifi: Boolean)
    suspend fun translate(text: String, direction: Direction): String
    fun close()
}

class MlKitTranslationEngine(
    private val scriptConverter: ScriptConverter = IcuWithBundledFallbackConverter()
) : TranslationEngine {

    // Lazy on purpose: constructing this engine must never touch ML Kit,
    // so the UI can always open even if ML Kit / Play services is broken
    // on the device. getClient() runs on first actual use, inside the
    // caller's runCatching, and failures surface as status messages.
    @Volatile private var closed = false

    private val enToZhDelegate = lazy {
        Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.CHINESE)
                .build()
        )
    }

    private val zhToEnDelegate = lazy {
        Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.CHINESE)
                .setTargetLanguage(TranslateLanguage.ENGLISH)
                .build()
        )
    }

    private val enToZh: Translator get() = enToZhDelegate.value
    private val zhToEn: Translator get() = zhToEnDelegate.value

    override suspend fun checkModelsDownloaded(): Boolean {
        val models = RemoteModelManager.getInstance()
            .getDownloadedModels(TranslateRemoteModel::class.java)
            .awaitTask(30_000)
        val languages = models.map { it.language }.toSet()
        return TranslateLanguage.ENGLISH in languages &&
            TranslateLanguage.CHINESE in languages
    }

    override suspend fun downloadModels(requireWifi: Boolean) {
        val conditions = DownloadConditions.Builder()
            .apply { if (requireWifi) requireWifi() }
            .build()
        // ML Kit downloads the per-language models (~30 MB each). After this
        // completes, translation runs fully on-device, including in
        // airplane mode.
        enToZh.downloadModelIfNeeded(conditions).awaitTask(600_000)
        zhToEn.downloadModelIfNeeded(conditions).awaitTask(600_000)
    }

    override suspend fun translate(text: String, direction: Direction): String {
        val trimmed = text.trim()
        require(trimmed.isNotEmpty()) { "Nothing to translate" }
        check(!closed) { "Translation engine was closed; reopen the app." }
        return when (direction) {
            Direction.EN_TO_ZH -> {
                val raw = enToZh.translate(trimmed).awaitTask(60_000)
                // ML Kit only offers generic "zh"; convert to Traditional
                // characters for readability in Taiwan.
                scriptConverter.toTraditional(raw)
            }
            Direction.ZH_TO_EN -> zhToEn.translate(trimmed).awaitTask(60_000)
        }
    }

    override fun close() {
        closed = true
        // Only close translators that were actually created;
        // touching the lazy delegates here would create ML Kit
        // clients just to close them.
        if (enToZhDelegate.isInitialized()) {
            runCatching { enToZhDelegate.value.close() }
        }
        if (zhToEnDelegate.isInitialized()) {
            runCatching { zhToEnDelegate.value.close() }
        }
    }
}

private suspend fun <T> com.google.android.gms.tasks.Task<T>.awaitTask(
    timeoutMs: Long
): T = withTimeout(timeoutMs) {
    suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { result ->
            if (continuation.isActive) continuation.resume(result)
        }
        addOnFailureListener { exception ->
            if (continuation.isActive) continuation.resumeWithException(exception)
        }
        addOnCanceledListener {
            if (continuation.isActive) {
                continuation.resumeWithException(
                    IllegalStateException("Operation was cancelled")
                )
            }
        }
    }
}
