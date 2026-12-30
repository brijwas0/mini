package com.garood.mini

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import java.util.Locale
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

class WakeService : Service(), RecognitionListener {
    companion object {
        var instance: WakeService? = null
        var appVisible = false
        private val LISTENING = Color.rgb(18, 170, 252)  // blue
        private val THINKING = Color.rgb(230, 115, 0)    // orange
        private val SPEAKING = Color.rgb(46, 125, 50)    // green
    }

    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var speech: SpeechService? = null
    private var alive = true
    private var busy = false
    private var thinking = false
    private var listener: SpeechRecognizer? = null
    private var panel: TextView? = null
    private val handler = Handler(Looper.getMainLooper())
    private val done = Runnable { finishCommand() }
    private lateinit var tts: TextToSpeech
    private val assistant by lazy { Assistant(this, ::say) { show(it, THINKING); thinking = true; startWakeMic() } }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        tts = TextToSpeech(this) {
            if (it != TextToSpeech.SUCCESS) return@TextToSpeech
            tts.language = Locale("en", "IN")
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { handler.post(done) }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) { handler.post(done) }
            })
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("wake", "Hey Mini", NotificationManager.IMPORTANCE_LOW))
        val note = Notification.Builder(this, "wake")
            .setContentTitle("Mini is listening")
            .setContentText("Say \"Hey Mini\"")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .build()
        if (Build.VERSION.SDK_INT >= 30)
            startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(1, note)

        StorageService.unpack(this, "model-en", "model",
            { m: Model -> if (alive) { model = m; resume() } else m.close() },
            { _ -> stopSelf() })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_NOT_STICKY

    fun resume() {
        if (!appVisible && !busy) startWakeMic()
    }

    private fun startWakeMic() {
        val m = model ?: return
        if (speech != null) return
        try {
            val r = Recognizer(m, 16000f, "[\"hey mini\", \"[unk]\"]")
            recognizer = r
            speech = SpeechService(r, 16000f).also { it.startListening(this) }
        } catch (e: Exception) { pause() }
    }

    fun pause() {
        speech?.stop()
        speech?.shutdown()
        speech = null
        recognizer?.close()
        recognizer = null
    }

    override fun onResult(hypothesis: String?) {
        if (hypothesis?.contains("hey mini") != true || appVisible) return
        if (busy && !thinking) return
        startCommand()
    }

    // Also used to interrupt: drops whatever Mini was doing and listens again
    private fun startCommand() {
        pause()
        assistant.cancel()
        thinking = false
        tts.stop()
        listener?.destroy()
        listener = null
        handler.removeCallbacksAndMessages(null)
        busy = true
        show("Mini is listening...", LISTENING)
        handler.postDelayed(done, 100000)
        handler.postDelayed({ listenForCommand() }, 300)
    }

    private fun listenForCommand() {
        if (!alive || !busy) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return say("Speech recognition is not available")
        val r = SpeechRecognizer.createSpeechRecognizer(this)
        listener = r
        r.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (text == null) say("Sorry, I didn't catch that")
                else { show(text, THINKING); assistant.handle(text.lowercase(Locale.ROOT)) }
            }
            override fun onError(error: Int) { say("Sorry, I didn't catch that") }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, !assistant.isOnline()))
    }

    private fun show(message: String, color: Int) {
        if (!alive || !busy) return
        val view = panel ?: TextView(this).apply {
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(48, 48, 48, 48)
            val p = WindowManager.LayoutParams(-1, -2,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
            p.gravity = Gravity.BOTTOM
            getSystemService(WindowManager::class.java).addView(this, p)
            panel = this
            setOnClickListener { startCommand() }
            alpha = 0f
            post {
                translationY = height.toFloat()
                alpha = 1f
                animate().translationY(0f).setDuration(280)
                    .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
            }
        }
        view.text = message
        view.background = android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            val r = 28 * resources.displayMetrics.density
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }
    }

    private fun say(message: String) {
        if (!busy) return
        thinking = false
        pause()
        show(message, SPEAKING)
        applyVoice(this, tts)
        tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "mini")
    }

    private fun clearCommand() {
        busy = false
        thinking = false
        assistant.cancel()
        pause()
        handler.removeCallbacksAndMessages(null)
        listener?.destroy()
        listener = null
        panel?.let { old ->
            old.setOnClickListener(null)
            old.animate().translationY(old.height.toFloat()).setDuration(220)
                .withEndAction { getSystemService(WindowManager::class.java).removeView(old) }.start()
        }
        panel = null
    }

    private fun finishCommand() {
        clearCommand()
        if (alive) resume()
    }

    override fun onPartialResult(hypothesis: String?) {}
    override fun onFinalResult(hypothesis: String?) {}
    override fun onError(exception: Exception?) { pause() }
    override fun onTimeout() {}

    override fun onDestroy() {
        alive = false
        clearCommand()
        pause()
        tts.shutdown()
        model?.close()
        instance = null
        super.onDestroy()
    }
}
