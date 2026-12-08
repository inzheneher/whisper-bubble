package com.whisperbubble.util

import android.content.Context
import com.whisperbubble.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mock

class UserMessageTest {

    @Test
    fun localizedExceptionResolvesThroughContext() {
        val ctx = mock(Context::class.java)
        doReturn("Download “Tiny” first").`when`(ctx).getString(R.string.err_model_not_downloaded, "Tiny")
        val e = LocalizedException(R.string.err_model_not_downloaded, "Tiny")
        assertEquals("Download “Tiny” first", e.userMessage(ctx))
    }

    @Test
    fun otherExceptionsUseRawMessage() {
        assertEquals("HTTP 500: boom", RuntimeException("HTTP 500: boom").userMessage(mock(Context::class.java)))
    }
}
