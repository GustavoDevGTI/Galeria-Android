package com.galeria.android

import android.app.Activity
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore

/**
 * "Definir como": Android's own sheet, where the user picks the wallpaper, a contact photo,
 * WhatsApp or any other app that accepts the picture.
 */
internal object SetAsChooser {
    /** [fallback] runs when no app can take the picture or the file cannot be handed over. */
    fun open(activity: Activity, uri: Uri, mime: String, fallback: () -> Unit) {
        val shared = shareableUri(activity, uri) ?: return fallback()
        val type = mime.ifEmpty { "image/*" }
        val attach = Intent(Intent.ACTION_ATTACH_DATA).apply {
            setDataAndType(shared, type)
            putExtra("mimeType", type)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            activity.startActivity(Intent.createChooser(attach, activity.getString(R.string.viewer_menu_set_as)))
        } catch (_: Exception) {
            fallback()
        }
    }

    /** A file in a hidden folder is offered through its gallery entry; other apps cannot read file:// links. */
    private fun shareableUri(context: Context, uri: Uri): Uri? {
        if (uri.scheme != "file") return uri
        val path = uri.path ?: return null
        val collection = MediaStore.Files.getContentUri("external")
        return runCatching {
            @Suppress("DEPRECATION")
            context.contentResolver.query(collection, arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DATA} = ?", arrayOf(path), null)?.use { cursor ->
                if (cursor.moveToFirst()) ContentUris.withAppendedId(collection, cursor.getLong(0)) else null
            }
        }.getOrNull()
    }
}
