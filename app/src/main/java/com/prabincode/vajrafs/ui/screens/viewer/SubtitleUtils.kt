/*
 * Copyright (C) 2026 Prabin Chandra Shrestha (PrabinCode)
 * Project: VajraFS
 * GitHub: https://github.com/PrabinCode/vajrafs-android
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0)
 */
package com.prabincode.vajrafs.ui.screens.viewer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import java.io.File
import java.util.Locale

val SUBTITLE_EXTENSIONS = setOf("srt", "vtt", "ass", "ssa", "ttml", "xml", "dfxp")

enum class SubtitleTextSize(val label: String, val scale: Float) {
    SMALL("Small", 0.042f),
    MEDIUM("Medium", 0.0533f),
    LARGE("Large", 0.068f);

    companion object {
        fun fromName(name: String?): SubtitleTextSize =
            entries.firstOrNull { it.name == name } ?: MEDIUM
    }
}

data class SubtitleTrackOption(
    val id: String,
    val label: String,
    val language: String?,
    val isExternal: Boolean,
    val isSelected: Boolean,
    val mediaTrackGroup: TrackGroup,
    val trackIndex: Int
)

fun subtitleMimeType(nameOrPath: String): String? {
    val ext = nameOrPath.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return when (ext) {
        "srt" -> MimeTypes.APPLICATION_SUBRIP
        "vtt" -> MimeTypes.TEXT_VTT
        "ass", "ssa" -> MimeTypes.TEXT_SSA
        "ttml", "xml", "dfxp" -> MimeTypes.APPLICATION_TTML
        else -> null
    }
}

/**
 * Discovers sidecar subtitle files in the same folder as [videoFile].
 * Matches exact base name (e.g. `movie.srt`) and language/variant suffixes (e.g. `movie.en.srt`).
 */
fun findSidecarSubtitles(videoFile: File): List<File> {
    val parent = videoFile.parentFile ?: return emptyList()
    val baseName = videoFile.nameWithoutExtension
    if (baseName.isBlank()) return emptyList()

    val candidates = parent.listFiles { file ->
        if (!file.isFile) return@listFiles false
        val ext = file.extension.lowercase(Locale.ROOT)
        if (ext !in SUBTITLE_EXTENSIONS) return@listFiles false
        val name = file.name
        name.startsWith("$baseName.", ignoreCase = true)
    } ?: return emptyList()

    return candidates.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
}

/**
 * Extracts a short language/label from a sidecar subtitle filename relative to [videoFile].
 */
fun sidecarSubtitleLabel(videoFile: File, subtitleFile: File): String {
    val baseName = videoFile.nameWithoutExtension
    val nameWithoutExt = subtitleFile.nameWithoutExtension
    val suffix = if (nameWithoutExt.startsWith("$baseName.", ignoreCase = true)) {
        nameWithoutExt.substring(baseName.length + 1).trim()
    } else {
        ""
    }
    val extLabel = subtitleFile.extension.uppercase(Locale.ROOT)
    return if (suffix.isNotEmpty()) "$suffix ($extLabel)" else "External ($extLabel)"
}

fun buildSubtitleConfiguration(
    uri: Uri,
    label: String,
    mimeType: String,
    language: String? = null,
    isDefault: Boolean = false
): MediaItem.SubtitleConfiguration {
    val builder = MediaItem.SubtitleConfiguration.Builder(uri)
        .setMimeType(mimeType)
        .setLabel(label)
    if (!language.isNullOrBlank()) {
        builder.setLanguage(language)
    }
    if (isDefault) {
        builder.setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
    }
    return builder.build()
}

fun resolveDisplayName(context: Context, uri: Uri): String {
    try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = cursor.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
    } catch (_: Exception) {
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "Subtitle"
}

/**
 * Collects all available text (subtitle/caption) tracks from ExoPlayer's [Tracks].
 */
fun extractSubtitleTrackOptions(tracks: Tracks): List<SubtitleTrackOption> {
    val result = mutableListOf<SubtitleTrackOption>()
    var counter = 1
    for (group in tracks.groups) {
        if (group.type != C.TRACK_TYPE_TEXT) continue
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val format = group.getTrackFormat(i)
            val lang = format.language?.takeIf { it.isNotBlank() && it != C.LANGUAGE_UNDETERMINED }
            val displayLang = lang?.let { code ->
                try {
                    Locale.forLanguageTag(code).getDisplayLanguage(Locale.getDefault()).ifBlank { code }
                } catch (_: Exception) {
                    code
                }
            }
            val rawLabel = format.label?.takeIf { it.isNotBlank() }
            val label = when {
                rawLabel != null && displayLang != null && !rawLabel.contains(displayLang, ignoreCase = true) ->
                    "$rawLabel · $displayLang"
                rawLabel != null -> rawLabel
                displayLang != null -> displayLang
                else -> "Subtitle $counter"
            }
            val isExternal = format.id?.contains("external", ignoreCase = true) == true ||
                rawLabel?.contains("(", ignoreCase = true) == true
            result.add(
                SubtitleTrackOption(
                    id = "${group.mediaTrackGroup.id}_$i",
                    label = label,
                    language = lang,
                    isExternal = isExternal,
                    isSelected = group.isTrackSelected(i),
                    mediaTrackGroup = group.mediaTrackGroup,
                    trackIndex = i
                )
            )
            counter++
        }
    }
    return result
}
