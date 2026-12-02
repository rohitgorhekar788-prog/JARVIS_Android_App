package com.rohit.jarvis

import android.content.Context

/** All user settings live here (stored privately on the phone). */
class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("jarvis", Context.MODE_PRIVATE)

    private fun get(k: String, d: String) = sp.getString(k, d) ?: d
    private fun put(k: String, v: String) = sp.edit().putString(k, v.trim()).apply()

    /** Free LLM key (Groq by default). */
    var llmKey: String
        get() = get("llmKey", "")
        set(v) = put("llmKey", v)

    /** Free Picovoice AccessKey for the "Jarvis" wake word. */
    var picoKey: String
        get() = get("picoKey", "")
        set(v) = put("picoKey", v)

    /** Any OpenAI-compatible endpoint. Groq is free and the fastest. */
    var baseUrl: String
        get() = get("baseUrl", "https://api.groq.com/openai/v1")
        set(v) = put("baseUrl", v)

    var model: String
        get() = get("model", "llama-3.1-8b-instant")
        set(v) = put("model", v)

    /** en-IN, hi-IN or mr-IN – used for speech recognition and the voice. */
    var lang: String
        get() = get("lang", "en-IN")
        set(v) = put("lang", v)

    /** Distance of the island from the top of the screen, in dp. */
    var islandY: Int
        get() = sp.getInt("islandY", 10)
        set(v) = sp.edit().putInt("islandY", v).apply()

    var memory: List<String>
        get() = get("memory", "").split("\n").filter { it.isNotBlank() }
        set(v) = sp.edit().putString("memory", v.joinToString("\n")).apply()

    fun addMemory(s: String) { memory = (memory + s.trim()).takeLast(30) }
}
