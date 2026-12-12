package com.example.firstcrack.domain.roast

/**
 * Roast level names from Sweet Maria's "Roasting by the Senses" roast card.
 *
 * Older versions used a different scale. Stored values are rewritten to these labels
 * once by the database migration (7 -> 8), so runtime normalization only has to handle
 * current labels, casing, and blank values.
 */
object RoastLevels {
    val ALL = listOf(
        "Cinnamon",
        "City",
        "City+",
        "Full City",
        "Full City+",
        "Vienna/Light French",
        "Full French",
        "Italian"
    )

    val DEFAULT = "City+"

    /** Returns the current Sweet Maria's label for a saved or newly selected value. */
    fun normalize(value: String): String {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return DEFAULT
        return ALL.firstOrNull { it.equals(trimmed, ignoreCase = true) } ?: trimmed
    }

    fun display(value: String): String = normalize(value)

    /** Slider position for a value, falling back to the default for unknown legacy data. */
    fun indexOf(value: String): Int {
        val index = ALL.indexOf(normalize(value))
        return if (index >= 0) index else ALL.indexOf(DEFAULT)
    }
}
