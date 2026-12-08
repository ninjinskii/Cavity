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

class TastingFixtureRule : TestRule {
    var firstBottleId: Long = 0
        private set
    var secondBottleId: Long = 0
        private set
    var firstFriendId: Long = 0
        private set
    var secondFriendId: Long = 0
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
            val firstWineId = database.wineDao().insertWine(
                Wine(
                    name = FIRST_WINE_NAME,
                    naming = "Côtes-du-Rhône",
                    color = WineColor.RED,
                    cuvee = "Test UI",
                    isOrganic = 0,
                    imgPath = "",
                    countyId = countyId
                )
            )
            val secondWineId = database.wineDao().insertWine(
                Wine(
                    name = SECOND_WINE_NAME,
                    naming = "Sancerre",
                    color = WineColor.WHITE,
                    cuvee = "Test UI",
                    isOrganic = 0,
                    imgPath = "",
                    countyId = countyId
                )
            )

            firstBottleId = database.bottleDao().insertBottle(testBottle(firstWineId, 2020))
            secondBottleId = database.bottleDao().insertBottle(testBottle(secondWineId, 2021))
            firstFriendId = database.friendDao().insertFriend(
                Friend(name = FIRST_FRIEND_NAME, imgPath = "")
            )
            secondFriendId = database.friendDao().insertFriend(
                Friend(name = SECOND_FRIEND_NAME, imgPath = "")
            )
        }
    }

    private fun testBottle(wineId: Long, vintage: Int) = Bottle(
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
        consumed = 0
    )

    companion object {
        const val COUNTY_NAME = "Région UI Test"
        const val FIRST_WINE_NAME = "Bouteille UI Rouge"
        const val SECOND_WINE_NAME = "Bouteille UI Blanche"
        const val FIRST_FRIEND_NAME = "Alice UI"
        const val SECOND_FRIEND_NAME = "Bob UI"
    }
}
