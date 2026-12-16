package com.dokaai.camera.ai

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

class VoiceCoach(context: Context) : TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = TextToSpeech(context.applicationContext, this)
    private var ready = false
    private var lastSpoken = ""
    private var lastSpokenTime = 0L

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res1 = tts?.setLanguage(Locale.SIMPLIFIED_CHINESE)
            if (res1 == TextToSpeech.LANG_MISSING_DATA || res1 == TextToSpeech.LANG_NOT_SUPPORTED) {
                val res2 = tts?.setLanguage(Locale.CHINESE)
                if (res2 == TextToSpeech.LANG_MISSING_DATA || res2 == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setLanguage(Locale.getDefault())
                }
            }
            tts?.setSpeechRate(1.12f)
            ready = true
        }
    }

    fun speak(text: String, force: Boolean = false) {
        if (!ready || text.isBlank()) return
        val now = System.currentTimeMillis()
        if (!force && text == lastSpoken && now - lastSpokenTime < 5500L) return
        if (!force && now - lastSpokenTime < 2200L) return
        lastSpoken = text
        lastSpokenTime = now
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "doka_tip_$now")
    }

    fun stop() {
        tts?.stop()
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ready = false
    }
}
