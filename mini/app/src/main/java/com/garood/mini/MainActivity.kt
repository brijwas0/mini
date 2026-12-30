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
    private var showIntro = true
    private val assistant by lazy { Assistant(this, ::say) { output.text = it } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showIntro = savedInstanceState == null
        buildScreen()
        tts = TextToSpeech(this) {
            if (it == TextToSpeech.SUCCESS) {
                tts.language = Locale("en", "IN")
            }
        }
        if (!showIntro) askPermissions()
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
        val night = Color.BLACK
        val card = Color.parseColor("#1A1A1D")
        val soft = Color.parseColor("#8D8D95")
        window.statusBarColor = night
        window.navigationBarColor = night

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(32), dp(20), dp(24))
        }

        // Header with the small mascot where the big one lands
        val peek = FaceView(this)
        page.place(label("Mini", 30f), 0)
        page.place(peek, 4, dp(80), dp(46))
        output = label("Hi, I'm Mini. What can I do?", 22f)
        page.place(output, 20)
        page.place(label("Tap to speak", 18f, Color.BLACK).apply {
            background = rounded(Color.parseColor("#12AAFC"), 40)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            setOnClickListener { listen() }
        }, 12)

        for ((index, example) in listOf("What's the time", "Torch on", "When is Holi?").withIndex()) {
            page.place(label(example, 16f).apply {
                background = rounded(card, 16)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                setOnClickListener { assistant.handle(example.lowercase(Locale.ROOT)) }
            }, if (index == 0) 20 else 10)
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

        val root = android.widget.FrameLayout(this)
        root.setBackgroundColor(night)
        root.addView(ScrollView(this).apply { isFillViewport = true; addView(page) })
        setContentView(root)
        if (showIntro) addIntro(root, page, peek)
    }

    private fun addIntro(root: android.widget.FrameLayout, page: LinearLayout, peek: View) {
        for (k in 0 until page.childCount) page.getChildAt(k).alpha = 0f

        val hello = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.BLACK)
            isClickable = true
        }

        fun sticker(value: String, fill: Int, tilt: Float, from: Float, top: Int, delay: Long) {
            hello.place(label(value, 40f, Color.BLACK).apply {
                typeface = android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.NORMAL)
                setBackgroundColor(fill)
                setPadding(dp(16), dp(2), dp(16), dp(6))
                rotation = tilt
                translationX = dp(500) * from
                animate().translationX(0f).setStartDelay(delay).setDuration(600)
                    .setInterpolator(android.view.animation.OvershootInterpolator()).start()
            }, top, -2)
        }
        sticker("Hey there,", Color.parseColor("#12AAFC"), -4f, -1f, 56, 900L)
        sticker("I'm Mini", Color.WHITE, 3f, 1f, 4, 1150L)

        // The line that writes itself
        val line = "Say it, and I'll do it."
        val hand = label("", 22f, Color.parseColor("#8D8D95")).apply {
            typeface = android.graphics.Typeface.create("casual", android.graphics.Typeface.NORMAL)
        }
        hello.place(hand, 24)
        android.animation.ValueAnimator.ofInt(0, line.length).apply {
            startDelay = 2000
            duration = 1300
            addUpdateListener { hand.text = line.substring(0, it.animatedValue as Int) }
            start()
        }

        hello.addView(View(this), LinearLayout.LayoutParams(-1, 0, 1f))
        val mascot = MascotView(this).apply {
            translationY = dp(500).toFloat()
            animate().translationY(0f).setStartDelay(150).setDuration(700)
                .setInterpolator(android.view.animation.OvershootInterpolator(1.2f)).start()
        }
        hello.place(mascot, 0, -1, dp(304))
        root.addView(hello)

        mascot.setOnClickListener {
            mascot.isEnabled = false
            fly(root, mascot, peek) {
                for (k in 0 until page.childCount) if (page.getChildAt(k) !== peek) page.getChildAt(k).apply {
                    translationY = dp(22).toFloat()
                    animate().alpha(1f).translationY(0f).setStartDelay(k * 110L).setDuration(450).start()
                }
            }
            hello.animate().alpha(0f).setStartDelay(0).setDuration(450)
                .withEndAction { root.removeView(hello); askPermissions() }.start()
        }
    }

    // The mascot turns into a blob, floats up and lands in the header
    private fun fly(root: android.widget.FrameLayout, from: View, to: View, landed: () -> Unit) {
        fun box(v: View): FloatArray {
            val a = IntArray(2)
            val b = IntArray(2)
            v.getLocationInWindow(a)
            root.getLocationInWindow(b)
            return floatArrayOf((a[0] - b[0]).toFloat(), (a[1] - b[1]).toFloat(), v.width.toFloat(), v.height.toFloat())
        }
        val start = box(from)
        val end = box(to)
        val mid = root.width / 2f
        val frames = arrayOf(
            start + dp(40).toFloat(),
            floatArrayOf(mid - dp(90), start[1] - dp(60), dp(180).toFloat(), dp(180).toFloat(), dp(50).toFloat()),
            floatArrayOf(mid - dp(70), root.height * .28f, dp(140).toFloat(), dp(140).toFloat(), dp(70).toFloat()),
            end + dp(30).toFloat())
        val times = floatArrayOf(0f, .4f, .62f, 1f)
        val blob = FaceView(this)
        root.addView(blob, android.widget.FrameLayout.LayoutParams(start[2].toInt(), start[3].toInt()))
        from.visibility = View.INVISIBLE

        fun move(t: Float) {
            var k = 0
            while (k < 2 && t > times[k + 1]) k++
            val f = (t - times[k]) / (times[k + 1] - times[k])
            val v = FloatArray(5) { frames[k][it] + (frames[k + 1][it] - frames[k][it]) * f }
            blob.x = v[0]
            blob.y = v[1]
            blob.layoutParams = blob.layoutParams.apply { width = v[2].toInt(); height = v[3].toInt() }
            blob.radius = v[4]
        }
        move(0f)
        android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
            addUpdateListener { move(it.animatedValue as Float) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    to.alpha = 1f
                    root.removeView(blob)
                }
            })
            start()
        }
        landed()
    }

    private fun askPermissions() {
        requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE,
            Manifest.permission.RECORD_AUDIO, "android.permission.POST_NOTIFICATIONS"), 1)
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
