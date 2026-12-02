package com.rohit.jarvis

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

enum class JState { OFF, IDLE, LISTENING, THINKING, SPEAKING }

data class Msg(val fromUser: Boolean, val text: String)

/** Tiny shared state so the service and the app screen stay in sync. */
object Bus {
    val state = MutableStateFlow(JState.OFF)
    val partial = MutableStateFlow("")
    val error = MutableStateFlow("")
    val log = MutableStateFlow<List<Msg>>(emptyList())

    fun add(m: Msg) = log.update { (it + m).takeLast(60) }

    /** Starts an empty assistant bubble that is filled while the reply streams in. */
    fun startAssistant() = add(Msg(false, ""))

    fun setAssistant(text: String) = log.update { old ->
        if (old.isNotEmpty() && !old.last().fromUser) old.dropLast(1) + Msg(false, text)
        else old + Msg(false, text)
    }
}
