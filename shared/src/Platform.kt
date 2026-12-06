package com.fankrits.mateprint

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
