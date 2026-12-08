package com.discipline.assistant.voice

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import com.discipline.assistant.BuildConfig
import com.discipline.assistant.DisciplineApp
import com.discipline.assistant.MainActivity
import com.discipline.assistant.R
import com.discipline.assistant.ai.AssistantBrain
import com.discipline.assistant.data.Perms
import com.discipline.assistant.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ai.picovoice.porcupine.Porcupine
import ai.picovoice.porcupine.PorcupineManager

/**
 * Foreground microphone service.
 *
 * Idle: only the on-device Porcupine wake word ("Jarvis") hears audio; nothing is transcribed or sent anywhere.
 * After the wake word: Android SpeechRecognizer (prefers offline) captures ONE command, the transcript is
 * sent to Claude together with context, the reply is spoken, and we go back to wake-word mode.
 */
class ListeningService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var brain: AssistantBrain
    private var porcupine: PorcupineManager? = null
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        brain = AssistantBrain(this)
        tts = TextToSpeech(this) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onError(id: String?) { main.post { resumeWake() } }
                override fun onDone(id: String?) { main.post { resumeWake() } }
            })
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Prefs.get(this).alwaysListening = false
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Perms.mic(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIF_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        Prefs.get(this).alwaysListening = true

        if (intent?.action == ACTION_LISTEN_NOW) startCommand() else resumeWake()
        return START_STICKY
    }

    // ---- wake word -------------------------------------------------------------------------

    private fun resumeWake() {
        stopRecognizer()
        AssistantState.level.value = 0f
        if (porcupine == null) {
            if (BuildConfig.PICOVOICE_KEY.isBlank()) {
                // No wake-word key: stay idle; the dashboard wave can still be tapped to talk.
                AssistantState.phase.value = Phase.IDLE
                return
            }
            try {
                porcupine = PorcupineManager.Builder()
                    .setAccessKey(BuildConfig.PICOVOICE_KEY)
                    .setKeyword(Porcupine.BuiltInKeyword.JARVIS)
                    .setSensitivity(0.6f)
                    .build(applicationContext) { main.post { onWake() } }
            } catch (e: Exception) {
                AssistantState.reply.value = "Wake word failed to start: ${e.message}"
                AssistantState.phase.value = Phase.IDLE
                return
            }
        }
        try { porcupine?.start() } catch (_: Exception) {}
        AssistantState.phase.value = Phase.WAKE
    }

    private fun onWake() {
        if (AssistantState.phase.value != Phase.WAKE) return
        startCommand()
    }

    // ---- one spoken command ------------------------------------------------------------------

    private fun startCommand() {
        // Porcupine and SpeechRecognizer cannot share the microphone.
        try { porcupine?.stop() } catch (_: Exception) {}
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            AssistantState.reply.value = "Speech recognition is not available on this device."
            resumeWake()
            return
        }
        AssistantState.transcript.value = ""
        AssistantState.phase.value = Phase.LISTENING

        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(t: Int, p: Bundle?) {}
                override fun onRmsChanged(rms: Float) {
                    AssistantState.level.value = ((rms + 2f) / 12f).coerceIn(0f, 1f)
                }
                override fun onPartialResults(b: Bundle?) {
                    b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        ?.let { AssistantState.transcript.value = it }
                }
                override fun onResults(b: Bundle?) {
                    val text = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (text.isNullOrBlank()) resumeWake() else handle(text)
                }
                override fun onError(error: Int) {
                    // Timeouts / no-match are normal when the wake word was a false trigger.
                    resumeWake()
                }
            })
            startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            )
        }
    }

    private fun handle(text: String) {
        stopRecognizer()
        AssistantState.transcript.value = text
        AssistantState.phase.value = Phase.THINKING
        scope.launch {
            val reply = try {
                withContext(Dispatchers.IO) { brain.respond(text) }
            } catch (e: Exception) {
                "Sorry, I couldn't reach Claude. ${e.message?.take(80).orEmpty()}"
            }
            AssistantState.reply.value = reply
            speak(reply)
        }
    }

    private fun speak(text: String) {
        if (!ttsReady) { resumeWake(); return }
        AssistantState.phase.value = Phase.SPEAKING
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "reply")
    }

    private fun stopRecognizer() {
        recognizer?.let { try { it.cancel(); it.destroy() } catch (_: Exception) {} }
        recognizer = null
    }

    // ---- lifecycle ----------------------------------------------------------------------------

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, ListeningService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, DisciplineApp.CH_LISTENING)
            .setSmallIcon(R.drawable.ic_wave)
            .setContentTitle("Listening for \"Jarvis\"")
            .setContentText("Wake word runs on-device. Tap Stop to turn the microphone off.")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        try { porcupine?.stop(); porcupine?.delete() } catch (_: Exception) {}
        porcupine = null
        stopRecognizer()
        tts?.shutdown()
        scope.cancel()
        AssistantState.phase.value = Phase.IDLE
        AssistantState.level.value = 0f
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.discipline.assistant.STOP"
        const val ACTION_LISTEN_NOW = "com.discipline.assistant.LISTEN_NOW"
        private const val NOTIF_ID = 42

        fun start(ctx: Context, listenNow: Boolean = false) {
            val i = Intent(ctx, ListeningService::class.java)
            if (listenNow) i.action = ACTION_LISTEN_NOW
            ContextCompat.startForegroundService(ctx, i)
        }

        fun stop(ctx: Context) {
            Prefs.get(ctx).alwaysListening = false
            ctx.stopService(Intent(ctx, ListeningService::class.java))
        }
    }
}
