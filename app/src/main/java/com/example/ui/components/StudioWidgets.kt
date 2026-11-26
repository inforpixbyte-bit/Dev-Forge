package com.example.ui.components

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.model.SystemDiagramModel
import com.example.ui.theme.MonoFontFamily

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LiveHtmlPreviewPane(
    htmlContent: String,
    modifier: Modifier = Modifier
) {
    AndroidView(
        factory = { context ->
            WebView(context).apply {
                webViewClient = WebViewClient()
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
            }
        },
        update = { webView ->
            webView.loadDataWithBaseURL(
                "https://devforge.local/",
                htmlContent,
                "text/html",
                "UTF-8",
                null
            )
        },
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
    )
}

@Composable
fun SystemDiagramCanvas(
    diagram: SystemDiagramModel,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val surfaceHigh = MaterialTheme.colorScheme.surfaceContainerHigh
    val outline = MaterialTheme.colorScheme.outline
    val textPrimary = MaterialTheme.colorScheme.onSurface
    val textMuted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(diagram.title, style = MaterialTheme.typography.titleMedium)
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text = "${diagram.nodes.size} nodes • ${diagram.edges.size} links",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        if (diagram.nodes.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "Tap Generate Docs & Diagram to synthesize a visual system topology.",
                    style = MaterialTheme.typography.bodySmall,
                    color = textMuted
                )
            }
        } else {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(270.dp)
            ) {
                val nodes = diagram.nodes
                val cols = 2
                val rows = (nodes.size + 1) / cols
                val padX = 18f
                val padY = 16f
                val gapX = 28f
                val gapY = 26f
                val cardW = (size.width - padX * 2 - gapX) / cols
                val cardH = ((size.height - padY * 2 - gapY * (rows - 1).coerceAtLeast(1)) / rows.coerceAtLeast(1))
                    .coerceIn(58f, 92f)

                val nodeCenters = mutableMapOf<String, Offset>()
                val nodeRects = mutableMapOf<String, Pair<Offset, Size>>()

                nodes.forEachIndexed { index, node ->
                    val col = index % cols
                    val row = index / cols
                    val x = padX + col * (cardW + gapX)
                    val y = padY + row * (cardH + gapY)
                    val topLeft = Offset(x, y)
                    val rectSize = Size(cardW, cardH)
                    nodeRects[node.id] = topLeft to rectSize
                    nodeCenters[node.id] = Offset(x + cardW / 2f, y + cardH / 2f)
                }

                // Draw edges first
                diagram.edges.forEach { edge ->
                    val start = nodeCenters[edge.fromId]
                    val end = nodeCenters[edge.toId]
                    if (start != null && end != null) {
                        val mid = Offset((start.x + end.x) / 2f, (start.y + end.y) / 2f)
                        val path = Path().apply {
                            moveTo(start.x, start.y)
                            quadraticTo(start.x, end.y, end.x, end.y)
                        }
                        drawPath(
                            path = path,
                            color = primary.copy(alpha = 0.55f),
                            style = Stroke(width = 3f, cap = StrokeCap.Round)
                        )
                        drawCircle(color = secondary, radius = 5f, center = end)
                        drawCompactLabel(
                            measurer = textMeasurer,
                            text = edge.protocol,
                            center = mid,
                            color = secondary
                        )
                    }
                }

                // Draw node cards
                nodes.forEach { node ->
                    val (topLeft, rectSize) = nodeRects[node.id] ?: return@forEach
                    val accent = when (node.layer.uppercase()) {
                        "SECURITY" -> secondary
                        "DATA" -> tertiary
                        "EDGE" -> Color(0xFFF59E0B)
                        else -> primary
                    }
                    drawRoundRect(
                        color = surfaceHigh,
                        topLeft = topLeft,
                        size = rectSize,
                        cornerRadius = CornerRadius(14f, 14f)
                    )
                    drawRoundRect(
                        color = accent.copy(alpha = 0.75f),
                        topLeft = topLeft,
                        size = rectSize,
                        cornerRadius = CornerRadius(14f, 14f),
                        style = Stroke(width = 2f)
                    )
                    drawRoundRect(
                        color = accent,
                        topLeft = Offset(topLeft.x + 10f, topLeft.y + 10f),
                        size = Size(8f, rectSize.height - 20f),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                    val titleResult = textMeasurer.measure(
                        text = node.label.take(20),
                        style = TextStyle(
                            color = textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                    val subResult = textMeasurer.measure(
                        text = "${node.layer} · ${node.subtitle}".take(24),
                        style = TextStyle(
                            color = textMuted,
                            fontSize = 9.sp,
                            fontFamily = MonoFontFamily
                        )
                    )
                    drawText(
                        textLayoutResult = titleResult,
                        topLeft = Offset(topLeft.x + 26f, topLeft.y + 12f)
                    )
                    drawText(
                        textLayoutResult = subResult,
                        topLeft = Offset(topLeft.x + 26f, topLeft.y + 34f)
                    )
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCompactLabel(
    measurer: TextMeasurer,
    text: String,
    center: Offset,
    color: Color
) {
    val result = measurer.measure(
        text = text.take(12),
        style = TextStyle(
            color = color,
            fontSize = 9.sp,
            fontFamily = MonoFontFamily,
            fontWeight = FontWeight.Medium
        )
    )
    drawText(
        textLayoutResult = result,
        topLeft = Offset(center.x - result.size.width / 2f, center.y - result.size.height / 2f)
    )
}

@Composable
fun NewProjectDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var stack by remember { mutableStateOf("Kotlin + PWA") }
    var desc by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Cloud Workspace Project") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Project Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = stack,
                    onValueChange = { stack = it },
                    label = { Text("Tech Stack") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("Description") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(name, stack, desc) },
                enabled = name.isNotBlank()
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun E2eeVaultDialog(
    storedCiphertext: String?,
    decryptedPreview: String,
    onSealSecret: (String) -> Unit,
    onUnsealSecret: () -> Unit,
    onDismiss: () -> Unit
) {
    var secretInput by remember { mutableStateOf(decryptedPreview) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(8.dp))
                Text("AES-256-GCM E2EE Vault")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Secrets are encrypted on-device inside AndroidKeyStore before syncing ciphertext to Firestore.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!storedCiphertext.isNullOrBlank()) {
                    Text(
                        text = "Synced Ciphertext: ${storedCiphertext.take(44)}...",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                OutlinedTextField(
                    value = secretInput,
                    onValueChange = { secretInput = it },
                    label = { Text("API Token / Env Secrets") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!storedCiphertext.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = onUnsealSecret,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Decrypt Stored Ciphertext")
                    }
                }
                if (decryptedPreview.isNotBlank()) {
                    Text(
                        text = "Decrypted: $decryptedPreview",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSealSecret(secretInput) },
                enabled = secretInput.isNotBlank()
            ) {
                Text("Encrypt & Sync")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
