package com.louis.app.testcavity

import com.google.android.material.datepicker.MaterialDatePicker
import com.louis.app.cavity.domain.history.HistoryEntryType
import com.louis.app.cavity.model.Bottle
import com.louis.app.cavity.model.BottleSize
import com.louis.app.cavity.model.County
import com.louis.app.cavity.model.HistoryEntry
import com.louis.app.cavity.model.Wine
import com.louis.app.cavity.model.WineColor
import kotlinx.coroutines.runBlocking
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

class HistoryDateNavigationFixtureRule : TestRule {
    var newestDate: Long = 0
        private set
    var targetDate: Long = 0
        private set
    var targetEntryId: Long = 0
        private set

    override fun apply(base: Statement, description: Description): Statement {
        return object : Statement() {
            override fun evaluate() {
                seedDatabase()
                base.evaluate()
            }
        }
    }

    private fun seedDatabase() {
        val database = TestDatabase.instance
        database.clearAllTables()

        runBlocking {
            val countyId = database.countyDao().insertCounty(
                County(name = COUNTY_NAME, prefOrder = 0)
            )
            val wineId = database.wineDao().insertWine(
                Wine(
                    name = WINE_NAME,
                    naming = WINE_NAMING,
                    color = WineColor.RED,
                    cuvee = WINE_CUVEE,
                    isOrganic = 0,
                    imgPath = "",
                    countyId = countyId
                )
            )

            newestDate = MaterialDatePicker.todayInUtcMilliseconds()

            repeat(ENTRY_COUNT) { index ->
                val entryDate = newestDate - index * DAY_IN_MILLIS
                val bottleId = database.bottleDao().insertBottle(
                    Bottle(
                        wineId = wineId,
                        vintage = FIRST_VINTAGE - index,
                        apogee = null,
                        isFavorite = 0,
                        price = -1f,
                        currency = "€",
                        otherInfo = "",
                        buyLocation = "",
                        buyDate = 0L,
                        tastingTasteComment = "",
                        bottleSize = BottleSize.NORMAL,
                        pdfPath = "",
                        storageLocation = "",
                        alcohol = null,
                        consumed = 1
                    )
                )
                val entryId = database.historyDao().insertEntry(
                    HistoryEntry(
                        date = entryDate,
                        bottleId = bottleId,
                        comment = commentFor(index),
                        type = HistoryEntryType.REMOVE,
                        favorite = 0
                    )
                )

                if (index == TARGET_DAYS_AGO) {
                    targetDate = entryDate
                    targetEntryId = entryId
                }
            }
        }
    }

    companion object {
        const val ENTRY_COUNT = 40
        const val TARGET_DAYS_AGO = 25
        const val COUNTY_NAME = "Région Navigation Historique UI"
        const val WINE_NAME = "Vin Navigation Historique UI"
        const val WINE_NAMING = "Vin de France"
        const val WINE_CUVEE = "Calendrier UI"
        const val FIRST_VINTAGE = 2026
        const val TARGET_COMMENT = "Entrée historique UI - jour 25"

        private const val DAY_IN_MILLIS = 24L * 60L * 60L * 1000L

        fun commentFor(index: Int) = "Entrée historique UI - jour $index"
    }
}
