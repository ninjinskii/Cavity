package com.louis.app.cavity.ui.search

import com.louis.app.cavity.db.dao.BoundedBottle

/** Immutable representation of a bottle as displayed in a list. */
data class BottleListItem(
    val boundedBottle: BoundedBottle,
    val isSelected: Boolean = false
)
