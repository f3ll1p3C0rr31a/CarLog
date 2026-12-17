package com.fellipecorreia.carlog.ui.components

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.fellipecorreia.carlog.CarLogApplication
import com.fellipecorreia.carlog.data.AttachmentDraft
import com.fellipecorreia.carlog.data.AttachmentStore
import java.io.File

@Composable
private fun attachmentStore(): AttachmentStore =
    (LocalContext.current.applicationContext as CarLogApplication).container.files

private fun kindLabel(fileName: String) = if (AttachmentStore.isPdf(fileName)) "PDF" else "Foto"

/**
 * Anexos de um registro: miniaturas e os botões para fotografar ou escolher
 * um arquivo (foto ou PDF). Tocar numa miniatura abre o anexo.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AttachmentSection(
    items: List<AttachmentDraft>,
    busy: Boolean,
    onAdd: (Uri) -> Unit,
    onOpen: (AttachmentDraft) -> Unit,
) {
    val store = attachmentStore()
    // O caminho sobrevive à recriação da tela: a câmera pode demorar.
    var capturePath by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val path = capturePath
        if (saved && path != null) onAdd(Uri.fromFile(File(path)))
        capturePath = null
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onAdd)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (items.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { item -> AttachmentThumbnail(item, onClick = { onOpen(item) }) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                enabled = !busy,
                onClick = {
                    val (file, uri) = store.newCaptureTarget()
                    capturePath = file.path
                    camera.launch(uri)
                },
            ) {
                Icon(Icons.Outlined.PhotoCamera, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Câmera")
            }
            OutlinedButton(
                enabled = !busy,
                onClick = { picker.launch(arrayOf("image/*", AttachmentStore.PDF_MIME)) },
            ) {
                Icon(Icons.Outlined.AttachFile, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Arquivo")
            }
            if (busy) CircularProgressIndicator(Modifier.size(24.dp))
        }
    }
}

@Composable
fun AttachmentThumbnail(item: AttachmentDraft, onClick: () -> Unit) {
    val store = attachmentStore()
    val bitmap by produceState<ImageBitmap?>(null, item.fileName) {
        value = store.load(item.fileName, 320)?.asImageBitmap()
    }
    val label = item.title ?: kindLabel(item.fileName)
    Column(Modifier.width(96.dp)) {
        Box(
            Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClickLabel = "Abrir", onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            val image = bitmap
            if (image != null) {
                // Recorta a partir do topo: em nota e recibo, o cabeçalho é o que identifica.
                Image(
                    image,
                    contentDescription = label,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(Icons.Outlined.Description, contentDescription = label)
            }
            if (AttachmentStore.isPdf(item.fileName)) {
                Text(
                    "PDF",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp),
                )
            }
        }
        if (item.title != null) {
            Text(
                item.title,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Tela cheia: foto com zoom (pinça ou dois toques), PDF página a página. */
@Composable
fun AttachmentViewer(item: AttachmentDraft, onDismiss: () -> Unit, onDelete: (() -> Unit)?) {
    val store = attachmentStore()
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color.Black) {
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, contentDescription = "Fechar", tint = Color.White)
                    }
                    Text(
                        item.title ?: kindLabel(item.fileName),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = {
                        val mime = if (AttachmentStore.isPdf(item.fileName)) AttachmentStore.PDF_MIME else "image/jpeg"
                        val intent = Intent(Intent.ACTION_VIEW)
                            .setDataAndType(store.shareUri(item.fileName), mime)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        try {
                            context.startActivity(intent)
                        } catch (e: ActivityNotFoundException) {
                            Toast.makeText(context, "Nenhum app para abrir este arquivo.", Toast.LENGTH_SHORT).show()
                        }
                    }) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = "Abrir em outro app", tint = Color.White)
                    }
                    if (onDelete != null) {
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Remover anexo", tint = Color.White)
                        }
                    }
                }
                if (AttachmentStore.isPdf(item.fileName)) PdfPages(item.fileName) else ZoomableImage(item.fileName)
            }
        }
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = "Remover anexo?",
            text = "O arquivo sai deste registro.",
            confirmLabel = "Remover",
            onConfirm = {
                confirmDelete = false
                onDelete?.invoke()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun ZoomableImage(fileName: String) {
    val store = attachmentStore()
    val bitmap by produceState<ImageBitmap?>(null, fileName) {
        value = store.load(fileName, 2048)?.asImageBitmap()
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 6f)
                    offset = if (scale == 1f) Offset.Zero else offset + pan
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) {
                        scale = 1f
                        offset = Offset.Zero
                    } else {
                        scale = 2.5f
                    }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image == null) {
            CircularProgressIndicator()
        } else {
            Image(
                image,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
            )
        }
    }
}

@Composable
private fun PdfPages(fileName: String) {
    val store = attachmentStore()
    val pages by produceState(-1, fileName) { value = store.pageCount(fileName) }
    when {
        pages < 0 -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        pages == 0 -> Text("Não foi possível abrir o PDF.", color = Color.White, modifier = Modifier.padding(16.dp))
        else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(pages) { index ->
                val page by produceState<ImageBitmap?>(null, fileName, index) {
                    value = store.loadPage(fileName, index, 2000)?.asImageBitmap()
                }
                val image = page
                if (image == null) {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    Image(
                        image,
                        contentDescription = "Página ${index + 1} de $pages",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
