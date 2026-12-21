/*
 * Copyright (C) 2026 Prabin Chandra Shrestha (PrabinCode)
 * Project: VajraFS
 * GitHub: https://github.com/PrabinCode/vajrafs-android
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0)
 */
package com.prabincode.vajrafs.data.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import com.prabincode.vajrafs.data.model.FileItem
import com.prabincode.vajrafs.data.model.FileType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

enum class ShizukuStatus {
    NOT_INSTALLED,
    NOT_RUNNING,
    PERMISSION_REQUIRED,
    READY
}

/**
 * GitHub (sideload) Shizuku bridge providing privileged access to Android/data, Android/obb,
 * and other restricted directories through [ShizukuFileService].
 */
object ShizukuBridge {

    private const val PREFS_NAME = "vajrafs_prefs"
    private const val KEY_ENABLED = "shizuku_access_enabled"
    private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private const val REQUEST_CODE_SHIZUKU = 4096

    private val _status = MutableStateFlow(ShizukuStatus.NOT_INSTALLED)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    @Volatile
    private var fileService: IShizukuFileService? = null

    @Volatile
    private var initialized = false

    private val serviceArgs by lazy {
        val pkg = try {
            com.prabincode.vajrafs.VajraApp.instance.packageName
        } catch (_: Exception) {
            "com.prabincode.vajrafs"
        }
        Shizuku.UserServiceArgs(ComponentName(pkg, ShizukuFileService::class.java.name))
            .daemon(false)
            .processNameSuffix("shizuku_fs")
            .debuggable(false)
            .version(1)
    }

    private var bindLatch: CountDownLatch? = null

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            fileService = if (service != null && service.pingBinder()) {
                IShizukuFileService.Stub.asInterface(service)
            } else {
                null
            }
            bindLatch?.countDown()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            fileService = null
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        fileService = null
        refreshStatus()
    }

    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, _ ->
        if (requestCode == REQUEST_CODE_SHIZUKU) {
            refreshStatus()
        }
    }

    fun init(context: Context) {
        if (!initialized) {
            initialized = true
            try {
                Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
                Shizuku.addBinderDeadListener(binderDeadListener)
                Shizuku.addRequestPermissionResultListener(permissionResultListener)
            } catch (_: Exception) {
            }
        }
        refreshStatus(context)
    }

    fun isEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
        if (!enabled) {
            unbindService()
        }
    }

    fun refreshStatus(context: Context? = null): ShizukuStatus {
        val ctx = context ?: try {
            com.prabincode.vajrafs.VajraApp.instance
        } catch (_: Exception) {
            null
        }
        val installed = ctx?.let { isShizukuInstalled(it) } ?: false
        val newStatus = when {
            !isBinderAlive() && !installed -> ShizukuStatus.NOT_INSTALLED
            !isBinderAlive() -> ShizukuStatus.NOT_RUNNING
            hasPermission() -> ShizukuStatus.READY
            else -> ShizukuStatus.PERMISSION_REQUIRED
        }
        _status.value = newStatus
        return newStatus
    }

    private fun isShizukuInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun isBinderAlive(): Boolean {
        return try {
            Shizuku.pingBinder()
        } catch (_: Exception) {
            false
        }
    }

    private fun hasPermission(): Boolean {
        return try {
            if (Shizuku.isPreV11()) return false
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }
    }

    fun requestPermission() {
        try {
            if (isBinderAlive() && !Shizuku.isPreV11()) {
                Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
            }
        } catch (_: Exception) {
        }
    }

    fun isEnabledAndReady(context: Context): Boolean {
        if (!isEnabled(context)) return false
        return refreshStatus(context) == ShizukuStatus.READY
    }

    fun isRestrictedPath(path: String): Boolean {
        val normalized = path.replace('\\', '/')
        return normalized.contains("/Android/data", ignoreCase = true) ||
            normalized.contains("/Android/obb", ignoreCase = true) ||
            normalized.startsWith("/data/", ignoreCase = true)
    }

    private fun getOrBindService(): IShizukuFileService? {
        fileService?.let { existing ->
            if (existing.asBinder().pingBinder()) return existing
        }
        if (!isBinderAlive() || !hasPermission()) return null

        val latch = CountDownLatch(1)
        bindLatch = latch
        try {
            Shizuku.bindUserService(serviceArgs, serviceConnection)
            latch.await(5, TimeUnit.SECONDS)
        } catch (_: Exception) {
            return null
        } finally {
            bindLatch = null
        }
        return fileService?.takeIf { it.asBinder().pingBinder() }
    }

    private fun unbindService() {
        try {
            Shizuku.unbindUserService(serviceArgs, serviceConnection, true)
        } catch (_: Exception) {
        }
        fileService = null
    }

    suspend fun listDirectory(context: Context, path: String): List<FileItem>? = withContext(Dispatchers.IO) {
        if (!isEnabledAndReady(context)) return@withContext null
        val service = getOrBindService() ?: return@withContext null
        val raw = try {
            service.listDirectory(path)
        } catch (_: Exception) {
            null
        } ?: return@withContext null

        raw.mapNotNull { line ->
            val parts = line.split(ShizukuFileService.FIELD_SEP)
            if (parts.size < 5) return@mapNotNull null
            val name = parts[0]
            val itemPath = parts[1]
            val isDir = parts[2] == "1"
            val size = parts[3].toLongOrNull() ?: 0L
            val lastModified = parts[4].toLongOrNull() ?: 0L
            val ext = if (isDir) "" else name.substringAfterLast('.', "").lowercase()
            FileItem(
                file = File(itemPath),
                name = name,
                path = itemPath,
                isDirectory = isDir,
                size = size,
                lastModified = lastModified,
                extension = ext,
                fileType = FileType.fromExtension(ext, isDir),
                isHidden = name.startsWith(".")
            )
        }
    }

    suspend fun createFolder(context: Context, parentPath: String, folderName: String): Boolean? = withContext(Dispatchers.IO) {
        if (!isEnabledAndReady(context)) return@withContext null
        val service = getOrBindService() ?: return@withContext null
        try {
            service.mkdirs(File(parentPath, folderName).absolutePath)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun createFile(context: Context, parentPath: String, fileName: String): Boolean? = withContext(Dispatchers.IO) {
        if (!isEnabledAndReady(context)) return@withContext null
        val service = getOrBindService() ?: return@withContext null
        try {
            service.createFile(File(parentPath, fileName).absolutePath)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun copyFile(context: Context, sourcePath: String, destPath: String): Boolean? = withContext(Dispatchers.IO) {
        if (!isEnabledAndReady(context)) return@withContext null
        val service = getOrBindService() ?: return@withContext null
        try {
            service.copyFile(sourcePath, destPath)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun moveFile(context: Context, sourcePath: String, destPath: String): Boolean? = withContext(Dispatchers.IO) {
        if (!isEnabledAndReady(context)) return@withContext null
        val service = getOrBindService() ?: return@withContext null
        try {
            service.renameTo(sourcePath, destPath)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun deleteRecursively(context: Context, path: String): Boolean? = withContext(Dispatchers.IO) {
        if (!isEnabledAndReady(context)) return@withContext null
        val service = getOrBindService() ?: return@withContext null
        try {
            service.deleteRecursively(path)
        } catch (_: Exception) {
            null
        }
    }
}
