package com.rohit.jarvis

import ai.picovoice.porcupine.Porcupine
import ai.picovoice.porcupine.PorcupineException
import ai.picovoice.porcupine.PorcupineManager
import ai.picovoice.porcupine.PorcupineManagerCallback
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Foreground service = JARVIS stays alive with the app closed.
 *
 *  "Jarvis" (Porcupine, on-device)  ->  beep + island pops (instant)
 *   -> phone speech recognition (partial text shown live)
 *   -> streaming free LLM  -> sentence-by-sentence TTS (starts talking after the 1st sentence)
 */
class JarvisService : Service() {

    companion object {
        private const val ACTION_START = "jarvis.start"
        private const val ACTION_STOP = "jarvis.stop"
        private const val ACTION_ASK = "jarvis.ask"
        private const val EXTRA_TEXT = "text"
        private const val CHANNEL = "jarvis_channel"
        private const val NOTIF_ID = 7

        fun start(ctx: Context) = ContextCompat.startForegroundService(
            ctx, Intent(ctx, JarvisService::class.java).setAction(ACTION_START))

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, JarvisService::class.java).setAction(ACTION_STOP))
        }

        fun ask(ctx: Context, text: String) = ContextCompat.startForegroundService(
            ctx, Intent(ctx, JarvisService::class.java).setAction(ACTION_ASK).putExtra(EXTRA_TEXT, text))
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var prefs: Prefs
    private lateinit var llm: Llm
    private lateinit var speaker: Speaker
    private var island: Island? = null
    private var porcupine: PorcupineManager? = null
    private var recognizer: SpeechRecognizer? = null
    private var preferOffline = true
    private var started = false
    private var state = JState.OFF
    @Volatile private var turn = 0
    private val history = ArrayList<Pair<String, String>>()

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        llm = Llm(prefs)
        speaker = Speaker(this) { main.post { if (state == JState.SPEAKING) setState(JState.IDLE) } }
        island = Island(this, prefs, onTap = { onIslandTap() }, onLong = { openApp() })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown(); stopSelf(); return START_NOT_STICKY
        }
        ensureStarted()
        if (intent?.action == ACTION_ASK) handleCommand(intent.getStringExtra(EXTRA_TEXT).orEmpty())
        return START_STICKY
    }

    // ---------------------------------------------------------------- startup

    private fun ensureStarted() {
        if (started) return
        started = true
        createChannel()
        val n = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else startForeground(NOTIF_ID, n)
        } catch (e: Exception) {
            // Android refuses to (re)start a microphone service from the background – open the app once.
            started = false
            Bus.error.value = "Open the JARVIS app once to restart: ${e.javaClass.simpleName}"
            stopSelf()
            return
        }
        island?.show()
        setState(JState.IDLE)
        Bus.error.value = ""
        startWakeWord()
    }

    private fun startWakeWord() {
        if (prefs.picoKey.isBlank()) {
            Bus.error.value = "Add your free Picovoice key in Settings to enable “Hello Jarvis”. You can still tap the island."
            return
        }
        try {
            porcupine = PorcupineManager.Builder()
                .setAccessKey(prefs.picoKey)
                .setKeyword(Porcupine.BuiltInKeyword.JARVIS)
                .setSensitivity(0.7f)
                .build(applicationContext, PorcupineManagerCallback { _ -> main.post { beginListening() } })
            porcupine?.start()
        } catch (e: PorcupineException) {
            Bus.error.value = "Wake word error: ${e.message}"
        }
    }

    // -------------------------------------------------------------- listening

    private fun beginListening() {
        interrupt()
        setState(JState.LISTENING, "Listening…")
        beep()
        try { porcupine?.stop() } catch (_: Exception) {}
        startRecognizer()
    }

    private fun startRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Bus.error.value = "No speech recognition service on this phone (install Google app)."
            resumeWakeWord(); setState(JState.IDLE); return
        }
        val sr = recognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also { recognizer = it }
        sr.setRecognitionListener(listener)
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.lang)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
        }
        sr.startListening(i)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(p: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(t: Int, b: Bundle?) {}

        override fun onPartialResults(b: Bundle?) {
            val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: return
            Bus.partial.value = t
            island?.setText(t)
        }

        override fun onResults(b: Bundle?) {
            val t = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            resumeWakeWord()
            Bus.partial.value = ""
            if (t.isBlank()) setState(JState.IDLE) else handleCommand(t)
        }

        override fun onError(error: Int) {
            // 12/13 = offline language pack missing -> retry using the online recogniser
            if ((error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                    error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) && preferOffline) {
                preferOffline = false
                startRecognizer(); return
            }
            if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                recognizer?.destroy(); recognizer = null
            }
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                Bus.error.value = "Microphone permission missing."
            }
            Bus.partial.value = ""
            resumeWakeWord()
            setState(JState.IDLE)
        }
    }

    private fun resumeWakeWord() {
        try { porcupine?.start() } catch (_: Exception) {}
    }

    // ------------------------------------------------------------- answering

    private fun handleCommand(raw: String) {
        val text = raw.trim()
        if (text.isEmpty()) return
        Bus.add(Msg(true, text))
        val low = text.lowercase(Locale.ROOT).trim(' ', '.', '!', '?')

        if (low in setOf("stop", "cancel", "quiet", "be quiet", "ok stop", "shut up", "थांब", "बस", "रुको")) {
            interrupt(); setState(JState.IDLE); return
        }
        localAnswer(low, text)?.let { reply(it); return }

        if (prefs.llmKey.isBlank()) {
            reply("Please add your free Groq key in Settings first."); return
        }

        setState(JState.THINKING, "Thinking…")
        history += "user" to text
        while (history.size > 12) history.removeAt(0)

        val my = ++turn
        speaker.setLanguage(langFor(text))
        speaker.begin()
        Bus.startAssistant()
        val full = StringBuilder()

        llm.stream(
            history.toList(), systemPrompt(),
            onDelta = { d ->
                if (my == turn) {
                    full.append(d)
                    speaker.feed(d)                         // speak as soon as the first sentence is ready
                    val shown = full.toString()
                    main.post {
                        if (my == turn) {
                            if (state == JState.THINKING) setState(JState.SPEAKING)
                            Bus.setAssistant(shown)
                            island?.setText(shown.takeLast(90))
                        }
                    }
                }
            },
            onDone = {
                if (my == turn) {
                    speaker.end()
                    main.post { history += "assistant" to full.toString() }
                }
            },
            onError = { e ->
                main.post {
                    if (my == turn) {
                        speaker.stop()
                        Bus.setAssistant("⚠ $e")
                        setState(JState.IDLE)
                    }
                }
            },
        )
    }

    /** Things JARVIS can answer instantly with no internet and no AI at all. */
    private fun localAnswer(low: String, original: String): String? {
        val now = Date()
        return when {
            low.startsWith("remember ") -> {
                prefs.addMemory(original.substring(9).removePrefix("that ").trim())
                "Okay, I'll remember that."
            }
            low == "forget everything" || low == "clear memory" -> {
                prefs.memory = emptyList(); "Memory cleared."
            }
            low.contains("what time") || low.contains("time is it") || low.contains("वाजले") ->
                "It's " + SimpleDateFormat("h:mm a", Locale.ENGLISH).format(now) + "."
            low.contains("today's date") || low.contains("what date") || low.contains("what day") ->
                "Today is " + SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH).format(now) + "."
            else -> null
        }
    }

    private fun reply(text: String) {
        speaker.setLanguage("en-IN")
        speaker.begin(); speaker.feed(text); speaker.end()
        Bus.add(Msg(false, text))
        setState(JState.SPEAKING, text)
    }

    private fun systemPrompt(): String {
        val mem = prefs.memory
        return "You are JARVIS, a warm, witty and sharp personal AI assistant for Rohit. " +
            "You are a VOICE assistant: answer in one to three short spoken sentences unless asked for more detail. " +
            "Never use markdown, lists, emojis or code fences. " +
            "Reply in the user's language (English, Hindi or Marathi; match Roman-script Hinglish/Marathi in kind). " +
            "Help with English speaking practice (gently correct mistakes), coding, studies, interviews and daily planning." +
            if (mem.isNotEmpty()) "\nThings the user asked you to remember:\n- " + mem.joinToString("\n- ") else ""
    }

    private fun langFor(text: String): String {
        val deva = text.any { it.code in 0x0900..0x097F }
        return when {
            deva && (prefs.lang == "hi-IN" || prefs.lang == "mr-IN") -> prefs.lang
            deva -> "hi-IN"
            else -> "en-IN"
        }
    }

    /** Stops talking and cancels any running request (used for barge-in: say "Jarvis" again). */
    private fun interrupt() {
        turn++
        llm.cancel()
        speaker.stop()
        try { recognizer?.cancel() } catch (_: Exception) {}
    }

    // -------------------------------------------------------------------- ui

    private fun onIslandTap() {
        when (state) {
            JState.IDLE, JState.OFF -> beginListening()
            JState.LISTENING -> try { recognizer?.stopListening() } catch (_: Exception) {}
            else -> { interrupt(); resumeWakeWord(); setState(JState.IDLE) }
        }
    }

    private fun setState(s: JState, label: String = "") {
        state = s
        Bus.state.value = s
        island?.update(s, label)
    }

    private fun openApp() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun beep() {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_MUSIC, 70)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 110)
            main.postDelayed({ tg.release() }, 400)
        } catch (_: Exception) {}
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "JARVIS is listening", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, JarvisService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("JARVIS is active")
            .setContentText("Say “Hello Jarvis” or tap the island")
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .build()
    }

    // --------------------------------------------------------------- cleanup

    private fun shutdown() {
        started = false
        interrupt()
        try { porcupine?.stop(); porcupine?.delete() } catch (_: Exception) {}
        porcupine = null
        try { recognizer?.destroy() } catch (_: Exception) {}
        recognizer = null
        island?.hide()
        speaker.shutdown()
        state = JState.OFF
        Bus.state.value = JState.OFF
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        if (started) shutdown()
        super.onDestroy()
    }
}
