package de.cracky.carfoo

import android.content.Context
import android.net.Uri

@Suppress("UNUSED_PARAMETER")
fun ocr(ctx: Context, u: Uri, cb: (String) -> Unit) {
    // OCR via proprietary Google ML Kit is disabled in the FOSS flavor.
}
