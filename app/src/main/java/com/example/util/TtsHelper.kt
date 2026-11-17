package com.example.util

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.ui.theme.ThemeState
import java.util.Locale

object TtsHelper {
    private const val TAG = "TtsHelper"
    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private var pendingText: String? = null
    private var pendingRate: Float = 1.0f

    var isSpeaking by mutableStateOf(false)
        private set

    fun init(context: Context, onReady: (() -> Unit)? = null) {
        try {
            if (tts == null) {
                tts = TextToSpeech(context.applicationContext) { status ->
                    try {
                        if (status == TextToSpeech.SUCCESS) {
                            val result = tts?.setLanguage(Locale.FRENCH)
                            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                                Log.w(TAG, "Langue française TTS non supportée ou manquante, essai avec la langue par défaut.")
                                tts?.setLanguage(Locale.getDefault())
                            }
                            isInitialized = true
                            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                                override fun onStart(utteranceId: String?) {
                                    isSpeaking = true
                                }
                                override fun onDone(utteranceId: String?) {
                                    isSpeaking = false
                                }
                                override fun onError(utteranceId: String?) {
                                    isSpeaking = false
                                }
                            })
                            pendingText?.let { queued ->
                                val queuedRate = pendingRate
                                pendingText = null
                                speak(queued, rate = queuedRate)
                            }
                            onReady?.invoke()
                        } else {
                            Log.e(TAG, "Initialisation TTS échouée avec le code $status")
                            isSpeaking = false
                        }
                    } catch (e: Throwable) {
                        Log.w(TAG, "Erreur callback TTS : ${e.message}")
                        isSpeaking = false
                    }
                }
            } else if (isInitialized) {
                onReady?.invoke()
            }
        } catch (e: Throwable) {
            Log.w(TAG, "Initialisation TextToSpeech non supportée sur cet appareil : ${e.message}")
            isSpeaking = false
        }
    }

    fun speak(text: String, rate: Float = ThemeState.ttsSpeed, context: Context? = null) {
        if (text.isBlank()) return
        if (tts == null || !isInitialized) {
            if (context != null) {
                pendingText = text
                pendingRate = rate
                init(context)
            } else {
                Log.w(TAG, "TTS pas encore initialisé, appel ignoré.")
                isSpeaking = false
            }
            return
        }
        try {
            tts?.setSpeechRate(rate.coerceIn(0.5f, 2.0f))
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "Bibliobf_TTS_${System.currentTimeMillis()}")
            isSpeaking = true
        } catch (e: Exception) {
            Log.e(TAG, "Erreur lecture vocale : ${e.message}")
            isSpeaking = false
        }
    }

    fun stop() {
        try {
            pendingText = null
            tts?.stop()
            isSpeaking = false
        } catch (e: Exception) {
            Log.e(TAG, "Erreur arrêt TTS : ${e.message}")
        }
    }

    fun shutdown() {
        try {
            pendingText = null
            tts?.stop()
            tts?.shutdown()
            tts = null
            isInitialized = false
            isSpeaking = false
        } catch (e: Exception) {
            Log.e(TAG, "Erreur shutdown TTS : ${e.message}")
        }
    }
}
