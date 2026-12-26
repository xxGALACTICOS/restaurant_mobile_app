package com.example.myapplication.presentation.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*

@Composable
internal fun CancelBookingDialog(summary: String, clinic: Boolean, dismiss: () -> Unit, confirm: (String) -> Unit) {
    var reason by remember(summary) { mutableStateOf("") }
    AlertDialog(onDismissRequest = dismiss, title = { Text("إلغاء الحجز") },
        text = {
            Column {
                Text(summary)
                OutlinedTextField(value = reason, onValueChange = { if (it.length <= 300) reason = it },
                    label = { Text(if (clinic) "سبب الإلغاء (مطلوب)" else "سبب الإلغاء (اختياري)") },
                    supportingText = { Text(if (clinic) "السبب هيظهر للمريض" else "السبب هيظهر للعيادة") },
                    maxLines = 4)
            }
        },
        confirmButton = {
            TextButton(enabled = !clinic || reason.isNotBlank(), onClick = { confirm(reason.trim()); dismiss() }) {
                Text("تأكيد الإلغاء", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("رجوع") } })
}
