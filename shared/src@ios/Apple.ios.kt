@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.fankrits.mateprint

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.create
import platform.posix.memcpy
import kotlinx.cinterop.refTo

/** The bytes as an NSData (copied), for the Apple APIs that take one. */
fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

/** An NSData's bytes (copied). */
fun NSData.toByteArray(): ByteArray = ByteArray(length.toInt()).also { out ->
    if (out.isNotEmpty()) memcpy(out.refTo(0), bytes, length)
}
