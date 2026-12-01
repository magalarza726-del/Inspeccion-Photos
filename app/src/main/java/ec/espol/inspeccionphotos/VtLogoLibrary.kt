package ec.espol.inspeccionphotos

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.util.UUID

/**
 * Biblioteca privada y persistente de logos del usuario.
 * Los informes almacenan IDs estables, nunca URIs temporales.
 */
internal object VtLogoLibrary {
    private fun folder(context: Context): File =
        File(context.filesDir, "vt_logos").apply { mkdirs() }

    fun all(context: Context): List<File> =
        folder(context).listFiles()?.filter { it.isFile && it.extension == "jpg" }
            ?.sortedByDescending { it.lastModified() }.orEmpty()

    fun resolve(context: Context, id: String): File? {
        if (!id.matches(Regex("[A-Za-z0-9_.-]+")) || id.contains("..")) return null
        return File(folder(context), id).takeIf { it.isFile && it.canonicalFile.parentFile == folder(context).canonicalFile }
    }

    fun title(id: String): String = id.substringAfter("__", id).removeSuffix(".jpg").replace('_', ' ')

    /** Se almacena JPEG para que la misma imagen funcione en PDF y XLSX. */
    fun import(context: Context, uri: Uri): String {
        val source = context.contentResolver.openInputStream(uri)
            ?: error("No se pudo abrir el logo")
        val bytes = source.use { stream ->
            // Limitar lectura y tamaño para evitar imágenes enormes o dañadas.
            val buffer = java.io.ByteArrayOutputStream()
            val data = ByteArray(8192)
            while (true) {
                val read = stream.read(data)
                if (read < 0) break
                if (buffer.size() + read > 12 * 1024 * 1024) error("El logo supera 12 MB")
                buffer.write(data, 0, read)
            }
            buffer.toByteArray()
        }
        val probe = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, probe)
        require(probe.outWidth > 0 && probe.outHeight > 0) { "Selecciona un logo PNG, JPG o WEBP válido" }
        val longest = maxOf(probe.outWidth, probe.outHeight)
        val options = BitmapFactory.Options().apply {
            inSampleSize = (longest / 1200).coerceAtLeast(1)
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?: error("No fue posible procesar el logo")
        val title = runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull().orEmpty().substringBeforeLast('.')
            .replace(Regex("[^A-Za-z0-9_-]"), "_").take(44).ifBlank { "logo" }
        val id = UUID.randomUUID().toString() + "__" + title + ".jpg"
        val target = File(folder(context), id)
        try {
            target.outputStream().use { output ->
                check(decoded.compress(android.graphics.Bitmap.CompressFormat.JPEG, 93, output)) {
                    "No se pudo guardar el logo"
                }
            }
        } finally { decoded.recycle() }
        return id
    }
}
