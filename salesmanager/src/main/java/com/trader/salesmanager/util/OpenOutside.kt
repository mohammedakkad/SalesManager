package com.trader.salesmanager.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.net.toUri

/** The dialer with the number in it; the user presses the call button. */
fun Context.dial(phone: String) = openOutside(Intent(Intent.ACTION_DIAL, "tel:$phone".toUri()))

/** A link in WhatsApp or the browser. */
fun Context.openLink(url: String) = openOutside(Intent(Intent.ACTION_VIEW, url.toUri()))

private fun Context.openOutside(intent: Intent) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "لا يوجد تطبيق مناسب على هذا الجهاز", Toast.LENGTH_LONG).show()
    }
}
