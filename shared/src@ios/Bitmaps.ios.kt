package com.fankrits.mateprint

import androidx.compose.ui.graphics.ImageBitmap

// ponytail: the portable (slow) path. Skia's raster API would be faster, but it can't be compiled or tried here.
actual fun IntArray.toImageBitmap(width: Int, height: Int): ImageBitmap = toImageBitmapSlowly(width, height)
