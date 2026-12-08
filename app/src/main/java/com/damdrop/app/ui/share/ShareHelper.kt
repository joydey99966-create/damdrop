package com.damdrop.app.ui.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets

/**
 * Share helper (feature 02).
 *
 * Writes the deal-card PNG to the app cache dir only (never Photos /
 * Downloads, no storage permission needed) and opens the Android
 * Sharesheet with it via FileProvider. The generated file is deleted
 * after sharing, or on the next app start by [cleanupOldCards].
 *
 * ASSUMPTIONS (verify at merge):
 * - FileProvider authority is "com.damdrop.app.fileprovider" (Phase A:
 *   AndroidManifest FileProvider + res/xml/file_paths.xml with
 *   cache-path / files-path / external-cache-path "shared/").
 * - The share text uses the real product name + real prices passed in
 *   by the caller (detail screen / home overflow menu).
 */
object ShareHelper {
    private const val AUTHORITY = "com.damdrop.app.fileprovider"
    private const val SHARED_DIR = "shared"

    /**
     * Render + share a deal card. Shows a Sharesheet; the user picks
     * WhatsApp, Facebook, or anywhere else. Returns the Uri that was
     * shared (null when the PNG could not be written).
     *
     * Audit #2, N13: this MUST be called with an Activity context. The
     * Sharesheet intent is started without FLAG_ACTIVITY_NEW_TASK, so
     * an application context would crash. Callers today (Detail / Home)
     * pass an Activity — keep it that way.
     */
    fun shareDealCard(
        context: Context,
        data: DealCardData,
        fileName: String,
        shareText: String,
    ): Uri? = shareBitmap(context, DealCardRenderer.render(data), fileName, shareText)

    /**
     * Share any already-rendered PNG (feature 02 deal card, feature 15 chart).
     * Same single path: cache dir + FileProvider + Sharesheet, no storage
     * permission and no second sharing implementation.
     */
    fun shareBitmap(
        context: Context,
        bitmap: Bitmap,
        fileName: String,
        shareText: String,
    ): Uri? {
        val file = writePng(context, bitmap, fileName) ?: run {
            bitmap.recycle()
            return null
        }
        bitmap.recycle()
        val uri = FileProvider.getUriForFile(context, AUTHORITY, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, shareText)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, null).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
        )
        return uri
    }

    /** Write a rendered card PNG into cache/shared/ and return the file. */
    fun writePng(context: Context, bitmap: Bitmap, fileName: String): File? {
        return try {
            val dir = File(context.cacheDir, SHARED_DIR).apply { mkdirs() }
            val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val file = File(dir, "$safeName.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            file
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Feature 22: Share a CSV file (price-history export). Same single path:
     * cache dir + FileProvider + Sharesheet, no storage permission.
     * The file is deleted after sharing, like the deal-card PNG.
     */
    fun shareCsv(
        context: Context,
        csvText: String,
        fileName: String,
        shareText: String,
    ): Uri? {
        val file = writeCsv(context, csvText, fileName) ?: return null
        val uri = FileProvider.getUriForFile(context, AUTHORITY, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, shareText)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            Intent.createChooser(intent, null).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
        )
        return uri
    }

    /** Write CSV text into cache/shared/ and return the file. */
    fun writeCsv(context: Context, csvText: String, fileName: String): File? {
        return try {
            val dir = File(context.cacheDir, SHARED_DIR).apply { mkdirs() }
            val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val file = File(dir, "$safeName.csv")
            FileOutputStream(file).use { out ->
                out.write(csvText.toByteArray(StandardCharsets.UTF_8))
            }
            file
        } catch (e: Exception) {
            null
        }
    }

    /** Delete generated card PNGs (call after sharing / on next app start). */
    fun cleanupOldCards(context: Context) {
        try {
            val dir = File(context.cacheDir, SHARED_DIR)
            dir.listFiles()?.forEach { it.delete() }
        } catch (e: Exception) {
            // Cache cleanup must never crash the app.
        }
    }
}
