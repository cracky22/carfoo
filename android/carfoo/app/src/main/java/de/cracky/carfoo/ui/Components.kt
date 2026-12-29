@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
package de.cracky.carfoo

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone

val FUELS = listOf("Super E5", "Super E10", "Super Plus", "Diesel", "LPG", ELECTRIC_FUEL)

/** Haptik: 0 = Tick, 1 = Bestätigung, 2 = Ablehnung, 3 = langer Klick */
fun View.hap(kind: Int = 0) {
    val api30 = Build.VERSION.SDK_INT >= 30
    performHapticFeedback(
        when (kind) {
            1 -> if (api30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
            2 -> if (api30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
            3 -> HapticFeedbackConstants.LONG_PRESS
            else -> HapticFeedbackConstants.CLOCK_TICK
        }
    )
}

/** Textfeld, das beim Fokussieren in den sichtbaren Bereich scrollt (auch über der Tastatur). */
@Composable
fun Field(
    v: String,
    label: String,
    dec: Boolean = true,
    trailing: @Composable (() -> Unit)? = null,
    text: Boolean = false,
    last: Boolean = false,
    set: (String) -> Unit
) {
    val bring = remember { BringIntoViewRequester() }
    val sc = rememberCoroutineScope()
    OutlinedTextField(
        v,
        set,
        Modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bring)
            .onFocusEvent { if (it.isFocused) sc.launch { delay(350); bring.bringIntoView() } },
        label = { Text(label) },
        singleLine = true,
        trailingIcon = trailing,
        shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (text) KeyboardType.Text else if (dec) KeyboardType.Decimal else KeyboardType.Number,
            capitalization = if (text) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
            imeAction = if (last) ImeAction.Done else ImeAction.Next
        )
    )
}

/** Gemeinsamer DatePickerDialog mit sauberer Konvertierung zwischen lokaler Zeitzone und UTC. */
@Composable
fun AppDatePickerDialog(
    initialMillis: Long,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit
) {
    val localCal = Calendar.getInstance().apply { timeInMillis = initialMillis }
    val initUtc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(localCal.get(Calendar.YEAR), localCal.get(Calendar.MONTH), localCal.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
    val state = rememberDatePickerState(initialSelectedDateMillis = initUtc)

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton({
                state.selectedDateMillis?.let { utcMillis ->
                    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMillis }
                    val local = Calendar.getInstance().apply {
                        set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH))
                    }.timeInMillis
                    onConfirm(local)
                } ?: onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Abbrechen") } }
    ) {
        DatePicker(state)
    }
}
