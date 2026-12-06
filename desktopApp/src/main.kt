package com.fankrits.mateprint

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import java.io.File

/** Files named on the command line are opened on start. */
fun main(args: Array<String>) = application {
    LaunchedEffect(Unit) {
        incoming = args.map(::File).filter { it.isFile }.map { Picked(it.name, it.readBytes()) }
    }
    Window(onCloseRequest = ::exitApplication, title = "MatePrint") {
        App()
    }
}
