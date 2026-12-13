package com.example.videoparser.download

internal fun progressPercentIfChanged(previousPercent: Int, bytesRead: Long, totalBytes: Long): Int? {
    if (totalBytes <= 0L) return null
    val percent = ((bytesRead.coerceIn(0L, totalBytes).toDouble() / totalBytes) * 100.0)
        .toInt()
        .coerceIn(0, 100)
    return percent.takeIf { it != previousPercent }
}
