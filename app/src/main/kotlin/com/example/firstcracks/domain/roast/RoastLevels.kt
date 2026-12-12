package com.example.firstcracks.domain.roast

/**
 * Roast level names from Sweet Maria's "Roasting by the Senses" roast card.
 *
 * The legacy names used by older First Cracks versions are kept as aliases so
 * unedited roasts still display correctly. New and edited roasts are written
 * to the database with the current label, so these aliases can eventually be
 * removed once no legacy values remain.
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

    private val LEGACY_ALIASES = mapOf(
        "light" to "Cinnamon",
        "light-medium" to "City",
        "light medium" to "City",
        "medium" to "City+",
        "medium-dark" to "Full City",
        "medium dark" to "Full City",
        "dark" to "Full City+",
        "vienna" to "Vienna/Light French",
        "light french" to "Vienna/Light French",
        "french" to "Full French",
        "italian" to "Italian"
    )

    /** Returns the current Sweet Maria's label for a saved or newly selected value. */
    fun normalize(value: String): String {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return DEFAULT

        ALL.firstOrNull { it.equals(trimmed, ignoreCase = true) }?.let { return it }
        LEGACY_ALIASES[trimmed.lowercase()]?.let { return it }
        return trimmed
    }

    fun display(value: String): String = normalize(value)

    /** Slider position for a value, falling back to the default for unknown legacy data. */
    fun indexOf(value: String): Int {
        val index = ALL.indexOf(normalize(value))
        return if (index >= 0) index else ALL.indexOf(DEFAULT)
    }
}
