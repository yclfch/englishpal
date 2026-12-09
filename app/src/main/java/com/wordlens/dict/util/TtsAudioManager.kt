package com.wordlens.dict.util

import android.content.Context
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import java.io.File
import java.util.Locale

/**
 * Handles English TTS pronunciation and MDD embedded audio playback.
 */
class TtsAudioManager(private val context: Context) {

    private var tts: TextToSpeech? = null
    private var isReady = false
    private var mediaPlayer: MediaPlayer? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val res = tts?.setLanguage(Locale.US)
                isReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
            }
        }
    }

    fun speakWord(word: String, ukAccent: Boolean = false) {
        val clean = word.trim()
        if (clean.isEmpty() || !isReady) return
        tts?.language = if (ukAccent) Locale.UK else Locale.US
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "word_${System.currentTimeMillis()}")
    }

    fun playBytes(audioBytes: ByteArray, extensionHint: String = "mp3", fallbackWord: String? = null) {
        if (audioBytes.isEmpty()) {
            if (!fallbackWord.isNullOrBlank()) speakWord(fallbackWord)
            return
        }
        runCatching {
            mediaPlayer?.release()
            val tempFile = File.createTempFile("mdd_audio_", ".$extensionHint", context.cacheDir)
            tempFile.writeBytes(audioBytes)
            mediaPlayer = MediaPlayer().apply {
                setDataSource(tempFile.absolutePath)
                setOnCompletionListener {
                    it.release()
                    tempFile.delete()
                }
                setOnErrorListener { mp, _, _ ->
                    mp.release()
                    tempFile.delete()
                    if (!fallbackWord.isNullOrBlank()) speakWord(fallbackWord)
                    true
                }
                prepare()
                start()
            }
        }.onFailure {
            if (!fallbackWord.isNullOrBlank()) speakWord(fallbackWord)
        }
    }

    fun release() {
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        runCatching { tts?.stop(); tts?.shutdown() }
        tts = null
    }
}
