package com.louis.app.cavity.ui.search.filters

import com.louis.app.cavity.db.dao.BoundedBottle

interface WineFilter {
    fun meetFilters(boundedBottle: List<BoundedBottle>): List<BoundedBottle>

    fun meetFilters(
        boundedBottle: List<BoundedBottle>,
        context: WineFilterContext
    ): List<BoundedBottle> = meetFilters(boundedBottle)

    fun andCombine(filter: WineFilter): WineFilter {
        return if (this is NoFilter) filter else And(this, filter)
    }

    //  See for overriding this in child to get And filter instead of Or Filter (For wine colors)
    fun orCombine(filter: WineFilter): WineFilter {
        return if (this is NoFilter) filter else Or(this, filter)
    }
}

data class WineFilterContext(val selectedBottleIds: Set<Long> = emptySet())
