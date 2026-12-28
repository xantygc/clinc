package com.xantygc.gastos.data.receipt

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.xantygc.gastos.domain.TextLine
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** Fotos de los tickets y su texto. Todo ocurre en este móvil: las imágenes no se envían a ningún sitio. */
interface Receipts {
    /** Copia la foto a la carpeta privada de la app, todavía sin gasto. Devuelve `null` si no se puede abrir. */
    suspend fun import(photo: Uri): File?

    /** Texto de la foto, o una lista vacía si no se reconoce nada. */
    suspend fun read(photo: File): List<TextLine>

    fun find(expenseId: String): File?

    /** Asocia la foto importada con el gasto; con `null` se borra la que tuviera. */
    suspend fun attach(expenseId: String, photo: File?)
}

class LocalReceipts(private val context: Context) : Receipts {
    // filesDir no entra en copias de seguridad (allowBackup=false) ni lo ven otras apps.
    private val folder get() = File(context.filesDir, "receipts").apply { mkdirs() }

    override suspend fun import(photo: Uri): File? = withContext(Dispatchers.IO) {
        val file = File.createTempFile("ticket", ".jpg", context.cacheDir)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) compress(photo, file) else copy(photo, file)
            file
        } catch (_: IOException) {
            file.delete()
            null
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun compress(photo: Uri, file: File) {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, photo)) { decoder, info, _ ->
            val scale = minOf(1f, MAX_SIDE / maxOf(info.size.width, info.size.height))
            decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
    }

    private fun copy(photo: Uri, file: File) {
        val input = context.contentResolver.openInputStream(photo) ?: throw IOException("No se puede abrir la foto")
        input.use { file.outputStream().use(it::copyTo) }
    }

    override suspend fun read(photo: File): List<TextLine> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val image = withContext(Dispatchers.IO) { InputImage.fromFilePath(context, Uri.fromFile(photo)) }
            recognizer.process(image).await().textBlocks.flatMap { it.lines }.mapNotNull { line ->
                line.boundingBox?.let { TextLine(line.text, it.left, it.top, it.right, it.bottom) }
            }
        } catch (_: IOException) {
            emptyList()
        } catch (_: MlKitException) {
            emptyList()
        } finally {
            recognizer.close()
        }
    }

    override fun find(expenseId: String): File? = file(expenseId).takeIf { it.exists() }

    override suspend fun attach(expenseId: String, photo: File?): Unit = withContext(Dispatchers.IO) {
        if (photo == null) {
            file(expenseId).delete()
        } else if (photo != file(expenseId)) {
            photo.copyTo(file(expenseId), overwrite = true)
            photo.delete()
        }
    }

    private fun file(expenseId: String) = File(folder, "$expenseId.jpg")

    private companion object {
        /** Suficiente para leer un ticket largo sin guardar fotos de varios megas. */
        const val MAX_SIDE = 2400f
    }
}
