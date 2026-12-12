package com.fankrits.mateprint

import java.util.Locale

actual fun deviceLanguage(): String = Locale.getDefault().language
