/*
 * Copyright (C) 2026 Prabin Chandra Shrestha (PrabinCode)
 * Project: VajraFS
 * GitHub: https://github.com/PrabinCode/vajrafs-android
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0)
 */
package com.prabincode.vajrafs.data.shizuku

import android.content.Context
import com.prabincode.vajrafs.data.model.FileItem

/**
 * Google Play build stub: Shizuku is excluded from the Play flavor.
 */
object ShizukuBridge {
    fun init(context: Context) {}
    fun isEnabledAndReady(context: Context): Boolean = false
    fun isRestrictedPath(path: String): Boolean = false
    suspend fun listDirectory(context: Context, path: String): List<FileItem>? = null
    suspend fun createFolder(context: Context, parentPath: String, folderName: String): Boolean? = null
    suspend fun createFile(context: Context, parentPath: String, fileName: String): Boolean? = null
    suspend fun copyFile(context: Context, sourcePath: String, destPath: String): Boolean? = null
    suspend fun moveFile(context: Context, sourcePath: String, destPath: String): Boolean? = null
    suspend fun deleteRecursively(context: Context, path: String): Boolean? = null
}
