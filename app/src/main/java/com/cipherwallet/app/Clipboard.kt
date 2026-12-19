package com.cipherwallet.app

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle

/** Copies a secret to the clipboard, marks it sensitive on Android 13+, and auto-clears it. */
fun copySensitive(context: Context, text: String) = SensitiveClipboard.copy(context, text)

object SensitiveClipboard {
    private const val CLEAR_DELAY_MS = 15_000L
    private const val LABEL = "CipherWallet"

    private val handler = Handler(Looper.getMainLooper())
    private var pendingClear: Runnable? = null
    private var generation = 0

    fun copy(context: Context, text: String) {
        val appContext = context.applicationContext
        try {
            val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText(LABEL, text)
            if (Build.VERSION.SDK_INT >= 33) {
                clip.description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
            cm.setPrimaryClip(clip)

            pendingClear?.let { handler.removeCallbacks(it) }
            val gen = ++generation
            val clearTask = Runnable {
                if (gen == generation) {
                    pendingClear = null
                    clearIfOurs(appContext)
                }
            }
            pendingClear = clearTask
            handler.postDelayed(clearTask, CLEAR_DELAY_MS)
        } catch (_: Exception) {
        }
    }

    /** Clears any pending timer and removes the clipboard entry immediately (lock / wipe). */
    fun clearNow(context: Context) {
        val appContext = context.applicationContext
        generation++
        pendingClear?.let { handler.removeCallbacks(it) }
        pendingClear = null
        clearInternal(appContext)
    }

    private fun clearIfOurs(context: Context) {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val label = cm.primaryClipDescription?.label?.toString()
            // If the user copied something else after us, leave their clipboard alone.
            if (label == null || label == LABEL) clearInternal(context, cm)
        } catch (_: Exception) {
        }
    }

    private fun clearInternal(context: Context, existing: ClipboardManager? = null) {
        try {
            val cm = existing ?: (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                cm.clearPrimaryClip()
            } else {
                cm.setPrimaryClip(ClipData.newPlainText("", ""))
            }
        } catch (_: Exception) {
        }
    }
}
