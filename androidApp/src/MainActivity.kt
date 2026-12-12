package com.fankrits.mateprint

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.print.PrintManager
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val wifi = applicationContext.getSystemService(WIFI_SERVICE) as WifiManager
        multicastLock = {
            val lock = wifi.createMulticastLock("mateprint-discovery").apply { acquire() }
            AutoCloseable { lock.release() }
        }
        printManager = getSystemService(PRINT_SERVICE) as PrintManager
        if (savedInstanceState == null) open(intent) // a recreated activity must not reopen what was already handed over
        setContent {
            App()
        }
    }

    override fun onDestroy() {
        printManager = null // it belongs to this activity
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        open(intent)
    }

    /** "Open with" and Share: reads the files the other app pointed at and hands them to [App]. */
    private fun open(intent: Intent) {
        val uris = when (intent.action) {
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            Intent.ACTION_SEND -> listOfNotNull(stream(intent))
            Intent.ACTION_SEND_MULTIPLE -> streams(intent)
            else -> return
        }
        lifecycleScope.launch {
            val files = withContext(Dispatchers.IO) {
                // Only content:// is read: a file:// from another app could point at this app's own private files.
                uris.filter { it.scheme == ContentResolver.SCHEME_CONTENT }
                    .mapNotNull { u -> runCatching { Picked(nameOf(u), contentResolver.openInputStream(u)!!.use { it.readCapped() }) }.getOrNull() }
            }
            incoming = files
        }
    }

    private fun nameOf(uri: Uri): String =
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment ?: "file"

    @Suppress("DEPRECATION")
    private fun stream(i: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM)

    @Suppress("DEPRECATION")
    private fun streams(i: Intent): List<Uri> =
        (if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)).orEmpty()
}

@Preview
@Composable
fun AppAndroidPreview() {
    App()
}
