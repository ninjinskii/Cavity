package com.louis.app.testcavity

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

class HistoryStatsFixtureRule : TestRule {
    var stockBottleId = 0L
        private set
    var consumedBottleId = 0L
        private set

    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            val db = TestDatabase.instance
            db.clearAllTables()
            runBlocking {
                val countyId = db.countyDao().insertCounty(
                    County(name = COUNTY_NAME, prefOrder = 0)
                )
                val wineId = db.wineDao().insertWine(
                    Wine(name = WINE_NAME, naming = WINE_NAMING, color = WineColor.RED,
                        cuvee = WINE_CUVEE, isOrganic = 0, imgPath = "", countyId = countyId)
                )
                fun bottle(consumed: Int, vintage: Int) = Bottle(
                    wineId = wineId, vintage = vintage, apogee = null, isFavorite = 0,
                    price = -1f, currency = "€", otherInfo = "", buyLocation = if (consumed == 0) PURCHASE_LOCATION else "",
                    buyDate = 0L, tastingTasteComment = "", bottleSize = BottleSize.NORMAL,
                    pdfPath = "", storageLocation = "", alcohol = null, consumed = consumed
                )
                stockBottleId = db.bottleDao().insertBottle(bottle(0, STOCK_VINTAGE))
                consumedBottleId = db.bottleDao().insertBottle(bottle(1, CONSUMED_VINTAGE))
                val today = System.currentTimeMillis()
                db.historyDao().insertEntry(HistoryEntry(date = today, bottleId = stockBottleId,
                    comment = "", type = HistoryEntryType.ADD, favorite = 0))
                db.historyDao().insertEntry(HistoryEntry(date = today - 86_400_000L,
                    bottleId = consumedBottleId, comment = CONSUMPTION_COMMENT,
                    type = HistoryEntryType.REMOVE, favorite = 1))
            }
            base.evaluate()
        }
    }

    companion object {
        const val COUNTY_NAME = "Région Statistiques UI"
        const val WINE_NAME = "Vin Statistiques UI"
        const val WINE_NAMING = "Appellation Statistiques"
        const val WINE_CUVEE = "Cuvée Statistiques"
        const val STOCK_VINTAGE = 2022
        const val CONSUMED_VINTAGE = 2020
        const val PURCHASE_LOCATION = "Caviste du test"
        const val CONSUMPTION_COMMENT = "Consommation favorite filtrée UI"
    }
}
