package com.fellipecorreia.carlog.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Arquivos anexados (fotos e PDFs), em `filesDir/attachments`. Foto é reduzida
 * e regravada como JPEG ao entrar; PDF é copiado como está. O original, na
 * câmera ou na galeria, nunca é alterado.
 */
class AttachmentStore(private val context: Context) {
    val dir: File get() = File(context.filesDir, DIR).apply { mkdirs() }

    fun file(name: String): File = File(dir, name)

    /** Arquivo temporário para a câmera escrever, e a Uri que se entrega a ela. */
    fun newCaptureTarget(): Pair<File, Uri> {
        val folder = File(context.cacheDir, CAPTURE_DIR).apply { mkdirs() }
        val file = File(folder, "captura-${System.currentTimeMillis()}.jpg")
        return file to uriFor(file)
    }

    /** Uri para abrir o anexo em outro app (leitor de PDF, galeria). */
    fun shareUri(name: String): Uri = uriFor(file(name))

    /** Copia uma foto ou um PDF para dentro do app. Devolve o nome do arquivo novo. */
    suspend fun import(uri: Uri): String = withContext(Dispatchers.IO) {
        if (context.contentResolver.getType(uri) == PDF_MIME) importPdf(uri) else importImage(uri)
    }

    private fun importPdf(uri: Uri): String {
        val name = "${UUID.randomUUID()}.pdf"
        val target = File(dir, name)
        val input = context.contentResolver.openInputStream(uri) ?: error("Não foi possível ler o arquivo.")
        input.use { source -> target.outputStream().use { source.copyTo(it) } }
        if (!target.inputStream().use { it.readNBytesCompat(4) }.contentEquals("%PDF".toByteArray())) {
            target.delete()
            error("O arquivo não é um PDF válido.")
        }
        return name
    }

    private fun importImage(uri: Uri): String {
        val bitmap = decode(uri)
        val name = "${UUID.randomUUID()}.jpg"
        val target = File(dir, name)
        try {
            target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        } catch (e: Exception) {
            target.delete()
            throw e
        } finally {
            bitmap.recycle()
        }
        return name
    }

    /** Imagem do anexo (a 1ª página, se for PDF) com o lado maior perto de [maxSide]. */
    suspend fun load(name: String, maxSide: Int): Bitmap? = withContext(Dispatchers.IO) {
        val file = file(name)
        if (!file.isFile) return@withContext null
        runCatching { if (isPdf(name)) renderPdfPage(file, maxSide) else decodeFile(file, maxSide) }.getOrNull()
    }

    /** Número de páginas de um PDF (1 para foto). */
    suspend fun pageCount(name: String): Int = withContext(Dispatchers.IO) {
        if (!isPdf(name)) return@withContext 1
        runCatching {
            ParcelFileDescriptor.open(file(name), ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { it.pageCount }
            }
        }.getOrDefault(0)
    }

    /** Uma página de PDF como imagem, para ver dentro do app. */
    suspend fun loadPage(name: String, page: Int, maxSide: Int): Bitmap? = withContext(Dispatchers.IO) {
        runCatching { renderPdfPage(file(name), maxSide, page) }.getOrNull()
    }

    fun delete(names: Collection<String>) {
        names.forEach { file(it).delete() }
    }

    /**
     * Apaga os arquivos que nenhum registro usa. Poupa os recentes, que podem
     * ser de um formulário ainda aberto, e limpa as capturas temporárias velhas.
     */
    suspend fun sweep(referenced: Set<String>) = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - GRACE_MILLIS
        dir.listFiles().orEmpty()
            .filter { it.name !in referenced && it.lastModified() < cutoff }
            .forEach { it.delete() }
        File(context.cacheDir, CAPTURE_DIR).listFiles().orEmpty()
            .filter { it.lastModified() < cutoff }
            .forEach { it.delete() }
    }

    /** Troca todos os anexos pelos de [source] (restauração de backup). */
    fun replaceAll(source: File) {
        dir.listFiles().orEmpty().forEach { it.delete() }
        source.listFiles().orEmpty().filter { it.isFile }.forEach { moveInto(it) }
    }

    /** Traz os arquivos de [source] que ainda não existem aqui (importação). */
    fun addAll(source: File, names: Collection<String>) {
        names.map { File(source, it) }.filter { it.isFile && !file(it.name).exists() }.forEach { moveInto(it) }
    }

    private fun moveInto(file: File) {
        val target = File(dir, file.name)
        if (!file.renameTo(target)) {
            file.copyTo(target, overwrite = true)
            file.delete()
        }
    }

    private fun uriFor(file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    private fun decode(uri: Uri): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // O ImageDecoder já aplica a rotação do EXIF.
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val width = info.size.width
                val height = info.size.height
                val scale = MAX_SIDE.toDouble() / max(width, height)
                if (scale < 1) decoder.setTargetSize((width * scale).roundToInt(), (height * scale).roundToInt())
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        // Android 8 não tem ImageDecoder; aqui a rotação do EXIF se perde.
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds, MAX_SIDE) }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("Não foi possível ler a imagem.")
    }

    private fun decodeFile(file: File, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds, maxSide) }
        return BitmapFactory.decodeFile(file.path, options)
    }

    private fun renderPdfPage(file: File, maxSide: Int, index: Int = 0): Bitmap? =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                if (index !in 0 until renderer.pageCount) return null
                renderer.openPage(index).use { page ->
                    val scale = maxSide.toDouble() / max(page.width, page.height)
                    val bitmap = Bitmap.createBitmap(
                        (page.width * scale).roundToInt().coerceAtLeast(1),
                        (page.height * scale).roundToInt().coerceAtLeast(1),
                        Bitmap.Config.ARGB_8888,
                    )
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }

    private fun sampleSize(bounds: BitmapFactory.Options, maxSide: Int): Int {
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        return sample
    }

    private fun java.io.InputStream.readNBytesCompat(count: Int): ByteArray {
        val buffer = ByteArray(count)
        var read = 0
        while (read < count) {
            val n = read(buffer, read, count - read)
            if (n < 0) break
            read += n
        }
        return buffer.copyOf(read)
    }

    companion object {
        const val PDF_MIME = "application/pdf"
        private const val DIR = "attachments"
        private const val CAPTURE_DIR = "camera"
        /** Nota fiscal ainda legível, com arquivo de algumas centenas de KB. */
        private const val MAX_SIDE = 2048
        private const val JPEG_QUALITY = 85
        private const val GRACE_MILLIS = 24L * 60 * 60 * 1000

        fun isPdf(name: String): Boolean = name.endsWith(".pdf", ignoreCase = true)
    }
}
