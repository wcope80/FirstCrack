package com.example.firstcracks.domain.roast

/**
 * Parses a target roast time input into total seconds.
 * Accepts "MM:SS" / "M:SS" or plain minutes (e.g. "10").
 * Returns null for blank or invalid input.
 */
fun parseTargetDurationSeconds(input: String): Int? {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return null
    return if (trimmed.contains(":")) {
        val parts = trimmed.split(":")
        if (parts.size != 2) return null
        val minutes = parts[0].toIntOrNull() ?: return null
        val seconds = parts[1].toIntOrNull() ?: return null
        if (minutes < 0 || seconds !in 0..59) return null
        minutes * 60 + seconds
    } else {
        val minutes = trimmed.toIntOrNull() ?: return null
        if (minutes < 0) return null
        minutes * 60
    }
}
