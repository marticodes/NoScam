package com.example.noscam.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Large touch target (72dp tall) with large text, for older users. */
@Composable
fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    secondary: Boolean = false,
) {
    val buttonModifier = modifier
        .fillMaxWidth()
        .heightIn(min = 72.dp)
    val label: @Composable () -> Unit = {
        Text(text = text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
    }
    if (secondary) {
        OutlinedButton(onClick = onClick, enabled = enabled, modifier = buttonModifier) { label() }
    } else {
        Button(onClick = onClick, enabled = enabled, modifier = buttonModifier) { label() }
    }
}
