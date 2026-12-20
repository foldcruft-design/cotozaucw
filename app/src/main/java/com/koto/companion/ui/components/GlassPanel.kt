package com.koto.companion.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.koto.companion.domain.model.PendingConfirmation
import com.koto.companion.ui.theme.LocalKotoGlass

@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    strong: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val glass = LocalKotoGlass.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(cornerRadius),
        color = if (strong) glass.glassSurfaceStrong else glass.glassSurface,
        border = BorderStroke(1.dp, glass.glassBorder),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun KotoBackdrop(content: @Composable () -> Unit) {
    val glass = LocalKotoGlass.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(glass.backgroundStart, glass.backgroundEnd)
                )
            ),
        color = Color.Transparent
    ) {
        content()
    }
}

@Composable
fun ConfirmationSheetDialog(
    pending: PendingConfirmation,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val glass = LocalKotoGlass.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = glass.glassSurfaceStrong,
        title = { Text(pending.title, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(pending.kind.label, style = MaterialTheme.typography.labelMedium, color = glass.textSecondary)
                Text(pending.description, style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = glass.danger, contentColor = Color.White)
            ) {
                Text("Подтвердить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Отмена")
            }
        }
    )
}

@Composable
fun ExportJsonDialog(
    jsonText: String,
    onDismiss: () -> Unit,
    onShare: (String) -> Unit
) {
    val glass = LocalKotoGlass.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = glass.glassSurfaceStrong,
        title = { Text("Экспорт памяти Koto", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 300.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    jsonText,
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.textSecondary
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onShare(jsonText) }) {
                    Text("Поделиться")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Закрыть")
            }
        }
    )
}
