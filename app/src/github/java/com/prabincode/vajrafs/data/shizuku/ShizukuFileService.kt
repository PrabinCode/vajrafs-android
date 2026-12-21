/*
 * Copyright (C) 2026 Prabin Chandra Shrestha (PrabinCode)
 * Project: VajraFS
 * GitHub: https://github.com/PrabinCode/vajrafs-android
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0)
 */
package com.prabincode.vajrafs.data.shizuku

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.system.exitProcess

/**
 * Privileged Shizuku UserService executing native Java File I/O inside the Shizuku process
 * (ADB shell UID 2000 or root UID 0), avoiding fragile shell string parsing.
 */
class ShizukuFileService : IShizukuFileService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun exists(path: String): Boolean {
        return try {
            File(path).exists()
        } catch (_: Exception) {
            false
        }
    }

    override fun isDirectory(path: String): Boolean {
        return try {
            File(path).isDirectory
        } catch (_: Exception) {
            false
        }
    }

    override fun listDirectory(path: String): Array<String>? {
        val dir = File(path)
        if (!dir.exists() || !dir.isDirectory) return emptyArray()
        val files = dir.listFiles() ?: return null
        return Array(files.size) { index ->
            val f = files[index]
            val isDir = if (f.isDirectory) "1" else "0"
            val size = if (f.isDirectory) 0L else f.length()
            val modified = f.lastModified()
            listOf(f.name, f.absolutePath, isDir, size.toString(), modified.toString())
                .joinToString(FIELD_SEP)
        }
    }

    override fun mkdirs(path: String): Boolean {
        return try {
            val dir = File(path)
            if (dir.exists()) dir.isDirectory else dir.mkdirs()
        } catch (_: Exception) {
            false
        }
    }

    override fun createFile(path: String): Boolean {
        return try {
            val file = File(path)
            file.parentFile?.mkdirs()
            file.createNewFile()
        } catch (_: Exception) {
            false
        }
    }

    override fun deleteRecursively(path: String): Boolean {
        return try {
            File(path).deleteRecursively()
        } catch (_: Exception) {
            false
        }
    }

    override fun renameTo(sourcePath: String, destPath: String): Boolean {
        return try {
            val src = File(sourcePath)
            val dst = File(destPath)
            if (src.renameTo(dst)) return true
            if (copyFile(sourcePath, destPath)) {
                src.deleteRecursively()
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    override fun copyFile(sourcePath: String, destPath: String): Boolean {
        return try {
            val src = File(sourcePath)
            val dst = File(destPath)
            if (!src.exists()) return false
            if (src.isDirectory) {
                val canonicalSrc = src.canonicalPath
                val canonicalDst = dst.canonicalPath
                if (canonicalDst == canonicalSrc || canonicalDst.startsWith(canonicalSrc + File.separator)) {
                    return false
                }
                dst.mkdirs()
                val children = src.listFiles() ?: return true
                for (child in children) {
                    if (!copyFile(child.absolutePath, File(dst, child.name).absolutePath)) {
                        return false
                    }
                }
                true
            } else {
                dst.parentFile?.mkdirs()
                FileInputStream(src).use { input ->
                    FileOutputStream(dst).use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                }
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        const val FIELD_SEP = "\u001F"
    }
}
