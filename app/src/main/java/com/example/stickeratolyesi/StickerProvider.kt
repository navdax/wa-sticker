package com.example.stickeratolyesi
import android.content.*
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File

class StickerProvider : ContentProvider() {
    private val m = UriMatcher(UriMatcher.NO_MATCH).apply {
        addURI(Pack.AUTH, "metadata", 1); addURI(Pack.AUTH, "metadata/*", 2)
        addURI(Pack.AUTH, "stickers/*", 3); addURI(Pack.AUTH, "stickers_asset/*/*", 4)
    }
    private val cols = arrayOf("sticker_pack_identifier", "sticker_pack_name", "sticker_pack_publisher", "sticker_pack_icon",
        "android_play_store_link", "ios_app_download_link", "sticker_pack_publisher_email", "sticker_pack_publisher_website",
        "sticker_pack_privacy_policy_website", "sticker_pack_license_agreement_website", "image_data_version",
        "whatsapp_will_not_cache_stickers", "animated_sticker_pack")
    private fun row(p: Pack) = arrayOf<Any>(p.id, p.name, p.author, "tray.png", "", "", "", "", "", "", p.version, 0, if (p.animated) 1 else 0)
    private fun safe(s: String) = s.isNotEmpty() && !s.contains('/') && !s.contains('\\') && !s.contains("..")
    override fun onCreate() = true
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? {
        val ctx = context!!
        return when (m.match(u)) {
            1 -> MatrixCursor(cols).apply { Pack.all(ctx).filter { it.stickers().size >= Pack.MIN_STICKERS }.forEach { addRow(row(it)) } }
            2 -> { val id = u.lastPathSegment!!; if (!safe(id)) null else MatrixCursor(cols).apply { addRow(row(Pack(ctx, id))) } }
            3 -> {
                val id = u.lastPathSegment!!; if (!safe(id)) return null
                val pk = Pack(ctx, id)
                MatrixCursor(arrayOf("sticker_file_name", "sticker_emoji", "sticker_accessibility_text", "sticker_sound_file_name")).apply {
                    pk.exportItems().forEach { (name, f) -> val snd = pk.soundFile(f); addRow(arrayOf<Any>(name, pk.emojis(f), "sticker", if (snd.exists()) snd.name else "")) }
                }
            }
            else -> null
        }
    }
    override fun openAssetFile(u: Uri, mode: String): AssetFileDescriptor? {
        if (m.match(u) != 4) return null
        val id = u.pathSegments[1]; val n = u.lastPathSegment!!
        if (!safe(id) || !safe(n)) return null
        val pk = Pack(context!!, id)
        // Paket sürümü değiştiyse (sticker eklendi/silindi) out/ yeniden hazırlanır; animasyonlu/statik tutarlılığı bozulmaz.
        try { pk.ensureBuilt() } catch (e: Exception) { return null }
        val f = File(pk.out, n)
        if (!f.exists()) return null
        return AssetFileDescriptor(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY), 0, AssetFileDescriptor.UNKNOWN_LENGTH)
    }
    override fun getType(u: Uri): String? = when (m.match(u)) {
        1 -> "vnd.android.cursor.dir/vnd.${Pack.AUTH}.metadata"
        2 -> "vnd.android.cursor.item/vnd.${Pack.AUTH}.metadata"
        3 -> "vnd.android.cursor.dir/vnd.${Pack.AUTH}.stickers"
        4 -> u.lastPathSegment!!.let { if (it.endsWith(".png")) "image/png" else if (it.endsWith(".opus")) "audio/ogg" else "image/webp" }
        else -> null
    }
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun delete(u: Uri, s: String?, a: Array<String>?) = 0
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}
