package dev.ronova.notus.link.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import dev.ronova.notus.link.data.Attachment
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

sealed interface AttachResult {
    data class Ok(val att: Attachment) : AttachResult
    data object TooBig : AttachResult
    data object NotText : AttachResult
}

private const val MAX_TEXT_BYTES = 300 * 1024

private fun displayName(context: Context, uri: Uri): String {
    try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0) ?: "file"
        }
    } catch (e: Exception) {
        // fall through
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
}

/** Images are shrunk to what the model on the PC can use (Notus tells the size) and sent as JPEG; text files are read as text. */
fun readAttachment(context: Context, uri: Uri, imageSide: Int): AttachResult {
    val cr = context.contentResolver
    val mime = cr.getType(uri) ?: ""
    val name = displayName(context, uri)
    try {
        if (mime.startsWith("image/")) {
            val data = decodeImage(context, uri, imageSide) ?: return AttachResult.NotText
            return AttachResult.Ok(Attachment(name, "image", data))
        }
        val buf = ByteArrayOutputStream()
        val stream = cr.openInputStream(uri) ?: return AttachResult.NotText
        stream.use { s ->
            val tmp = ByteArray(8192)
            var total = 0
            while (true) {
                val n = s.read(tmp)
                if (n < 0) break
                total += n
                if (total > MAX_TEXT_BYTES) return AttachResult.TooBig
                buf.write(tmp, 0, n)
            }
        }
        val bytes = buf.toByteArray()
        val utf16 = bytes.size >= 2 && ((bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) || (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()))
        if (!utf16 && bytes.take(4096).any { it == 0.toByte() }) return AttachResult.NotText
        var text = if (utf16) String(bytes, Charsets.UTF_16) else String(bytes, Charsets.UTF_8)
        if (!utf16 && text.contains('\uFFFD')) text = String(bytes, charset("windows-1251"))
        return AttachResult.Ok(Attachment(name, "text", text))
    } catch (e: Exception) {
        return AttachResult.NotText
    }
}

private fun exifRotation(context: Context, uri: Uri): Int = try {
    context.contentResolver.openInputStream(uri)?.use { s ->
        when (ExifInterface(s).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } ?: 0
} catch (e: Exception) {
    0
}

private fun decodeImage(context: Context, uri: Uri, imageSide: Int): String? {
    val cr = context.contentResolver
    val side = imageSide.coerceIn(336, 1344)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= side) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    var bmp: Bitmap = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
    val longest = max(bmp.width, bmp.height)
    if (longest > side) {
        val k = side.toFloat() / longest
        bmp = Bitmap.createScaledBitmap(bmp, (bmp.width * k).roundToInt().coerceAtLeast(1), (bmp.height * k).roundToInt().coerceAtLeast(1), true)
    }
    val rot = exifRotation(context, uri)
    if (rot != 0) {
        bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rot.toFloat()) }, true)
    }
    val out = ByteArrayOutputStream()
    bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
    return "data:image/jpeg;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
}
