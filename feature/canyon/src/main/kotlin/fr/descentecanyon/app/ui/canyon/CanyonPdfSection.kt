package fr.descentecanyon.app.ui.canyon

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import fr.descentecanyon.app.core.ui.R
import fr.descentecanyon.app.domain.model.CanyonPdf
import fr.descentecanyon.app.ui.common.asString
import fr.descentecanyon.app.ui.design.DcColors
import fr.descentecanyon.app.ui.design.LocalDcColors
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun CanyonPdfSection(modifier: Modifier = Modifier, viewModel: CanyonPdfViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val colors = LocalDcColors.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var isExpanded by rememberSaveable { mutableStateOf(true) }
    var pdfToDelete by remember { mutableStateOf<CanyonPdf?>(null) }
    var fullscreenDoc by remember { mutableStateOf<CanyonPdf?>(null) }

    val messageText = uiState.message?.asString()
    LaunchedEffect(messageText) {
        if (messageText != null) {
            Toast.makeText(context, messageText, Toast.LENGTH_SHORT).show()
            viewModel.consumeMessage()
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val fileDetails = getFileDetails(context, uri) ?: return@rememberLauncherForActivityResult
        viewModel.upload(
            fileUriString = uri.toString(),
            fileName = fileDetails.first,
            fileSize = fileDetails.second,
        )
    }

    pdfToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!uiState.isDeleting) pdfToDelete = null },
            title = { Text(stringResource(R.string.pdf_delete_confirm_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.pdf_delete_confirm_message, target.fileName)) },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.delete(target) {
                            pdfToDelete = null
                        }
                    },
                    enabled = !uiState.isDeleting,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    if (uiState.isDeleting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = MaterialTheme.colorScheme.onError,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(stringResource(R.string.pdf_delete))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { pdfToDelete = null }, enabled = !uiState.isDeleting) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    fullscreenDoc?.let { doc ->
        val localFile = doc.localPath?.let(::File)?.takeIf { it.exists() }
        if (localFile != null) {
            InAppDocumentViewerDialog(
                file = localFile,
                fileName = doc.fileName,
                mimeType = doc.mimeType,
                onDismiss = { fullscreenDoc = null },
                onOpenExternal = { viewModel.openExternal(doc) },
            )
        } else {
            fullscreenDoc = null
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceBase,
        border = BorderStroke(1.dp, colors.borderSubtle),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isExpanded = !isExpanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f, fill = false),
                ) {
                    Icon(
                        imageVector = Icons.Default.PictureAsPdf,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        text = stringResource(R.string.pdf_community_documents),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (uiState.documents.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                        ) {
                            Text(
                                text = uiState.documents.size.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { viewModel.sync() },
                        enabled = !uiState.isSyncing && !uiState.isUploading,
                    ) {
                        if (uiState.isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.pdf_sync),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    IconButton(
                        onClick = { filePickerLauncher.launch(arrayOf("*/*")) },
                        enabled = !uiState.isUploading && !uiState.isSyncing,
                    ) {
                        if (uiState.isUploading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = stringResource(R.string.pdf_add_button),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    IconButton(onClick = { isExpanded = !isExpanded }) {
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = colors.textSecondary,
                        )
                    }
                }
            }

            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (uiState.documents.isEmpty()) {
                        Text(
                            text = stringResource(R.string.pdf_no_documents),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    } else {
                        uiState.documents.forEach { pdf ->
                            val isMyUpload = !pdf.uploaderId.isNullOrBlank() && pdf.uploaderId == uiState.currentInstallationId
                            PdfItemRow(
                                pdf = pdf,
                                isMyUpload = isMyUpload,
                                isDownloading = pdf.serverPdfId in uiState.downloadingIds,
                                onOpenExternal = { viewModel.openExternal(pdf) },
                                onDownloadClick = { viewModel.download(pdf) },
                                onFullscreenClick = { fullscreenDoc = pdf },
                                onDeleteClick = { pdfToDelete = pdf },
                                colors = colors,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfItemRow(
    pdf: CanyonPdf,
    isMyUpload: Boolean,
    isDownloading: Boolean,
    onOpenExternal: () -> Unit,
    onDownloadClick: () -> Unit,
    onFullscreenClick: () -> Unit,
    onDeleteClick: () -> Unit,
    colors: DcColors,
) {
    var isItemExpanded by remember { mutableStateOf(false) }
    val sizeText = formatFileSize(pdf.fileSize)
    val dateStr = remember(pdf.uploadedAt) {
        SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(pdf.uploadedAt))
    }
    val isImage = pdf.mimeType.startsWith("image/")
    val isPdf = pdf.mimeType == "application/pdf" || pdf.fileName.endsWith(".pdf", ignoreCase = true)
    val isGpx = pdf.mimeType.contains("gpx") || pdf.fileName.endsWith(".gpx", ignoreCase = true)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { isItemExpanded = !isItemExpanded },
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceRaised,
        border = BorderStroke(0.5.dp, colors.borderSubtle),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        val icon = when {
                            isImage -> Icons.Default.Image
                            isGpx -> Icons.Default.Map
                            isPdf -> Icons.Default.PictureAsPdf
                            else -> Icons.AutoMirrored.Filled.InsertDriveFile
                        }
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pdf.fileName,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )

                        Text(
                            text = "$sizeText • $dateStr",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(top = 2.dp),
                        )

                        Text(
                            text = if (pdf.isDownloaded) {
                                stringResource(R.string.pdf_downloaded_tag)
                            } else {
                                stringResource(R.string.pdf_online_tag)
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                            color = if (pdf.isDownloaded) MaterialTheme.colorScheme.primary else colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isMyUpload) {
                        IconButton(onClick = onDeleteClick) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = stringResource(R.string.pdf_delete),
                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                            )
                        }
                    }

                    if (isDownloading) {
                        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                    } else if (pdf.isDownloaded) {
                        IconButton(onClick = onOpenExternal) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = stringResource(R.string.pdf_open),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else {
                        IconButton(onClick = onDownloadClick) {
                            Icon(
                                imageVector = Icons.Default.Download,
                                contentDescription = stringResource(R.string.pdf_download),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    IconButton(onClick = { isItemExpanded = !isItemExpanded }) {
                        Icon(
                            imageVector = if (isItemExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = colors.textSecondary,
                        )
                    }
                }
            }

            AnimatedVisibility(visible = isItemExpanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val localFile = pdf.localPath?.let(::File)?.takeIf { pdf.isDownloaded && it.exists() }
                    if (localFile == null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                                .height(120.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surfaceBase),
                            contentAlignment = Alignment.Center,
                        ) {
                            Button(onClick = onDownloadClick, enabled = !isDownloading) {
                                Icon(Icons.Default.Download, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.pdf_download_to_preview))
                            }
                        }
                    } else if (isImage) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
                                .background(colors.surfaceBase),
                            contentAlignment = Alignment.Center,
                        ) {
                            AsyncImage(
                                model = Uri.fromFile(localFile),
                                contentDescription = pdf.fileName,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 650.dp)
                                    .clickable(onClick = onFullscreenClick),
                                contentScale = ContentScale.FillWidth,
                            )
                            IconButton(
                                onClick = onFullscreenClick,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Fullscreen,
                                    contentDescription = stringResource(R.string.pdf_fullscreen),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    } else if (isPdf) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(550.dp)
                                .clip(RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp))
                                .background(colors.surfaceBase),
                        ) {
                            PdfViewer(file = localFile)
                            IconButton(
                                onClick = onFullscreenClick,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Fullscreen,
                                    contentDescription = stringResource(R.string.pdf_fullscreen),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surfaceBase)
                                .padding(12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.pdf_open_external_hint),
                                    color = colors.textSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Button(onClick = onOpenExternal) {
                                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.pdf_open))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatFileSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}

private fun getFileDetails(context: Context, uri: Uri): Pair<String, Long>? = try {
    var name = "document"
    var size = 0L

    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)

        if (cursor.moveToFirst()) {
            if (nameIndex != -1) {
                cursor.getString(nameIndex)?.takeIf { it.isNotBlank() }?.let { name = it }
            }
            if (sizeIndex != -1 && !cursor.isNull(sizeIndex)) {
                size = cursor.getLong(sizeIndex)
            }
        }
    }
    Pair(name, size)
} catch (_: Exception) {
    null
}
