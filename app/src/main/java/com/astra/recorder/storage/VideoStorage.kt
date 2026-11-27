package com.astra.recorder.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class VideoItem(val uri: Uri, val name: String, val sizeBytes: Long, val durationMs: Long)

/** Saves/lists videos in the public Movies/ASTRA folder through MediaStore (no storage permission needed on API 29+). */
object VideoStorage {
    private const val RELATIVE = "Movies/ASTRA"

    fun newFileName(): String =
        "ASTRA_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"

    /** Creates a pending entry in Movies/ASTRA. Call [finalize] once writing is done. */
    fun create(context: Context, fileName: String = newFileName()): Uri? {
        val v = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/ASTRA")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        return context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v)
    }

    fun finalize(context: Context, uri: Uri) {
        val v = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
        context.contentResolver.update(uri, v, null, null)
    }

    fun list(context: Context): List<VideoItem> {
        val out = ArrayList<VideoItem>()
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DURATION
        )
        try {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?",
                arrayOf("$RELATIVE%"),
                MediaStore.Video.Media.DATE_ADDED + " DESC"
            )?.use { c ->
                val iId = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val iName = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val iSize = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val iDur = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                while (c.moveToNext()) {
                    val uri = Uri.withAppendedPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, c.getLong(iId).toString())
                    out.add(VideoItem(uri, c.getString(iName) ?: "video.mp4", c.getLong(iSize), c.getLong(iDur)))
                }
            }
        } catch (e: Exception) {
            // return what we have
        }
        return out
    }

    fun delete(context: Context, uri: Uri): Boolean = try {
        context.contentResolver.delete(uri, null, null) > 0
    } catch (e: Exception) {
        false
    }
}
