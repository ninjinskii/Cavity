package com.louis.app.testcavity

import com.louis.app.cavity.model.Bottle
import com.louis.app.cavity.model.BottleSize
import com.louis.app.cavity.model.County
import com.louis.app.cavity.model.Wine
import com.louis.app.cavity.model.WineColor
import kotlinx.coroutines.runBlocking
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

class WineOptionsFixtureRule : TestRule {
    var wineId = 0L
        private set
    var bottleId = 0L
        private set
    var countyId = 0L
        private set

    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            val database = TestDatabase.instance
            database.clearAllTables()
            runBlocking {
                countyId = database.countyDao().insertCounty(County(name = COUNTY_NAME, prefOrder = 0))
                wineId = database.wineDao().insertWine(
                    Wine(name = WINE_NAME, naming = WINE_NAMING, color = WineColor.RED,
                        cuvee = WINE_CUVEE, isOrganic = 0, imgPath = "", countyId = countyId)
                )
                bottleId = database.bottleDao().insertBottle(
                    Bottle(wineId = wineId, vintage = 2020, apogee = null, isFavorite = 0,
                        price = -1f, currency = "€", otherInfo = "", buyLocation = "",
                        buyDate = 0L, tastingTasteComment = "", bottleSize = BottleSize.NORMAL,
                        pdfPath = "", storageLocation = "", alcohol = null, consumed = 1)
                )
            }
            base.evaluate()
        }
    }

    companion object {
        const val COUNTY_NAME = "Région Options UI"
        const val WINE_NAME = "Vin Options UI"
        const val WINE_NAMING = "Appellation Options"
        const val WINE_CUVEE = "Cuvée Options"
    }
}
