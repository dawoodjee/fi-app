package com.fi.app.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Multi-page review dialog: reorder, remove, add another page, stitch vertically into 1 doc, or save separately.
 */
@Composable
fun MultiPageReviewDialog(
    initialPages: List<ByteArray>,
    onAddPage: () -> Unit,
    onStitch: (List<ByteArray>) -> Unit,
    onSaveSeparately: (List<ByteArray>) -> Unit,
    onDismiss: () -> Unit
) {
    val pages = remember(initialPages) { mutableStateListOf<ByteArray>().apply { addAll(initialPages) } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${pages.size} Pages", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(pages) { idx, bytes ->
                        val thumb = remember(bytes) {
                            runCatching {
                                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
                            }.getOrNull()
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(FiPalette.subtleFill())
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("${idx + 1}", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(8.dp))
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb,
                                    contentDescription = "Page ${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(width = 44.dp, height = 58.dp).clip(RoundedCornerShape(6.dp))
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Page ${idx + 1}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                Text("${bytes.size / 1024} KB", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(
                                onClick = {
                                    if (idx > 0) {
                                        val item = pages.removeAt(idx)
                                        pages.add(idx - 1, item)
                                    }
                                },
                                enabled = idx > 0,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Outlined.ArrowUpward, "Move up", modifier = Modifier.size(16.dp))
                            }
                            IconButton(
                                onClick = {
                                    if (idx < pages.lastIndex) {
                                        val item = pages.removeAt(idx)
                                        pages.add(idx + 1, item)
                                    }
                                },
                                enabled = idx < pages.lastIndex,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Outlined.ArrowDownward, "Move down", modifier = Modifier.size(16.dp))
                            }
                            IconButton(
                                onClick = { if (pages.size > 1) pages.removeAt(idx) },
                                enabled = pages.size > 1,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, "Remove", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
                OutlinedButton(onClick = onAddPage, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Page")
                }
                Button(onClick = { onStitch(pages.toList()) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Stitch as 1 Document")
                }
                OutlinedButton(onClick = { onSaveSeparately(pages.toList()) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Save Separately (${pages.size})")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
