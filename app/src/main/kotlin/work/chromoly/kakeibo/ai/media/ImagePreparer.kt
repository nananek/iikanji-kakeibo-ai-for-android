package work.chromoly.kakeibo.ai.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 送信前の画像づくり。長辺 2048px / JPEG 88% に落とす
 * (サーバーの上限は 10MB、AI 側のトークンも抑えられる)。
 */
object ImagePreparer {

    const val MAX_DIMENSION = 2048
    private const val QUALITY = 88

    data class Prepared(val bytes: ByteArray, val mime: String = "image/jpeg")

    suspend fun fromUri(context: Context, uri: Uri): Prepared = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalStateException("画像を読み込めませんでした。")
        }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_DIMENSION * 2) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: throw IllegalStateException("画像を読み込めませんでした。")

        val rotation = context.contentResolver.openInputStream(uri)?.use { stream ->
            runCatching { rotationOf(ExifInterface(stream)) }.getOrDefault(0)
        } ?: 0
        finish(bitmap, rotation)
    }

    suspend fun fromFile(path: String, cropAspect: Float? = null): Prepared = withContext(Dispatchers.IO) {
        val file = File(path)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_DIMENSION * 2) {
            sample *= 2
        }
        val bitmap = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw IllegalStateException("画像を読み込めませんでした。")
        val rotation = runCatching { rotationOf(ExifInterface(file)) }.getOrDefault(0)
        finish(bitmap, rotation, cropAspect)
    }

    /** フレームワークの ExifInterface で向きを読む (AndroidX 版は使わない)。 */
    private fun rotationOf(exif: ExifInterface): Int =
        when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }

    fun finish(source: Bitmap, rotationDegrees: Int, cropAspect: Float? = null): Prepared {
        require(source.width > 0 && source.height > 0) { "空の画像です。" }
        val matrix = Matrix()
        if (rotationDegrees != 0) matrix.postRotate(rotationDegrees.toFloat())

        val scale = MAX_DIMENSION.toFloat() / maxOf(source.width, source.height)
        if (scale < 1f) matrix.postScale(scale, scale)

        val oriented = if (matrix.isIdentity) {
            source
        } else {
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        }
        // 撮影画面のプレビューに見えている範囲だけを残す (下に隠れていた部分を落とす)。
        val bitmap = cropAspect?.let { centerCrop(oriented, it) } ?: oriented

        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, QUALITY, out)
        if (bitmap !== oriented) bitmap.recycle()
        if (oriented !== source) oriented.recycle()
        source.recycle()
        return Prepared(out.toByteArray())
    }

    /**
     * 中央を [aspect] (幅 ÷ 高さ) に切り出す。
     *
     * 撮影画面のプレビューは PreviewView が画面いっぱいに広がるので、撮れた写真には
     * プレビューでは見えていなかった外周が入る。そのままだと「思ってた構図より
     * 余白が多い写真」になり、撮り直しになる。見えていた矩形と同じ比率に切る。
     */
    private fun centerCrop(source: Bitmap, aspect: Float): Bitmap {
        if (aspect <= 0f) return source
        val width = source.width
        val height = source.height
        val current = width.toFloat() / height
        if (kotlin.math.abs(current - aspect) < 0.01f) return source
        return if (current > aspect) {
            val target = (height * aspect).toInt().coerceAtLeast(1)
            Bitmap.createBitmap(source, (width - target) / 2, 0, target, height)
        } else {
            val target = (width / aspect).toInt().coerceAtLeast(1)
            Bitmap.createBitmap(source, 0, (height - target) / 2, width, target)
        }
    }
}

/**
 * 撮影したレシートを端末の写真アルバムにも残す。
 *
 * MediaStore の DCIM/レシート に入れるので、Google フォトでは
 * 「レシート」アルバムとして見える (API 29+ は権限不要)。
 */
object ReceiptAlbum {

    const val FOLDER = "DCIM/レシート"

    fun save(context: Context, bytes: ByteArray): Uri? {
        val resolver = context.contentResolver
        val name = "レシート_" +
            SimpleDateFormat("yyyyMMdd_HHmmss", Locale.JAPAN).format(Date()) + ".jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, FOLDER)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: return null
        val written = runCatching {
            resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("openOutputStream failed")
        }.isSuccess
        if (!written) {
            resolver.delete(uri, null, null)
            return null
        }
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return uri
    }
}
