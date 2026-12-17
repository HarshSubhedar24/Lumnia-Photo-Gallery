package com.lumina.gallery

import android.os.Trace
import java.util.concurrent.atomic.AtomicInteger

internal class GalleryTrace(private val name: String) {
    private var cookie: Int? = null

    fun start() {
        finish()
        if (!Trace.isEnabled()) return
        cookie = nextCookie.incrementAndGet().also { Trace.beginAsyncSection(name, it) }
    }

    fun finish() {
        cookie?.let { Trace.endAsyncSection(name, it) }
        cookie = null
    }

    private companion object { val nextCookie = AtomicInteger() }
}
