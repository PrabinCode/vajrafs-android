/*
 * Copyright (C) 2026 Prabin Chandra Shrestha (PrabinCode)
 * Project: VajraFS
 * GitHub: https://github.com/PrabinCode/vajrafs-android
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0)
 */
package com.prabincode.vajrafs.util

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.zip.ZipFile

/**
 * GitHub (sideload) APK & split-bundle (.apks / .xapk) installer.
 * Never compiled into the Google Play flavor.
 */
object ApkInstaller {

    private val APK_EXTENSIONS = setOf("apk", "apks", "xapk")
    private val BUNDLE_EXTENSIONS = setOf("apks", "xapk")
    const val ACTION_INSTALL_RESULT = "com.prabincode.vajrafs.ACTION_INSTALL_RESULT"

    fun isApkFile(file: File, explicitMime: String? = null): Boolean {
        val ext = file.extension.lowercase(Locale.ROOT)
        return ext in APK_EXTENSIONS || explicitMime == "application/vnd.android.package-archive"
    }

    fun resolveOpenWithMime(file: File): String {
        val ext = file.extension.lowercase(Locale.ROOT)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    }

    fun handleApkOpen(context: Context, file: File) {
        if (!ensureInstallPermission(context)) return

        val ext = file.extension.lowercase(Locale.ROOT)
        if (ext in BUNDLE_EXTENSIONS) {
            installSplitBundle(context, file)
            return
        }

        try {
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
        } catch (e: Exception) {
            Toast.makeText(context, "Cannot install APK: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun ensureInstallPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            try {
                val manageIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(manageIntent)
                Toast.makeText(
                    context,
                    "Please allow VajraFS to install unknown apps, then tap the file again",
                    Toast.LENGTH_LONG
                ).show()
            } catch (_: Exception) {
                Toast.makeText(context, "Allow installing unknown apps in Settings first", Toast.LENGTH_LONG).show()
            }
            return false
        }
        return true
    }

    private fun installSplitBundle(context: Context, bundleFile: File) {
        val appContext = context.applicationContext
        Toast.makeText(appContext, "Preparing ${bundleFile.name}…", Toast.LENGTH_SHORT).show()

        CoroutineScope(Dispatchers.IO).launch {
            var session: PackageInstaller.Session? = null
            try {
                val installer = appContext.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                val sessionId = installer.createSession(params)
                session = installer.openSession(sessionId)

                var apkCount = 0
                ZipFile(bundleFile).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory || !entry.name.lowercase(Locale.ROOT).endsWith(".apk")) continue
                        val safeName = entry.name.substringAfterLast('/')
                            .replace(Regex("[^A-Za-z0-9._-]"), "_")
                        val writeSize = if (entry.size > 0) entry.size else -1L
                        zip.getInputStream(entry).use { input ->
                            session.openWrite(safeName, 0, writeSize).use { output ->
                                input.copyTo(output)
                                session.fsync(output)
                            }
                        }
                        apkCount++
                    }
                }

                if (apkCount == 0) {
                    session.abandon()
                    withContext(Dispatchers.Main) {
                        Toast.makeText(appContext, "No APK splits found inside ${bundleFile.name}", Toast.LENGTH_LONG).show()
                    }
                    return@launch
                }

                val resultIntent = Intent(appContext, InstallResultReceiver::class.java).apply {
                    action = ACTION_INSTALL_RESULT
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val pendingIntent = PendingIntent.getBroadcast(appContext, sessionId, resultIntent, flags)
                session.commit(pendingIntent.intentSender)
            } catch (e: Exception) {
                try { session?.abandon() } catch (_: Exception) {}
                withContext(Dispatchers.Main) {
                    Toast.makeText(appContext, "Bundle install failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                confirmIntent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (confirmIntent != null) {
                    context.startActivity(confirmIntent)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                Toast.makeText(context, "Installation completed", Toast.LENGTH_SHORT).show()
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                // User cancelled; stay quiet
            }
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Unknown error"
                Toast.makeText(context, "Install failed: $msg", Toast.LENGTH_LONG).show()
            }
        }
    }
}
