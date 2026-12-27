package com.bykyo.sparknote

import java.util.Locale

data class AudioMarker(
    val lineIndex: Int,
    val positionMs: Long,
    val audioIndex: Int,
    val text: String,
    val rawLine: String
)

private val AUDIO_MARKER_REGEX = Regex(
    """\[(?:(\d+):)?(\d{1,2}):(\d{2})(?:\s*(?:·\s*)?#\s*(\d+))?\]"""
)

fun formatAudioTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

fun formatAudioMarkerTag(positionMs: Long, audioIndex: Int, audioCount: Int): String {
    val time = formatAudioTime(positionMs)
    return if (audioCount > 1 || audioIndex > 0) {
        "[$time · #${audioIndex + 1}]"
    } else {
        "[$time]"
    }
}

fun parseAudioMarkers(body: String, audioCount: Int): List<AudioMarker> {
    if (body.isBlank() || audioCount <= 0) return emptyList()
    val result = mutableListOf<AudioMarker>()
    body.lines().forEachIndexed { index, raw ->
        val match = AUDIO_MARKER_REGEX.find(raw) ?: return@forEachIndexed
        val hours = match.groupValues[1].toLongOrNull() ?: 0L
        val minutes = match.groupValues[2].toLongOrNull() ?: return@forEachIndexed
        val seconds = match.groupValues[3].toLongOrNull() ?: return@forEachIndexed
        if (seconds >= 60L) return@forEachIndexed
        val positionMs = ((hours * 3600L) + (minutes * 60L) + seconds) * 1000L
        val explicitTrack = match.groupValues[4].toIntOrNull()
        val audioIndex = ((explicitTrack?.minus(1)) ?: 0).coerceIn(0, audioCount - 1)
        val cleaned = raw.removeRange(match.range).trim()
        result += AudioMarker(
            lineIndex = index,
            positionMs = positionMs,
            audioIndex = audioIndex,
            text = cleaned,
            rawLine = raw
        )
    }
    return result
}

fun appendSyncedLine(
    body: String,
    positionMs: Long,
    text: String,
    audioIndex: Int,
    audioCount: Int
): String {
    val tag = formatAudioMarkerTag(positionMs, audioIndex, audioCount)
    val cleanText = text.trim()
    val entry = if (cleanText.isEmpty()) tag else "$tag $cleanText"
    return when {
        body.isEmpty() -> entry
        body.endsWith('\n') -> body + entry
        else -> "$body\n$entry"
    }
}

fun appendDictatedText(body: String, dictated: String): String {
    val clean = dictated.trim()
    if (clean.isEmpty()) return body
    return when {
        body.isEmpty() -> clean
        body.endsWith('\n') || body.endsWith(' ') -> body + clean
        else -> "$body $clean"
    }
}
