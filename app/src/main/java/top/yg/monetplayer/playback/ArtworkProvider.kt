package top.yg.monetplayer.playback

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/**
 * 给系统媒体通知 / 灵动岛提供专辑封面。
 *
 * 本地歌曲的封面在音频文件里，系统读不到；这里按需抽出来落到 cacheDir，
 * 再用 content:// 交给 Media3 的 BitmapLoader。只在本应用内可见（exported=false）。
 */
class ArtworkProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = "image/*"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val ctx = context ?: return null
        val src = uri.getQueryParameter("src") ?: throw FileNotFoundException("缺少封面来源")
        val out = File(ctx.cacheDir, "artwork_${src.hashCode()}.img")
        if (!out.isFile || out.length() <= 0L) {
            val bytes = extract(ctx, src) ?: throw FileNotFoundException("没有内嵌封面")
            runCatching { out.writeBytes(bytes) }
        }
        return ParcelFileDescriptor.open(out, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun extract(ctx: Context, src: String): ByteArray? {
        val retriever = MediaMetadataRetriever()
        return runCatching {
            if (src.startsWith("content://")) {
                retriever.setDataSource(ctx, Uri.parse(src))
            } else {
                retriever.setDataSource(src)
            }
            retriever.embeddedPicture
        }.getOrNull().also { runCatching { retriever.close() } }
    }

    companion object {
        fun uri(context: Context, source: String): Uri = Uri.Builder()
            .scheme("content")
            .authority("${context.packageName}.artwork")
            .path("cover")
            .appendQueryParameter("src", source)
            .build()
    }
}
