package com.abaga129.tekisuto.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Lets the app's screens see whether the accessibility service is running. */
@Singleton
class ServiceState @Inject constructor() {
    private val connected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = connected.asStateFlow()

    internal fun setConnected(value: Boolean) {
        connected.value = value
    }
}
