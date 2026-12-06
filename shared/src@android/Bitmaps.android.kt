package com.fankrits.mateprint

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

actual fun IntArray.toImageBitmap(width: Int, height: Int): ImageBitmap =
    Bitmap.createBitmap(IntArray(size) { this[it] or (0xFF shl 24) }, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
