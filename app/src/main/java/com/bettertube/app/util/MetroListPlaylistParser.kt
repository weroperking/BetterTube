package com.bettertube.app.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import java.io.InputStream
import java.util.Locale

data class ImportedPlaylistTrack(
    val index: Int,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val url: String,
    val durationSeconds: Int = 0,
    val thumbnailUrl: String? = null,
)

data class ImportedPlaylistDocument(
    val playlistTitle: String,
    val sourceFormat: SourceFormat,
    val isMetroListExport: Boolean,
    val tracks: List<ImportedPlaylistTrack>,
) {
    enum class SourceFormat {
        CSV,
        M3U,
        TEXT,
    }
}

object MetroListPlaylistParser {

    private const val MAX_PLAYLIST_FILE_BYTES = 8L * 1024L * 1024L

    private val SUPPORTED_EXTENSIONS = setOf("csv", "m3u", "m3u8", "txt")

    private val SUPPORTED_MIME_TYPES =
        setOf(
            "text/csv",
            "text/comma-separated-values",
            "application/csv",
            "application/excel",
            "application/vnd.ms-excel",
            "audio/x-mpegurl",
            "audio/mpegurl",
            "application/x-mpegurl",
            "application/vnd.apple.mpegurl",
            "text/plain",
        )

    private val URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

    fun isLikelyPlaylistMimeOrName(displayName: String?, mimeType: String?): Boolean {
        val ext = displayName?.substringAfterLast('.', "")?.lowercase(Locale.US).orEmpty()
        if (ext in SUPPORTED_EXTENSIONS) return true
        val cleanMime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
        return cleanMime in SUPPORTED_MIME_TYPES
    }

    fun tryExtractFromIntent(context: Context, intent: Intent?): ImportedPlaylistDocument? {
        if (intent == null) return null
        val action = intent.action ?: return null

        if (
            action != Intent.ACTION_SEND &&
                action != Intent.ACTION_SEND_MULTIPLE &&
                action != Intent.ACTION_VIEW
        ) {
            return null
        }

        val candidateUris = linkedSetOf<Uri>()
        intent.data?.let { uri ->
            val scheme = uri.scheme?.lowercase(Locale.US)
            if (scheme == "content" || scheme == "file") {
                candidateUris.add(uri)
            }
        }
        @Suppress("DEPRECATION")
        val singleStream: Uri? = intent.getParcelableExtra(Intent.EXTRA_STREAM)
        if (singleStream != null) candidateUris.add(singleStream)

        @Suppress("DEPRECATION")
        val multiStreams: ArrayList<Uri>? =
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
        multiStreams?.forEach { candidateUris.add(it) }

        val clipData = intent.clipData
        if (clipData != null) {
            for (i in 0 until clipData.itemCount) {
                clipData.getItemAt(i)?.uri?.let { candidateUris.add(it) }
            }
        }

        for (uri in candidateUris) {
            val scheme = uri.scheme?.lowercase(Locale.US)
            if (scheme != "content" && scheme != "file") continue
            val parsed = parseFromUri(context, uri, intent.type)
            if (parsed != null && parsed.tracks.isNotEmpty()) {
                return parsed
            }
        }

        // Also support raw CSV / #EXTM3U shared directly via EXTRA_TEXT
        val sharedTexts = listOfNotNull(
            intent.getStringExtra(Intent.EXTRA_TEXT),
            clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString(),
        )
        for (rawText in sharedTexts) {
            if (looksLikeStructuredPlaylistText(rawText)) {
                val parsed = parseRawContent(rawText, fileNameHint = "Shared Playlist")
                if (parsed != null && parsed.tracks.isNotEmpty()) {
                    return parsed
                }
            }
        }

        return null
    }

    fun parseFromUri(
        context: Context,
        uri: Uri,
        intentMimeType: String? = null,
    ): ImportedPlaylistDocument? {
        val displayName = resolveDisplayName(context, uri)
        val mime = intentMimeType ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val ext = displayName?.substringAfterLast('.', "")?.lowercase(Locale.US).orEmpty()

        val rawText =
            runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        readBoundedUtf8Text(stream, MAX_PLAYLIST_FILE_BYTES)
                    }
                }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: return null

        val allowLenientText =
            ext in SUPPORTED_EXTENSIONS ||
                isLikelyPlaylistMimeOrName(displayName, mime) ||
                looksLikeStructuredPlaylistText(rawText)
        if (!allowLenientText) return null

        return parseRawContent(
            rawText = rawText,
            fileNameHint = displayName?.substringBeforeLast('.')?.takeIf { it.isNotBlank() },
            extensionHint = ext,
        )
    }

    fun parseRawContent(
        rawText: String,
        fileNameHint: String? = null,
        extensionHint: String = "",
    ): ImportedPlaylistDocument? {
        val normalized =
            rawText
                .removePrefix("\uFEFF")
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .trim()
        if (normalized.isEmpty()) return null

        val lines = normalized.lines()
        val firstNonBlank = lines.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        val lowerExt = extensionHint.lowercase(Locale.US)

        val looksCsv =
            lowerExt == "csv" ||
                isCsvHeaderLine(firstNonBlank) ||
                (lowerExt != "m3u" &&
                    lowerExt != "m3u8" &&
                    !firstNonBlank.startsWith("#EXTM3U", ignoreCase = true) &&
                    lines.count { it.contains(',') && URL_REGEX.containsMatchIn(it) } >= 2 &&
                    !lines.any { it.trimStart().startsWith("#EXTINF", ignoreCase = true) })

        val looksM3u =
            lowerExt == "m3u" ||
                lowerExt == "m3u8" ||
                firstNonBlank.startsWith("#EXTM3U", ignoreCase = true) ||
                lines.any { it.trimStart().startsWith("#EXTINF", ignoreCase = true) }

        val tracks =
            when {
                looksM3u -> parseM3uLines(lines)
                looksCsv -> parseCsvContent(normalized)
                else -> parseGenericUrlLines(lines)
            }

        if (tracks.isEmpty()) return null

        val format =
            when {
                looksCsv -> ImportedPlaylistDocument.SourceFormat.CSV
                looksM3u -> ImportedPlaylistDocument.SourceFormat.M3U
                else -> ImportedPlaylistDocument.SourceFormat.TEXT
            }

        val hasYouTubeMusic =
            tracks.any { it.url.contains("music.youtube.com", ignoreCase = true) }
        val isMetroListExport =
            hasYouTubeMusic ||
                (looksCsv && isCsvHeaderLine(firstNonBlank)) ||
                (looksM3u &&
                    firstNonBlank.startsWith("#EXTM3U", ignoreCase = true) &&
                    tracks.any { FastMediaExtractor.isLikelyYouTubeUrl(it.url) })

        val cleanTitle =
            fileNameHint?.trim()?.takeIf { it.isNotBlank() }
                ?: if (isMetroListExport) "MetroList Export" else "Imported Playlist"

        return ImportedPlaylistDocument(
            playlistTitle = cleanTitle,
            sourceFormat = format,
            isMetroListExport = isMetroListExport,
            tracks = tracks,
        )
    }

    private fun looksLikeStructuredPlaylistText(text: String): Boolean {
        val sample = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (sample.startsWith("#EXTM3U", ignoreCase = true)) return true
        val firstLine = sample.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        if (isCsvHeaderLine(firstLine)) return true
        if (sample.lineSequence().any { it.trimStart().startsWith("#EXTINF", ignoreCase = true) }) {
            return true
        }
        return URL_REGEX.findAll(sample).count() >= 2
    }

    private fun isCsvHeaderLine(line: String): Boolean {
        if (line.isBlank()) return false
        val cells = parseCsvRecord(line).map { it.trim().lowercase(Locale.US) }
        val hasUrlCol = cells.any { it in setOf("url", "link", "uri", "track_url", "watch_url") }
        val hasTitleCol = cells.any { it in setOf("title", "name", "track", "song") }
        return hasUrlCol && hasTitleCol
    }

    private fun parseCsvContent(text: String): List<ImportedPlaylistTrack> {
        val records = splitCsvRecords(text)
        if (records.isEmpty()) return emptyList()

        val headerCells = records.first().map { it.trim().lowercase(Locale.US) }
        val hasHeader =
            headerCells.any { it in setOf("url", "link", "uri", "track_url", "watch_url") }

        val titleIdx: Int
        val artistIdx: Int
        val albumIdx: Int
        val urlIdx: Int
        val durationIdx: Int
        val dataStartIdx: Int

        if (hasHeader) {
            urlIdx =
                headerCells.indexOfFirst {
                    it in setOf("url", "link", "uri", "track_url", "watch_url")
                }
            titleIdx =
                headerCells.indexOfFirst {
                    it in setOf("title", "name", "track", "song", "track_title")
                }
            artistIdx =
                headerCells.indexOfFirst {
                    it in setOf("artist", "artists", "author", "uploader", "channel")
                }
            albumIdx = headerCells.indexOfFirst { it in setOf("album", "playlist") }
            durationIdx = headerCells.indexOfFirst { it in setOf("duration", "length", "seconds") }
            dataStartIdx = 1
        } else {
            titleIdx = 0
            artistIdx = 1
            albumIdx = 2
            urlIdx = -1
            durationIdx = -1
            dataStartIdx = 0
        }

        val tracks = ArrayList<ImportedPlaylistTrack>(records.size)
        for (rowIndex in dataStartIdx until records.size) {
            val row = records[rowIndex]
            if (row.all { it.isBlank() }) continue

            val rawUrl =
                when {
                    urlIdx in row.indices -> row[urlIdx].trim()
                    else -> row.firstOrNull { URL_REGEX.containsMatchIn(it) }?.trim().orEmpty()
                }
            val url =
                URL_REGEX.find(rawUrl)?.value?.trimEnd(',', ';', '"', '\'')
                    ?: continue
            if (!isAcceptedTrackUrl(url)) continue

            val rawTitle = if (titleIdx in row.indices) row[titleIdx].trim() else ""
            val artist = if (artistIdx in row.indices) row[artistIdx].trim() else ""
            val album = if (albumIdx in row.indices) row[albumIdx].trim() else ""
            val durationSec =
                if (durationIdx in row.indices) {
                    parseDurationSeconds(row[durationIdx])
                } else {
                    0
                }
            val resolvedTitle = rawTitle.ifBlank { "Track ${tracks.size + 1}" }

            tracks.add(
                ImportedPlaylistTrack(
                    index = tracks.size + 1,
                    title = resolvedTitle,
                    artist = artist,
                    album = album,
                    url = url,
                    durationSeconds = durationSec,
                    thumbnailUrl = deriveThumbnailUrl(url),
                )
            )
        }
        return tracks
    }

    private fun parseM3uLines(lines: List<String>): List<ImportedPlaylistTrack> {
        val tracks = ArrayList<ImportedPlaylistTrack>()
        var pendingDuration = 0
        var pendingTitle = ""
        var pendingArtist = ""

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            if (line.startsWith("#EXTM3U", ignoreCase = true)) {
                continue
            }

            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                val payload = line.substringAfter(':', "").trim()
                val commaIdx = payload.indexOf(',')
                val durRaw = if (commaIdx >= 0) payload.substring(0, commaIdx).trim() else ""
                val label = if (commaIdx >= 0) payload.substring(commaIdx + 1).trim() else payload
                pendingDuration = durRaw.toDoubleOrNull()?.toInt()?.coerceAtLeast(0) ?: 0

                val sepIdx = label.indexOf(" - ")
                if (sepIdx > 0 && sepIdx + 3 < label.length) {
                    val left = label.substring(0, sepIdx).trim()
                    val right = label.substring(sepIdx + 3).trim()
                    if (left.isNotEmpty() && right.isNotEmpty()) {
                        pendingArtist = left
                        pendingTitle = right
                    } else {
                        pendingArtist = ""
                        pendingTitle = label
                    }
                } else {
                    pendingArtist = ""
                    pendingTitle = label
                }
                continue
            }

            if (line.startsWith("#")) continue

            val urlMatch = URL_REGEX.find(line)?.value ?: continue
            if (!isAcceptedTrackUrl(urlMatch)) {
                pendingDuration = 0
                pendingTitle = ""
                pendingArtist = ""
                continue
            }

            val resolvedTitle =
                pendingTitle.takeIf { it.isNotBlank() } ?: "Track ${tracks.size + 1}"
            tracks.add(
                ImportedPlaylistTrack(
                    index = tracks.size + 1,
                    title = resolvedTitle,
                    artist = pendingArtist,
                    album = "",
                    url = urlMatch,
                    durationSeconds = pendingDuration,
                    thumbnailUrl = deriveThumbnailUrl(urlMatch),
                )
            )
            pendingDuration = 0
            pendingTitle = ""
            pendingArtist = ""
        }
        return tracks
    }

    private fun parseGenericUrlLines(lines: List<String>): List<ImportedPlaylistTrack> {
        val tracks = ArrayList<ImportedPlaylistTrack>()
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val match = URL_REGEX.find(line) ?: continue
            val url = match.value.trimEnd(',', ';')
            if (!isAcceptedTrackUrl(url)) continue
            val prefix = line.substring(0, match.range.first).trim(' ', '-', '|', ',', '\t')
            tracks.add(
                ImportedPlaylistTrack(
                    index = tracks.size + 1,
                    title = prefix.ifBlank { "Track ${tracks.size + 1}" },
                    url = url,
                    thumbnailUrl = deriveThumbnailUrl(url),
                )
            )
        }
        return tracks
    }

    private fun isAcceptedTrackUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        return lower.startsWith("https://") || lower.startsWith("http://")
    }

    internal fun deriveThumbnailUrl(url: String): String? {
        val videoId = FastMediaExtractor.extractYouTubeVideoId(url) ?: return null
        return "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
    }

    private fun parseDurationSeconds(raw: String): Int {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return 0
        trimmed.toDoubleOrNull()?.let { return it.toInt().coerceAtLeast(0) }
        val parts = trimmed.split(':').mapNotNull { it.trim().toIntOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60 + parts[1]).coerceAtLeast(0)
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]).coerceAtLeast(0)
            else -> 0
        }
    }

    private fun splitCsvRecords(text: String): List<List<String>> {
        val records = ArrayList<List<String>>()
        val currentRow = ArrayList<String>()
        val currentCell = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = text.length
        while (i < len) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < len && text[i + 1] == '"') {
                        currentCell.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                } else {
                    currentCell.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRow.add(currentCell.toString())
                        currentCell.setLength(0)
                    }
                    '\n' -> {
                        currentRow.add(currentCell.toString())
                        currentCell.setLength(0)
                        if (currentRow.any { it.isNotEmpty() }) {
                            records.add(currentRow.toList())
                        }
                        currentRow.clear()
                    }
                    else -> currentCell.append(ch)
                }
            }
            i++
        }
        if (currentCell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(currentCell.toString())
            if (currentRow.any { it.isNotEmpty() }) {
                records.add(currentRow.toList())
            }
        }
        return records
    }

    private fun parseCsvRecord(line: String): List<String> =
        splitCsvRecords(line).firstOrNull().orEmpty()

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme.equals("content", ignoreCase = true)) {
            runCatching {
                    context.contentResolver
                        .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor ->
                            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0 && cursor.moveToFirst()) {
                                cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { return it }
                            }
                        }
                }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
    }

    private fun readBoundedUtf8Text(stream: InputStream, maxBytes: Long): String {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0L
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("Playlist file too large")
            }
            out.write(buf, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }
}
