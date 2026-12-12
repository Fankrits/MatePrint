package com.fankrits.mateprint

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/** Contrast/brightness and the two dithers are our own code now; the hashes are what the library they replaced (kmp-printer 3.0.0) produced for the same input. */
class LevelsAndDithersTest {
    @Test
    fun `levels and dithers give the same pixels as before`() {
        val rnd = Random(42)
        val sizes = listOf(1 to 1, 2 to 3, 7 to 5, 31 to 17, 64 to 48, 1 to 9, 9 to 1)
        val dithers = listOf(
            1262, 1262, -1344247769, -1344247769, -1774524774, 1252337044, -799016768, 3835570,
            -226102227, 776395621, 1188810356, 1188810356, -203627660, -203627660,
        )
        val got = sizes.flatMap { (w, h) ->
            val gray = IntArray(w * h) { rnd.nextInt(256) }
            listOf(floydSteinberg(gray, w, h).contentHashCode(), atkinson(gray, w, h).contentHashCode())
        }
        assertEquals(dithers, got)

        val values = IntArray(500) { rnd.nextInt(256) } + intArrayOf(0, 255, 128, 127, 129)
        val levels = listOf(
            0 to 0 to -1644658467, 50 to -30 to -1454897063, -80 to 70 to -1372062335, 100 to 100 to -1409885728, -100 to -100 to 39845506,
            1 to 0 to 254267449, 0 to 1 to 1184990879, -1 to 0 to 593074433, 99 to -100 to 1540674682,
        )
        for ((cb, hash) in levels) assertEquals(hash, adjustLevels(values, cb.first, cb.second).contentHashCode(), "contrast ${cb.first}, brightness ${cb.second}")
    }
}
