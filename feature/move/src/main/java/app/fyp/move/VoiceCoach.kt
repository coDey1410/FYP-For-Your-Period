// Copyright (c) 2026 coDey1410. All rights reserved. Proprietary: see LICENSE. No copying, reuse or publication.
package app.fyp.move

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import app.fyp.core.data.Settings
import java.util.Locale

/** Words for each moment. Null means a tap is enough. */
internal fun words(cue: Cue, routine: Routine): String? = when (cue) {
    is Cue.Next -> routine.steps[cue.index].let { (if (cue.index == 0) "Get ready. " else "Rest. Next, ") + "${it.name}. ${it.exercise.setup}" }
    is Cue.Begin -> routine.steps[cue.index].let { "${it.name}. ${it.breath}." }
    Cue.Half -> "Halfway."
    is Cue.Count -> null
    Cue.Finished -> "All done. Take a moment before you get up."
}
internal fun words(cue: Cue, routine: Routine, index: Int): String? =
    if (cue == Cue.Half && routine.steps[index].exercise.swapSides) "Halfway. Change sides." else words(cue, routine)

/** The phone's own offline speech engine, gently paced, lowering any music while it talks. */
class VoiceCoach(private val app: Context) : Coach {
    private val audio = app.getSystemService(AudioManager::class.java)
    private val sound = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(sound).build()
    private var tts: TextToSpeech? = null
    private var ready = false
    private var waiting: String? = null
    private var index = 0

    @Synchronized override fun cue(cue: Cue, routine: Routine, settings: Settings) {
        when (cue) { is Cue.Next -> index = cue.index; is Cue.Begin -> index = cue.index; else -> {} }
        if (settings.haptics) tap(cue)
        if (settings.voiceCues) words(cue, routine, index)?.let(::say)
    }

    private fun say(text: String) {
        val engine = tts ?: TextToSpeech(app) { status -> onReady(status) }.also { tts = it }
        if (!ready) { waiting = text; return }
        audio.requestAudioFocus(focus)
        if (engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "cue") != TextToSpeech.SUCCESS) audio.abandonAudioFocusRequest(focus)
    }

    @Synchronized private fun onReady(status: Int) {
        val engine = tts ?: return
        if (status != TextToSpeech.SUCCESS) return
        // The words are English, so an English voice reads them whatever the phone's language.
        if (engine.setLanguage(Locale.getDefault().takeIf { it.language == "en" } ?: Locale.US) < TextToSpeech.LANG_AVAILABLE) return
        engine.setAudioAttributes(sound); engine.setSpeechRate(.92f)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { audio.abandonAudioFocusRequest(focus) }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { audio.abandonAudioFocusRequest(focus) }
        })
        ready = true
        waiting?.let { waiting = null; say(it) }
    }

    @Synchronized override fun hush() { waiting = null; tts?.stop(); audio.abandonAudioFocusRequest(focus) }
    @Synchronized override fun release() { hush(); tts?.shutdown(); tts = null; ready = false }

    private fun tap(cue: Cue) {
        val vibrator = if (Build.VERSION.SDK_INT >= 31) app.getSystemService(VibratorManager::class.java)?.defaultVibrator
            else @Suppress("DEPRECATION") app.getSystemService(Vibrator::class.java)
        if (vibrator?.hasVibrator() != true) return
        val effect = when (cue) {
            is Cue.Count -> VibrationEffect.createOneShot(18, 70)
            Cue.Half -> VibrationEffect.createWaveform(longArrayOf(0, 40, 120, 40), intArrayOf(0, 90, 0, 90), -1)
            else -> VibrationEffect.createOneShot(70, 120)
        }
        runCatching { vibrator.vibrate(effect) }
    }
}
