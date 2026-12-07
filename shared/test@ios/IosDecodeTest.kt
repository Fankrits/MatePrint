package com.fankrits.mateprint

import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class IosDecodeTest {
    // A 64 x 32 PNG, flat red.
    private val png = Base64.decode("iVBORw0KGgoAAAANSUhEUgAAAEAAAAAgCAIAAAAt/+nTAAAAN0lEQVR42u3PQQkAAAgEsEty/aMYyww+hcEKLNO+FgEBAQEBAQEBAQEBAQEBAQEBAQEBAQGBqwUm4yB5hDddlQAAAABJRU5ErkJggg==")

    @Test
    fun `a photo is decoded no bigger than asked and remembers its real size`() {
        val d = assertNotNull(decodeShrunk(png, 16))
        assertEquals(16 to 8, d.width to d.height)
        assertEquals(64 to 32, d.originalWidth to d.originalHeight)
        assertEquals(0xFF, d.argb[0] ushr 24) // opaque
        assertEquals(true, (d.argb[0] shr 16 and 0xFF) > 150) // and red
    }

    @Test
    fun `bytes that are not an image give nothing instead of crashing`() {
        assertNull(decodeShrunk("nope".encodeToByteArray(), 16))
    }
}
