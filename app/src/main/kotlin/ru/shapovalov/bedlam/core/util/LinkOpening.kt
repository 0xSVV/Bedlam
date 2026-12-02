package ru.shapovalov.bedlam.core.util

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri

private val ALLOWED_LINK_SCHEMES = setOf("https", "http", "mailto")

fun isSafeExternalUrl(url: String): Boolean {
    val scheme = url.trim().toUri().scheme?.lowercase() ?: return false
    return scheme in ALLOWED_LINK_SCHEMES
}

fun Context.openUrl(url: String) {
    if (!isSafeExternalUrl(url)) return
    val intent = Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(intent)
    } catch (_: Exception) {
        // No handler installed or activity launch unavailable.
    }
}
