package com.louis.app.cavity.model

data class TastingBottle(
    val bottleId: Long,
    val wine: Wine,
    val vintage: Int,
    val size: BottleSize,
    val shouldFridge: Int = 0,
    val shouldJug: Int = 0,
    val shouldUncork: Int = 0,
    val isSelected: Boolean = false,
    val showOccupiedWarning: Boolean = false
)
