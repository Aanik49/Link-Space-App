package com.linkspace.app.feature.library

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.linkspace.app.R
import com.linkspace.app.domain.model.SavedItem
import java.io.File

/** Opens a saved item in the app best suited to it. Notes have no external viewer. */
object ItemOpener {
    fun open(context: Context, item: SavedItem) {
        val intent = when {
            item.url != null -> Intent(Intent.ACTION_VIEW, Uri.parse(item.url))
            item.localPath != null -> {
                val file = File(context.filesDir, item.localPath)
                if (!file.exists()) return notify(context)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, item.mimeType ?: "*/*")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            else -> return
        }
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            notify(context)
        }
    }

    fun share(context: Context, item: SavedItem) {
        val intent = Intent(Intent.ACTION_SEND)
        val file = item.localPath?.let { File(context.filesDir, it) }?.takeIf { it.exists() }
        when {
            item.url != null -> intent.setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, item.title).putExtra(Intent.EXTRA_TEXT, item.url)
            file != null -> intent.setType(item.mimeType ?: "*/*")
                .putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            !item.note.isNullOrBlank() -> intent.setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, item.title).putExtra(Intent.EXTRA_TEXT, item.note)
            else -> return
        }
        try {
            context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            notify(context)
        }
    }

    fun copy(context: Context, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("link", text))
    }

    private fun notify(context: Context) =
        Toast.makeText(context, R.string.item_open_failed, Toast.LENGTH_SHORT).show()
}
