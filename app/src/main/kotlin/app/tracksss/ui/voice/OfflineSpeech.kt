package app.tracksss.ui.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

internal enum class SpeechIssue { UNAVAILABLE, LANGUAGE, NO_SPEECH, PERMISSION, BUSY }

internal data class Heard(val words: String = "", val error: SpeechIssue? = null)

private fun request(language: String, hints: List<String> = emptyList()) =
    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        if (Build.VERSION.SDK_INT >= 33 && hints.isNotEmpty()) {
            putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(hints))
        }
    }

@RequiresApi(33)
private suspend fun installedEnglish(context: Context, recognizer: SpeechRecognizer, preferred: String): String? =
    suspendCancellableCoroutine { continuation ->
        recognizer.checkRecognitionSupport(
            request(preferred),
            context.mainExecutor,
            object : RecognitionSupportCallback {
                override fun onSupportResult(recognitionSupport: RecognitionSupport) {
                    val installed = recognitionSupport.installedOnDeviceLanguages.map { it.replace('_', '-') }
                    val best = listOf(preferred, "en-IN", "en-US", "en-GB", "en").firstOrNull { code ->
                        installed.any { it.equals(code, true) }
                    } ?: installed.firstOrNull { it.startsWith("en-", true) }
                    if (continuation.isActive) continuation.resume(best)
                }

                override fun onError(error: Int) {
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        )
    }

/** One foreground utterance. Never use the default recognizer, even if the offline model is missing. */
internal suspend fun hear(
    context: Context,
    hints: List<String>,
    onReady: () -> Unit,
    partial: (String) -> Unit
): Heard {
    if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
        return Heard(error = SpeechIssue.UNAVAILABLE)
    }
    try {
        val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        try {
            val preferred = Locale.getDefault().takeIf { it.language == "en" }?.toLanguageTag() ?: "en-IN"
            val installed = if (Build.VERSION.SDK_INT >= 33) {
                withTimeoutOrNull(1800) { installedEnglish(context, recognizer, preferred) }
            } else {
                null
            }
            return withTimeoutOrNull(18000) {
                listen(recognizer, installed ?: preferred, hints, onReady, partial)
            } ?: Heard(error = SpeechIssue.NO_SPEECH)
        } finally {
            recognizer.cancel()
            recognizer.destroy()
        }
    } catch (_: SecurityException) {
        return Heard(error = SpeechIssue.PERMISSION)
    } catch (_: UnsupportedOperationException) {
        return Heard(error = SpeechIssue.UNAVAILABLE)
    }
}

private suspend fun listen(
    recognizer: SpeechRecognizer,
    language: String,
    hints: List<String>,
    onReady: () -> Unit,
    partial: (String) -> Unit
): Heard = suspendCancellableCoroutine { continuation ->
    fun finish(result: Heard) {
        if (continuation.isActive) continuation.resume(result)
    }
    recognizer.setRecognitionListener(object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            if (continuation.isActive) onReady()
        }

        override fun onResults(results: Bundle?) {
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            finish(if (text.isNullOrBlank()) Heard(error = SpeechIssue.NO_SPEECH) else Heard(text))
        }

        override fun onError(error: Int) {
            val issue = when (error) {
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> SpeechIssue.LANGUAGE

                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechIssue.PERMISSION

                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_AUDIO -> SpeechIssue.BUSY

                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SpeechIssue.NO_SPEECH

                else -> SpeechIssue.UNAVAILABLE
            }
            finish(Heard(error = issue))
        }

        override fun onBeginningOfSpeech() = Unit
        override fun onEndOfSpeech() = Unit
        override fun onPartialResults(partialResults: Bundle?) {
            val words = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (continuation.isActive && !words.isNullOrBlank()) partial(words)
        }
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    })
    recognizer.startListening(request(language, hints))
}
