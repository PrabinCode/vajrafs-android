/*
 * Copyright (C) 2026 Prabin Chandra Shrestha (PrabinCode)
 * Project: VajraFS
 * GitHub: https://github.com/PrabinCode/vajrafs-android
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0)
 */
package com.prabincode.vajrafs.util

import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.util.Locale

/**
 * Google Play build: never invokes Android's package installer or requests REQUEST_INSTALL_PACKAGES.
 * APK files are handed to a generic "Open with" chooser as application/octet-stream so users can
 * inspect, archive, or share them with tools that do not install apps.
 */
object ApkInstaller {

    private val APK_EXTENSIONS = setOf("apk", "apks", "xapk")

    fun isApkFile(file: File, explicitMime: String? = null): Boolean {
        val ext = file.extension.lowercase(Locale.ROOT)
        return ext in APK_EXTENSIONS || explicitMime == "application/vnd.android.package-archive"
    }

    fun resolveOpenWithMime(file: File): String {
        if (isApkFile(file)) return "application/octet-stream"
        val ext = file.extension.lowercase(Locale.ROOT)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    }

    fun handleApkOpen(context: Context, file: File) {
        try {
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val openIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/octet-stream")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(openIntent, "Open with"))
        } catch (_: Exception) {
            Toast.makeText(context, "No app found to open this file", Toast.LENGTH_SHORT).show()
        }
    }
}
