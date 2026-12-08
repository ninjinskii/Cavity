package com.louis.app.testcavity

import com.louis.app.cavity.model.Bottle
import com.louis.app.cavity.model.BottleSize
import com.louis.app.cavity.model.County
import com.louis.app.cavity.model.Friend
import com.louis.app.cavity.model.Wine
import com.louis.app.cavity.model.WineColor
import kotlinx.coroutines.runBlocking
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

class BottleConsumptionFixtureRule : TestRule {
    var bottleId: Long = 0
        private set
    var friendId: Long = 0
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

            bottleId = database.bottleDao().insertBottle(
                Bottle(
                    wineId = wineId,
                    vintage = VINTAGE,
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
                    consumed = 0
                )
            )
            friendId = database.friendDao().insertFriend(
                Friend(name = FRIEND_NAME, imgPath = "")
            )
        }
    }

    companion object {
        const val COUNTY_NAME = "Région Consommation UI"
        const val WINE_NAME = "Cuvée Parcours Consommation"
        const val WINE_NAMING = "Saint-Émilion"
        const val WINE_CUVEE = "Automatisation UI"
        const val VINTAGE = 2019
        const val FRIEND_NAME = "Camille Consommation UI"
        const val TASTING_COMMENT = "Souple, fruité et prêt à boire."
    }
}
