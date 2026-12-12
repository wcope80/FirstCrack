package com.example.firstcracks.ui.detail

/**
 * A typical medium-roast drum profile in °F, measured from the turning point (0.0)
 * to the drop (1.0). It is drawn as a dashed baseline on the roast curve so each
 * roast can be compared against a consistent reference. Edit these points to
 * match your own roaster's "house profile".
 */
object ReferenceProfile {

    data class Point(val progress: Float, val temperatureF: Float)

    val mediumRoast: List<Point> = listOf(
        Point(0.00f, 200f),
        Point(0.10f, 245f),
        Point(0.25f, 295f),
        Point(0.45f, 335f),
        Point(0.65f, 372f),
        Point(0.85f, 405f),
        Point(1.00f, 430f)
    )
}
