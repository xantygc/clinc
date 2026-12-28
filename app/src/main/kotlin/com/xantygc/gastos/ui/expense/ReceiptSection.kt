package com.xantygc.gastos.ui.expense

import android.app.Activity
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.xantygc.gastos.R
import com.xantygc.gastos.domain.Ticket
import com.xantygc.gastos.ui.common.ErrorText
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Botón para escanear, foto guardada y aviso de lo que hay que revisar. */
@Composable
fun ReceiptSection(receipt: ReceiptState, scanOnOpen: Boolean, onPhoto: (Uri) -> Unit, onRemove: () -> Unit) {
    val scan = rememberTicketScanner(onPhoto)
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (scanOnOpen && !opened) {
            opened = true
            scan()
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        receipt.photo?.let { ReceiptPhoto(it) }
        Column {
            OutlinedButton(scan, enabled = !receipt.reading) {
                Icon(painterResource(R.drawable.ic_camera), contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(if (receipt.photo == null) R.string.scan_ticket else R.string.scan_again))
            }
            if (receipt.photo != null) TextButton(onRemove) { Text(stringResource(R.string.remove_photo)) }
        }
    }
    if (receipt.reading) {
        Text(stringResource(R.string.reading_ticket))
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    if (receipt.failed) ErrorText(stringResource(R.string.photo_failed))
    receipt.ticket?.let { Text(it.advice(), color = MaterialTheme.colorScheme.tertiary) }
}

/** Dice qué campos no se han podido leer, para que no pasen por buenos los que ya había. */
@Composable
private fun Ticket.advice(): String {
    if (this == Ticket()) return stringResource(R.string.ticket_unreadable)
    val doubtful = listOfNotNull(
        stringResource(R.string.ticket_amount).takeIf { !amountIsSure },
        stringResource(R.string.ticket_date).takeIf { date == null },
        stringResource(R.string.ticket_merchant).takeIf { merchant == null },
    )
    return if (doubtful.isEmpty()) {
        stringResource(R.string.ticket_read)
    } else {
        stringResource(R.string.ticket_check, doubtful.joinToString())
    }
}

@Composable
private fun ReceiptPhoto(file: File) {
    var enlarged by rememberSaveable { mutableStateOf(false) }
    val image by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path)?.asImageBitmap() }
    }
    val bitmap = image ?: return
    val description = stringResource(R.string.ticket_photo)
    Image(
        bitmap,
        contentDescription = description,
        modifier = Modifier.size(96.dp).clickable { enlarged = true },
        contentScale = ContentScale.Crop,
    )
    if (enlarged) {
        Dialog({ enlarged = false }) {
            Image(
                bitmap,
                contentDescription = description,
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).clickable { enlarged = false },
                contentScale = ContentScale.FillWidth,
            )
        }
    }
}

/**
 * Abre el escáner de documentos de Google, que recorta y endereza y también deja elegir una foto de
 * la galería. En los móviles que no lo admiten (sin servicios de Google o con poca memoria) se pasa
 * directamente a la galería.
 */
@Composable
private fun rememberTicketScanner(onPhoto: (Uri) -> Unit): () -> Unit {
    val activity = LocalActivity.current
    val gallery = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let(onPhoto) }
    val scanner = rememberLauncherForActivityResult(StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            GmsDocumentScanningResult.fromActivityResultIntent(result.data)?.pages?.firstOrNull()?.let { onPhoto(it.imageUri) }
        }
    }
    return scan@{
        val options = GmsDocumentScannerOptions.Builder()
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_BASE)
            .setGalleryImportAllowed(true)
            .setPageLimit(1)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .build()
        GmsDocumentScanning.getClient(options).getStartScanIntent(activity ?: return@scan)
            .addOnSuccessListener { scanner.launch(IntentSenderRequest.Builder(it).build()) }
            .addOnFailureListener {
                Log.w("TicketScanner", "Escáner no disponible: se usa la galería", it)
                gallery.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
            }
    }
}
