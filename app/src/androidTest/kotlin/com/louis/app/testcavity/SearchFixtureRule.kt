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

class SearchFixtureRule : TestRule {
    var matchingBottleId: Long = 0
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
            val matchingWineId = database.wineDao().insertWine(
                testWine(
                    name = MATCHING_WINE_NAME,
                    naming = MATCHING_WINE_NAMING,
                    cuvee = MATCHING_WINE_CUVEE,
                    color = WineColor.RED,
                    countyId = countyId
                )
            )
            val otherWineId = database.wineDao().insertWine(
                testWine(
                    name = OTHER_WINE_NAME,
                    naming = OTHER_WINE_NAMING,
                    cuvee = "Brume UI",
                    color = WineColor.WHITE,
                    countyId = countyId
                )
            )
            val consumedWineId = database.wineDao().insertWine(
                testWine(
                    name = CONSUMED_WINE_NAME,
                    naming = "Vin de France",
                    cuvee = "Archive UI",
                    color = WineColor.RED,
                    countyId = countyId
                )
            )

            matchingBottleId = database.bottleDao().insertBottle(
                testBottle(matchingWineId, MATCHING_VINTAGE, consumed = false)
            )
            database.bottleDao().insertBottle(
                testBottle(otherWineId, OTHER_VINTAGE, consumed = false)
            )
            database.bottleDao().insertBottle(
                testBottle(consumedWineId, CONSUMED_VINTAGE, consumed = true)
            )
        }
    }

    private fun testWine(
        name: String,
        naming: String,
        cuvee: String,
        color: WineColor,
        countyId: Long
    ) = Wine(
        name = name,
        naming = naming,
        color = color,
        cuvee = cuvee,
        isOrganic = 0,
        imgPath = "",
        countyId = countyId
    )

    private fun testBottle(wineId: Long, vintage: Int, consumed: Boolean) = Bottle(
        wineId = wineId,
        vintage = vintage,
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
        consumed = if (consumed) 1 else 0
    )

    companion object {
        const val COUNTY_NAME = "Région Recherche UI"
        const val SEARCH_QUERY = "Aurore"

        const val MATCHING_WINE_NAME = "Château Aurore"
        const val MATCHING_WINE_NAMING = "Bordeaux"
        const val MATCHING_WINE_CUVEE = "Parcelle UI"
        const val MATCHING_VINTAGE = 2018

        const val OTHER_WINE_NAME = "Clos des Brumes"
        const val OTHER_WINE_NAMING = "Bourgogne"
        const val OTHER_VINTAGE = 2021

        const val CONSUMED_WINE_NAME = "Aurore Ancienne"
        const val CONSUMED_VINTAGE = 2016
    }
}
