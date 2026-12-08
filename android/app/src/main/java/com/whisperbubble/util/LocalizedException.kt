package com.whisperbubble.util

import android.content.Context
import androidx.annotation.StringRes

/**
 * An error whose user-facing text lives in string resources, so it follows the app's locale.
 * Code without a Context throws it; UI resolves the text with [userMessage].
 */
class LocalizedException(
    @StringRes val messageRes: Int,
    vararg val formatArgs: Any
) : Exception("Localized error (resId=0x${messageRes.toString(16)}, args=${formatArgs.toList()})")

/** User-facing text: the localized resource for [LocalizedException], otherwise the raw message. */
fun Throwable.userMessage(context: Context): String? =
    if (this is LocalizedException) context.getString(messageRes, *formatArgs) else message
