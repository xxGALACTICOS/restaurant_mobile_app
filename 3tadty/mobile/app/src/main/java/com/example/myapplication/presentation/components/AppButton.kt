package com.example.myapplication.presentation.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.theme.Dimens

@Composable
fun AppButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, outlined: Boolean = false) {
    val buttonModifier = modifier.defaultMinSize(minHeight = 48.dp)
    if (outlined) {
        OutlinedButton(onClick = onClick, modifier = buttonModifier, enabled = enabled, shape = MaterialTheme.shapes.medium) {
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    } else {
        Button(onClick = onClick, modifier = buttonModifier, enabled = enabled, shape = MaterialTheme.shapes.medium) {
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}
