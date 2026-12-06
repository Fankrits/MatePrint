package com.fankrits.mateprint

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/** A solid-color PNG file's bytes. */
fun png(w: Int, h: Int) = ByteArrayOutputStream().also { out ->
    val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).apply { for (y in 0 until h) for (x in 0 until w) setRGB(x, y, 0x336699) }
    ImageIO.write(img, "png", out)
}.toByteArray()
