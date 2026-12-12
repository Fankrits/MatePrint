package com.fankrits.mateprint

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.awt.Desktop
import java.awt.Taskbar
import java.awt.datatransfer.DataFlavor
import java.io.File
import javax.imageio.ImageIO

/** Reads [files] off the UI thread and hands them to the app: photos become pages, a PDF opens as the document. */
private fun open(files: List<File>) {
    CoroutineScope(Dispatchers.IO).launch {
        // readCapped: a huge file dropped by mistake must not be read whole into memory before it can be refused.
        incoming = files.filter { it.isFile }.mapNotNull { f -> runCatching { Picked(f.name, f.inputStream().use { it.readCapped() }) }.getOrNull() }
    }
}

/** Files dragged onto the window. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
private val drop = object : DragAndDropTarget {
    override fun onDrop(event: DragAndDropEvent): Boolean {
        val t = event.awtTransferable
        if (!t.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) return false
        @Suppress("UNCHECKED_CAST")
        open(t.getTransferData(DataFlavor.javaFileListFlavor) as List<File>)
        return true
    }
}

/** Files named on the command line, dropped on the window, or sent by "Open with" are opened. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
fun main(args: Array<String>) = application {
    val icon = remember { ImageIO.read(Thread.currentThread().contextClassLoader.getResource("icon.png")) } // desktopApp/resources/icon.png
    val painter = remember { BitmapPainter(icon.toComposeImageBitmap()) }
    LaunchedEffect(Unit) {
        open(args.map(::File))
        // macOS hands "Open with" and files dropped on the Dock icon over like this; elsewhere there is no such hook.
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_OPEN_FILE)) {
            Desktop.getDesktop().setOpenFileHandler { open(it.files) }
        }
        if (Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) {
            Taskbar.getTaskbar().iconImage = icon // the Dock / taskbar icon
        }
    }
    // Wide enough for the settings to sit beside the preview (that layout starts at 840 dp).
    Window(onCloseRequest = ::exitApplication, title = "MatePrint", icon = painter, state = rememberWindowState(size = DpSize(1120.dp, 760.dp))) {
        window.minimumSize = java.awt.Dimension(480, 640)
        Box(Modifier.fillMaxSize().dragAndDropTarget(shouldStartDragAndDrop = { true }, target = drop)) { App() }
    }
}
