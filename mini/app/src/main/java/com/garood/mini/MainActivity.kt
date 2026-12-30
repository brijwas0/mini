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
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.Switch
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
        buildScreen()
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

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }

    private fun label(value: String, size: Float, color: Int = Color.WHITE) = TextView(this).apply {
        text = value; textSize = size; setTextColor(color); gravity = Gravity.CENTER
    }

    private fun LinearLayout.place(view: View, top: Int, w: Int = -1, h: Int = -2) =
        addView(view, LinearLayout.LayoutParams(w, h).apply { topMargin = dp(top) })

    private fun buildScreen() {
        val night = Color.parseColor("#1E1B3A")
        val card = Color.parseColor("#2C2854")
        val soft = Color.parseColor("#B9B4E0")
        window.statusBarColor = night
        window.navigationBarColor = night

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(32), dp(24), dp(24))
        }
        page.place(ImageView(this).apply { setImageResource(R.mipmap.ic_launcher) }, 0, dp(96), dp(96))
        output = label("Hi, I'm Mini. What can I do?", 24f)
        page.place(output, 20)

        val talk = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_btn_speak_now)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(30), dp(30), dp(30), dp(30))
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#B794F6"), Color.parseColor("#7FB8F5"))).apply {
                shape = GradientDrawable.OVAL
            }
            contentDescription = "Tap to speak"
            setOnClickListener { listen() }
        }
        page.place(talk, 32, dp(128), dp(128))
        page.place(label("Tap to speak", 14f, soft), 8)

        for ((index, example) in listOf("What's the time", "Torch on", "When is Holi?").withIndex()) {
            page.place(label(example, 16f).apply {
                background = rounded(card, 24)
                setPadding(dp(16), dp(12), dp(16), dp(12))
                setOnClickListener { assistant.handle(example.lowercase(Locale.ROOT)) }
            }, if (index == 0) 32 else 10)
        }

        page.place(Switch(this).apply {
            text = "Listen for \"Hey Mini\""
            textSize = 16f
            setTextColor(Color.WHITE)
            background = rounded(card, 16)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            isChecked = WakeService.instance != null
            setOnClickListener {
                if (isChecked) isChecked = startWake()
                else { stopService(Intent(context, WakeService::class.java)); say("Hey Mini is off") }
            }
        }, 24)

        val prefs = getSharedPreferences("mini", MODE_PRIVATE)
        page.place(label("Change voice", 16f).apply {
            background = rounded(card, 24)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnClickListener {
                val voices = miniVoices(tts)
                if (voices.isEmpty()) say("No other voices found on this phone")
                else {
                    val next = (voices.indexOfFirst { it.name == prefs.getString("voice", null) } + 1) % voices.size
                    prefs.edit().putString("voice", voices[next].name).apply()
                    say("Hi, I'm Mini. This is voice ${next + 1} of ${voices.size}")
                }
            }
        }, 16)
        val keyBox = EditText(this).apply {
            hint = "Paste Gemini API key"
            setHintTextColor(soft)
            setTextColor(Color.WHITE)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val keyArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            place(keyBox, 0)
            place(Button(context).apply {
                text = "Save key"
                setOnClickListener {
                    val key = keyBox.text.toString().trim()
                    if (key.isNotEmpty()) {
                        prefs.edit().putString("key", key).apply()
                        keyBox.text.clear()
                        say("Key saved")
                    }
                }
            }, 8)
        }
        page.place(label("Gemini key settings", 14f, soft).apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnClickListener { keyArea.visibility = if (keyArea.visibility == View.GONE) View.VISIBLE else View.GONE }
        }, 16)
        page.place(keyArea, 0)
        page.place(label("Developed by Garood", 12f, soft), 24)

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(night)
            addView(page)
        })
    }

    private fun startWake(): Boolean {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            say("Please allow the microphone permission")
            return false
        }
        if (!Settings.canDrawOverlays(this)) {
            say("Allow display over other apps for Mini, then turn this on again")
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return false
        }
        startForegroundService(Intent(this, WakeService::class.java))
        say("Hey Mini is on. Press the home button and say Hey Mini")
        return true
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
        applyVoice(this, tts)
        tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "mini")
    }

    override fun onDestroy() {
        tts.shutdown()
        super.onDestroy()
    }
}
