package com.example.myapplication.presentation.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.theme.Dimens
import androidx.compose.foundation.BorderStroke

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
    val border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
    val body: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.padding(Dimens.Medium), verticalArrangement = Arrangement.spacedBy(Dimens.Small), content = content)
    }
    if (onClick == null) {
        Card(modifier = modifier, shape = MaterialTheme.shapes.large, colors = colors, border = border, elevation = CardDefaults.cardElevation(1.dp), content = body)
    } else {
        Card(onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.large, colors = colors, border = border, elevation = CardDefaults.cardElevation(1.dp), content = body)
    }
}
