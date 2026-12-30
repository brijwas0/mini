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
import android.speech.tts.UtteranceProgressListener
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

import android.content.Context
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper

class Assistant(
    base: Context,
    private val say: (String) -> Unit,
    private val status: (String) -> Unit
) : ContextWrapper(base) {
    private var request = 0

    // Drops the answer of a Gemini request that was interrupted
    fun cancel() { request++ }

    private fun closeApp(name: String) {
        if (name.isBlank()) return say("Which app?")
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(main, 0)
            .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
        val app = apps.firstOrNull { it.first.equals(name, true) }
            ?: apps.firstOrNull { it.first.contains(name, true) }
            ?: return say("I couldn't find $name")

        @Suppress("DEPRECATION")
        val mode = getSystemService(AppOpsManager::class.java)
            .checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), packageName)
        if (mode != AppOpsManager.MODE_ALLOWED) {
            say("Please allow usage access for Mini")
            startActivity(Intent(android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS))
            return
        }

        val now = System.currentTimeMillis()
        val events = getSystemService(UsageStatsManager::class.java).queryEvents(now - 86_400_000, now)
        val event = UsageEvents.Event()
        var onScreen: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            @Suppress("DEPRECATION")
            if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) onScreen = event.packageName
        }
        if (onScreen != app.second) return say("${app.first} isn't even open")
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
        say("Closing ${app.first}")
    }
    override fun startActivity(intent: Intent) {
        super.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun has(cmd: String, words: String) = Regex("\\b($words)\\b").containsMatchIn(cmd)

    private fun strip(cmd: String, words: String) =
        cmd.replace(Regex("\\b($words)\\b"), " ").replace(Regex("\\s+"), " ").trim()

    fun handle(cmd: String) {
        when {
            has(cmd, "call") -> call(strip(cmd, "call|karo|kar|ko|please|mini"))
            has(cmd, "search") -> search(cmd.substringAfter("search").trim())
            has(cmd, "torch|flashlight") -> torch(!has(cmd, "off|band|bandh"))
            has(cmd, "close|band") -> closeApp(strip(cmd, "close|band|karo|kar|please|mini|app"))
            has(cmd, "open|opne|kholo") -> openApp(strip(cmd, "open|opne|kholo|please|mini|app"))
            has(cmd, "time|baje") && !has(cmd, "of|when|kab") -> say("It's " + SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date()))
            has(cmd, "date|tarikh") && !has(cmd, "of|when|kab") -> say("Today is " + SimpleDateFormat("EEEE, d MMMM yyyy", Locale.ENGLISH).format(Date()))
            else -> askGemini(cmd)
        }
    }

    private fun call(name: String) {
        if (name.isBlank()) return say("Whom should I call?")
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED
        ) return say("Please allow contacts and phone permission")

        val found = linkedMapOf<String, String>()
        contentResolver.query(
            Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER),
            "${Phone.DISPLAY_NAME} LIKE ?", arrayOf("%$name%"), null
        )?.use { c -> while (c.moveToNext()) found.putIfAbsent(c.getString(0), c.getString(1)) }

        val match = found.keys.firstOrNull { it.equals(name, true) } ?: found.keys.singleOrNull()
        when {
            match != null -> {
                say("Calling $match")
                startActivity(Intent(Intent.ACTION_CALL, Uri.fromParts("tel", found[match], null)))
            }
            found.isEmpty() -> say("I couldn't find $name")
            else -> say("I found ${found.keys.take(3).joinToString()}. Please say the full name")
        }
    }

    private fun search(query: String) {
        if (!isOnline()) return say("Internet not connected. Please turn it on.")
        val term = query.replace(Regex("\\s+on (amazon|youtube)$"), "")
        if (term.isBlank()) return say("What should I search?")
        val url = when {
            query.endsWith("on amazon") -> "https://www.amazon.in/s?k="
            query.endsWith("on youtube") -> "https://www.youtube.com/results?search_query="
            else -> "https://www.google.com/search?q="
        } + Uri.encode(term)
        say("Searching $term")
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        try { startActivity(Intent(view).setPackage("com.android.chrome")) }
        catch (e: Exception) {
            try { startActivity(view) }
            catch (e2: Exception) { startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, term)) }
        }
    }

    private fun openApp(name: String) {
        if (name.isBlank()) return say("Which app?")
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(main, 0)
            .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
        val app = apps.firstOrNull { it.first.equals(name, true) }
            ?: apps.firstOrNull { it.first.contains(name, true) }
            ?: return say("I couldn't find $name")
        say("Opening ${app.first}")
        packageManager.getLaunchIntentForPackage(app.second)?.let { startActivity(it) }
    }

    private fun torch(on: Boolean) {
        val cm = getSystemService(CameraManager::class.java)
        try {
            val id = cm.cameraIdList.first {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            cm.setTorchMode(id, on)
            say(if (on) "Torch on" else "Torch off")
        } catch (e: Exception) { say("I couldn't control the torch") }
    }

    private fun askGemini(question: String) {
        if (!isOnline()) return say("Internet not connected. Please turn it on.")
        val key = getSharedPreferences("mini", MODE_PRIVATE).getString("key", null)
            ?: return say("Please save your Gemini API key first")
        status("Thinking... tap or say Hey Mini to interrupt")
        val id = ++request
        val today = SimpleDateFormat("d MMMM yyyy", Locale.ENGLISH).format(Date())
        Thread {
            val reply = try {
                val prompt = "Today is $today. Answer briefly in plain text: $question"
                val body = JSONObject().put("contents", JSONArray().put(
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                val c = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent")
                    .openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.connectTimeout = 20000
                c.readTimeout = 60000
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.setRequestProperty("x-goog-api-key", key)
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                if (c.responseCode == 200) {
                    val parts = JSONObject(c.inputStream.bufferedReader().readText())
                        .getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content").getJSONArray("parts")
                    (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text") }
                } else {
                    val raw = c.errorStream?.bufferedReader()?.readText().orEmpty()
                    val detail = runCatching { JSONObject(raw).getJSONObject("error").getString("message") }.getOrDefault("")
                    "Gemini error ${c.responseCode}. ${detail.take(200)}"
                }
            } catch (e: Exception) {
                "I couldn't reach Gemini. ${e.javaClass.simpleName}"
            }
            Handler(Looper.getMainLooper()).post { if (id == request) say(reply) }
        }.start()
    }

    fun isOnline(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}

// Offline English (India) voices, or any offline English voice if there are none
fun miniVoices(tts: android.speech.tts.TextToSpeech): List<android.speech.tts.Voice> {
    val english = runCatching { tts.voices.orEmpty() }.getOrDefault(emptySet())
        .filter { it.locale.language == "en" && !it.isNetworkConnectionRequired }
        .sortedBy { it.name }
    return english.filter { it.locale.country == "IN" }.ifEmpty { english }
}

fun applyVoice(context: Context, tts: android.speech.tts.TextToSpeech) {
    val name = context.getSharedPreferences("mini", Context.MODE_PRIVATE).getString("voice", null) ?: return
    miniVoices(tts).firstOrNull { it.name == name }?.let { tts.voice = it }
}
