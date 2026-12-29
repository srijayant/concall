package com.aiconference.app.relay

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A discussion that has ended. [name] is null when the file could not be written. */
data class EndedDiscussion(val name: String?, val uri: Uri?)

/** Puts finished discussions in the phone's Downloads, where any app can find them. */
class DiscussionFiles(private val context: Context) {

    /** Writes over [previous] when the same discussion ends a second time. */
    fun save(messages: List<RelayMessage>, previous: EndedDiscussion?): EndedDiscussion = runCatching {
        val now = Date()
        val text = Transcript.markdown(messages, format("d MMMM yyyy, HH:mm", now))
        val name = previous?.name ?: Transcript.fileName(messages, format("yyyy-MM-dd HHmmss", now))
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), name).writeText(text)
            return@runCatching EndedDiscussion(name, null)
        }
        val uri = previous?.uri ?: create(name)
        context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
        EndedDiscussion(name, uri)
    }.getOrElse { EndedDiscussion(null, null) }

    private fun create(name: String): Uri {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, MIME)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER")
        }
        return context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
    }

    private fun format(pattern: String, date: Date) = SimpleDateFormat(pattern, Locale.ENGLISH).format(date)

    companion object {
        const val FOLDER = "AI Con Call"
        const val MIME = "text/markdown"
    }
}
