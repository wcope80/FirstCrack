package com.example.firstcracks

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object ActiveRoast : NavKey

@Serializable
data object RoastHistory : NavKey

@Serializable
data class RoastDetail(val sessionId: Long) : NavKey

@Serializable
data object Settings : NavKey
