package com.louis.app.testcavity

import com.louis.app.cavity.model.Bottle
import com.louis.app.cavity.model.BottleSize
import com.louis.app.cavity.model.County
import com.louis.app.cavity.model.Friend
import com.louis.app.cavity.model.Tasting
import com.louis.app.cavity.model.TastingAction
import com.louis.app.cavity.model.TastingXFriend
import com.louis.app.cavity.model.Wine
import com.louis.app.cavity.model.WineColor
import kotlinx.coroutines.runBlocking
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

class CompleteTastingFixtureRule : TestRule {
    var tastingId: Long = 0
        private set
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
                testWine(FIRST_WINE_NAME, "Cotes-du-Rhone", WineColor.RED, countyId)
            )
            val secondWineId = database.wineDao().insertWine(
                testWine(SECOND_WINE_NAME, "Sancerre", WineColor.WHITE, countyId)
            )

            tastingId = database.tastingDao().insertTasting(
                Tasting(
                    date = TASTING_DATE,
                    isMidday = false,
                    opportunity = TASTING_NAME,
                    done = false
                )
            )
            firstBottleId = database.bottleDao().insertBottle(
                testBottle(firstWineId, FIRST_VINTAGE, FIRST_INITIAL_COMMENT)
            )
            secondBottleId = database.bottleDao().insertBottle(
                testBottle(secondWineId, SECOND_VINTAGE, SECOND_INITIAL_COMMENT)
            )

            firstFriendId = database.friendDao().insertFriend(
                Friend(name = FIRST_FRIEND_NAME, imgPath = "")
            )
            secondFriendId = database.friendDao().insertFriend(
                Friend(name = SECOND_FRIEND_NAME, imgPath = "")
            )
            database.tastingXFriendDao().insertTastingXFriends(
                listOf(
                    TastingXFriend(tastingId, firstFriendId),
                    TastingXFriend(tastingId, secondFriendId)
                )
            )
            database.tastingActionDao().insertTastingActions(
                listOf(
                    TastingAction(
                        id = 0,
                        type = TastingAction.Action.SET_TO_FRIDGE,
                        bottleId = firstBottleId,
                        done = 0
                    ),
                    TastingAction(
                        id = 0,
                        type = TastingAction.Action.UNCORK,
                        bottleId = secondBottleId,
                        done = 0
                    )
                )
            )
        }
    }

    private fun testWine(name: String, naming: String, color: WineColor, countyId: Long) = Wine(
        name = name,
        naming = naming,
        color = color,
        cuvee = "Test UI",
        isOrganic = 0,
        imgPath = "",
        countyId = countyId
    )

    private fun testBottle(wineId: Long, vintage: Int, comment: String) = Bottle(
        wineId = wineId,
        vintage = vintage,
        apogee = null,
        isFavorite = 0,
        price = -1f,
        currency = "EUR",
        otherInfo = "",
        buyLocation = "",
        buyDate = 0L,
        tastingTasteComment = comment,
        bottleSize = BottleSize.NORMAL,
        pdfPath = "",
        storageLocation = "",
        alcohol = null,
        consumed = 0,
        tastingId = tastingId
    )

    companion object {
        const val COUNTY_NAME = "Region degustation UI"
        const val TASTING_NAME = "Degustation a terminer UI"
        const val FIRST_WINE_NAME = "Syrah de degustation UI"
        const val SECOND_WINE_NAME = "Sauvignon de degustation UI"
        const val FIRST_FRIEND_NAME = "Alice degustation UI"
        const val SECOND_FRIEND_NAME = "Bob degustation UI"
        const val FIRST_INITIAL_COMMENT = "Commentaire initial rouge"
        const val SECOND_INITIAL_COMMENT = "Commentaire conserve blanc"
        const val UPDATED_COMMENT = "Souple, epice et tres equilibre"
        const val FIRST_VINTAGE = 2020
        const val SECOND_VINTAGE = 2021
        const val TASTING_DATE = 1_900_000_000_000L
    }
}
