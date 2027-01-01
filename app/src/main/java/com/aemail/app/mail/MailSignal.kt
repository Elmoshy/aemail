package com.aemail.app.mail

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Wakes an open screen when new mail lands while the app sits in the background. */
object MailSignal {

    private val counter = MutableStateFlow(0L)
    val tick: StateFlow<Long> = counter.asStateFlow()

    fun bump() {
        counter.value = counter.value + 1
    }
}
