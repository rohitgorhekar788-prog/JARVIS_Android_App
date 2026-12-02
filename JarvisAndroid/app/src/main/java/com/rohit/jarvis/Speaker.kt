package com.rohit.jarvis

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Speaks the reply sentence-by-sentence WHILE the AI is still writing it.
 * Uses the phone's built-in voice, so it is free and has no network delay.
 */
class Speaker(ctx: Context, private val onIdle: () -> Unit) : TextToSpeech.OnInitListener {
    private val tts = TextToSpeech(ctx.applicationContext, this)
    @Volatile private var ready = false
    private val buf = StringBuilder()
    private var pending = 0
    private var finishedInput = true
    private var firstChunk = true
    private var gen = 0
    private var counter = 0

    override fun onInit(status: Int) {
        ready = status == TextToSpeech.SUCCESS
        if (!ready) return
        tts.setSpeechRate(1.1f)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) = finish(id)
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) = finish(id)
            override fun onStop(id: String?, interrupted: Boolean) = finish(id)
        })
    }

    private fun finish(id: String?) {
        val g = id?.substringBefore(':')?.toIntOrNull() ?: return
        val idle = synchronized(this) {
            if (g != gen) return
            pending--
            finishedInput && pending <= 0
        }
        if (idle) onIdle()
    }

    fun setLanguage(tag: String) {
        if (!ready) return
        val r = tts.setLanguage(Locale.forLanguageTag(tag))
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage(Locale("hi", "IN"))
        }
    }

    fun begin() = synchronized(this) {
        buf.setLength(0); finishedInput = false; firstChunk = true
    }

    fun feed(delta: String) {
        val sentences = ArrayList<String>()
        synchronized(this) {
            buf.append(delta)
            while (true) {
                val i = findBreak()
                if (i < 0) break
                sentences += buf.substring(0, i + 1)
                buf.delete(0, i + 1)
            }
        }
        sentences.forEach { say(it) }
    }

    fun end() {
        val rest: String
        synchronized(this) {
            rest = buf.toString()
            buf.setLength(0)
            finishedInput = true
        }
        say(rest)
        val idle = synchronized(this) { pending <= 0 }
        if (idle) onIdle()
    }

    fun stop() {
        synchronized(this) { gen++; pending = 0; buf.setLength(0); finishedInput = true }
        if (ready) tts.stop()
    }

    fun shutdown() {
        tts.stop(); tts.shutdown()
    }

    /** First chunk may break at a comma so speech starts earlier. */
    private fun findBreak(): Int {
        for (i in 0 until buf.length) {
            val c = buf[i]
            val strong = c == '.' || c == '!' || c == '?' || c == '\u0964' || c == '\n'
            val soft = firstChunk && (c == ',' || c == ';' || c == ':') && i >= 18
            if (!strong && !soft) continue
            if (c == '.' && i + 1 < buf.length && buf[i + 1].isDigit()) continue
            return i
        }
        return -1
    }

    private fun say(raw: String) {
        val clean = raw
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("[`*_#>|\\[\\]]"), "")
            .trim()
        if (clean.isBlank() || !ready) return
        val id: String
        synchronized(this) {
            firstChunk = false
            pending++
            id = "$gen:${counter++}"
        }
        tts.speak(clean, TextToSpeech.QUEUE_ADD, null, id)
    }
}
