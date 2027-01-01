package com.rikodev.gamesolver.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * কেন্দ্রীয় জরুরি স্টপ (Emergency Stop) কন্ট্রোলার।
 * ভাসমান স্টপ বোতাম, নোটিফিকেশনের স্টপ অ্যাকশন, কিংবা সামনের অ্যাপ বদলে গেলে
 * একই মুহূর্তে ক্যাপচার ও প্লেয়ার জেসচার থামিয়ে দেয়।
 */
class EmergencyStopController {

    private val stopped = AtomicBoolean(false)
    private val _stopReasonBn = MutableStateFlow<String?>(null)
    val stopReasonBn: StateFlow<String?> = _stopReasonBn.asStateFlow()

    private val listeners = CopyOnWriteArrayList<(String) -> Unit>()

    val isStopped: Boolean
        get() = stopped.get()

    fun reset() {
        stopped.set(false)
        _stopReasonBn.value = null
    }

    fun trigger(reasonBn: String = "জরুরি স্টপ চাপা হয়েছে") {
        if (stopped.compareAndSet(false, true)) {
            _stopReasonBn.value = reasonBn
            for (listener in listeners) {
                runCatching { listener(reasonBn) }
            }
        }
    }

    fun addListener(listener: (String) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (String) -> Unit) {
        listeners.remove(listener)
    }

    companion object {
        /** পুরো অ্যাপ জুড়ে শেয়ার করা ডিফল্ট ইনস্ট্যান্স। */
        val global = EmergencyStopController()
    }
}
