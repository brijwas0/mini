package com.garood.mini

import android.Manifest
import android.app.Activity
import android.app.SearchManager
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.widget.Button
import android.provider.Settings
import android.widget.EditText
import android.text.InputType
import org.json.JSONObject
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var tts: TextToSpeech
    private lateinit var output: TextView
    private var recognizing = false
    private val assistant by lazy { Assistant(this, ::say) { output.text = it } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        output = TextView(this).apply { textSize = 20f; gravity = Gravity.CENTER; text = "Hi, I'm Mini" }
        val mic = Button(this).apply { text = "Tap to speak"; setOnClickListener { listen() } }
        val prefs = getSharedPreferences("mini", MODE_PRIVATE)
        val keyBox = EditText(this).apply {
            hint = "Paste Gemini API key"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val save = Button(this).apply {
            text = "Save key"
            setOnClickListener {
                val key = keyBox.text.toString().trim()
                if (key.isNotEmpty()) {
                    prefs.edit().putString("key", key).apply()
                    keyBox.text.clear()
                    say("Key saved")
                }
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            addView(output)
            addView(mic)
            addView(Button(context).apply { text = "Turn on Hey Mini"; setOnClickListener { startWake() } })
            addView(Button(context).apply {
                text = "Turn off Hey Mini"
                setOnClickListener { stopService(Intent(context, WakeService::class.java)); say("Hey Mini is off") }
            })
            addView(keyBox)
            addView(save)
        })
        tts = TextToSpeech(this) {
            if (it == TextToSpeech.SUCCESS) {
                tts.language = Locale("en", "IN")
            }
        }
        requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE,
            Manifest.permission.RECORD_AUDIO, "android.permission.POST_NOTIFICATIONS"), 1)
    }

    override fun onStart() {
        super.onStart()
        WakeService.appVisible = true
        WakeService.instance?.pause()
    }

    override fun onStop() {
        super.onStop()
        WakeService.appVisible = false
        if (!recognizing) WakeService.instance?.resume()
    }

    private fun startWake() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            return say("Please allow the microphone permission")
        if (!Settings.canDrawOverlays(this)) {
            say("Allow display over other apps for Mini, then tap again")
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        startForegroundService(Intent(this, WakeService::class.java))
        say("Hey Mini is on. Press the home button and say Hey Mini")
    }

    private fun listen() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, !assistant.isOnline())
        try { recognizing = true; startActivityForResult(i, 2) }
        catch (e: Exception) { recognizing = false; say("Speech recognition is not available on this phone") }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 2) return
        recognizing = false
        if (resultCode != RESULT_OK) return
        val text = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return
        assistant.handle(text.lowercase(Locale.ROOT))
    }

    private fun say(message: String) {
        output.text = message
        tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "mini")
    }

    override fun onDestroy() {
        tts.shutdown()
        super.onDestroy()
    }
}
