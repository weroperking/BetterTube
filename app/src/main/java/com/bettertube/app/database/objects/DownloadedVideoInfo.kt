package com.bettertube.app.database.objects

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Ignore
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity
@Serializable
data class DownloadedVideoInfo(
    @PrimaryKey(autoGenerate = true) val id: Int,
    val videoTitle: String,
    val videoAuthor: String,
    val videoUrl: String,
    val thumbnailUrl: String,
    val videoPath: String,
    @ColumnInfo(defaultValue = "Unknown") val extractor: String = "Unknown",
    @ColumnInfo(defaultValue = "0") val durationSeconds: Int = 0,
    @ColumnInfo(defaultValue = "0") val fileSizeBytes: Long = 0L,
    @ColumnInfo(defaultValue = "") val qualityTag: String = "",
    @ColumnInfo(defaultValue = "0") val hasSubtitles: Boolean = false,
    @ColumnInfo(defaultValue = "0") val isTrashed: Boolean = false,
    @ColumnInfo(defaultValue = "0") val trashedAtMillis: Long = 0L,
    @ColumnInfo(defaultValue = "0") val isVaulted: Boolean = false,
    @ColumnInfo(defaultValue = "") val originalPath: String = "",
) {
    @Ignore
    constructor() :
        this(
            id = 0,
            videoTitle = "Video",
            videoAuthor = "Author",
            videoUrl = "Url",
            thumbnailUrl = "Thumbnail",
            videoPath = "Path",
            extractor = "Unknown",
            durationSeconds = 0,
            fileSizeBytes = 0L,
            qualityTag = "",
            hasSubtitles = false,
            isTrashed = false,
            trashedAtMillis = 0L,
            isVaulted = false,
            originalPath = "",
        )
}
