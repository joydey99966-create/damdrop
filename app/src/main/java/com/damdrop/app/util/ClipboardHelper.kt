package com.damdrop.app.util

import android.content.ClipboardManager
import android.content.Context
import com.damdrop.app.data.UrlNormalizer

/**
 * Foreground-only clipboard reading for the clipboard-link banner.
 *
 * Call only from the foreground (e.g. home `onResume`): Android 10+ only
 * allows clipboard access while the app is in the foreground, and Android
 * 12+ shows a system toast when it is read — both are expected behaviour.
 * The clipboard content is never stored (only the normalised URL the user
 * was already offered, via Prefs) and never logged.
 */
object ClipboardHelper {

    /**
     * The clipboard URL, normalised, or null when the clipboard does not
     * hold plain text starting with http:// or https://.
     */
    fun getClipboardUrl(context: Context): String? {
        val clipboard =
            context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return null
        if (!clipboard.hasPrimaryClip()) return null
        val text = clipboard.primaryClip
            ?.getItemAt(0)
            ?.coerceToText(context)
            ?.toString()
            ?.trim()
            ?: return null
        if (!text.startsWith("http://") && !text.startsWith("https://")) return null
        val normalized = UrlNormalizer.normalize(text)
        return normalized.ifBlank { null }
    }
}
