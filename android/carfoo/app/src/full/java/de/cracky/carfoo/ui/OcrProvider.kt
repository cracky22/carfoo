package de.cracky.carfoo

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

fun ocr(ctx: Context, u: Uri, cb: (String) -> Unit) {
    TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        .process(InputImage.fromFilePath(ctx, u))
        .addOnSuccessListener { t ->
            Regex("\\d[\\d .,]{2,}\\d")
                .findAll(t.text)
                .map { it.value.filter(Char::isDigit) }
                .filter { it.length in 3..7 }
                .maxByOrNull { it.length }
                ?.let(cb)
        }
}
