package com.fankrits.mateprint

import androidx.compose.ui.window.ComposeUIViewController
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.dataWithContentsOfURL

fun ViewController() = ComposeUIViewController { App() }

/** "Open in MatePrint": the SwiftUI app hands over the file's URL (see iosApp.swift). App opens it as soon as it sees it. */
fun openIncoming(url: NSURL) {
    val scoped = url.startAccessingSecurityScopedResource() // false for a file already inside the app's own folder, which is fine
    try {
        val data = NSData.dataWithContentsOfURL(url) ?: return
        incoming = listOf(Picked(url.lastPathComponent ?: "file", data.toByteArray()))
    } finally {
        if (scoped) url.stopAccessingSecurityScopedResource()
    }
}
