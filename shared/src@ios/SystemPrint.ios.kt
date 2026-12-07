package com.fankrits.mateprint

// iOS gets its print dialog (AirPrint) in the iOS task; until then it has none, and the printer list shows only Save as PDF.
actual fun platformSystemPrint(): SystemPrint? = null
