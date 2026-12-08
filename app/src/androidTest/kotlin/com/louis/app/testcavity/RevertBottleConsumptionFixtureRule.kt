package com.louis.app.testcavity

import com.louis.app.cavity.domain.history.HistoryEntryType
import com.louis.app.cavity.model.Bottle
import com.louis.app.cavity.model.BottleSize
import com.louis.app.cavity.model.County
import com.louis.app.cavity.model.Friend
import com.louis.app.cavity.model.HistoryEntry
import com.louis.app.cavity.model.HistoryXFriend
import com.louis.app.cavity.model.Wine
import com.louis.app.cavity.model.WineColor
import kotlinx.coroutines.runBlocking
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

class RevertBottleConsumptionFixtureRule : TestRule {
    var wineId: Long = 0
        private set
    var bottleId: Long = 0
        private set
    var replenishmentHistoryId: Long = 0
        private set
    var consumptionHistoryId: Long = 0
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
            wineId = database.wineDao().insertWine(
                Wine(
                    name = WINE_NAME,
                    naming = WINE_NAMING,
                    color = WineColor.RED,
                    cuvee = WINE_CUVEE,
                    isOrganic = 0,
                    imgPath = "",
                    countyId = countyId,
                    hidden = 1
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
                    buyLocation = PURCHASE_LOCATION,
                    buyDate = PURCHASE_DATE,
                    tastingTasteComment = "",
                    bottleSize = BottleSize.NORMAL,
                    pdfPath = "",
                    storageLocation = "",
                    alcohol = null,
                    consumed = 1
                )
            )

            replenishmentHistoryId = database.historyDao().insertEntry(
                HistoryEntry(
                    date = PURCHASE_DATE,
                    bottleId = bottleId,
                    comment = "",
                    type = HistoryEntryType.ADD,
                    favorite = 0
                )
            )
            consumptionHistoryId = database.historyDao().insertEntry(
                HistoryEntry(
                    date = CONSUMPTION_DATE,
                    bottleId = bottleId,
                    comment = CONSUMPTION_COMMENT,
                    type = HistoryEntryType.REMOVE,
                    favorite = 0
                )
            )
            val friendId = database.friendDao().insertFriend(
                Friend(name = FRIEND_NAME, imgPath = "")
            )
            database.historyXFriendDao().insertHistoryXFriend(
                HistoryXFriend(consumptionHistoryId, friendId)
            )
        }
    }

    companion object {
        const val COUNTY_NAME = "Région retour en stock UI"
        const val WINE_NAME = "Cuvée retour en stock UI"
        const val WINE_NAMING = "Côtes-du-Rhône"
        const val WINE_CUVEE = "Parcours annulation"
        const val VINTAGE = 2020
        const val PURCHASE_LOCATION = "Caviste du parcours UI"
        const val FRIEND_NAME = "Ami consommation annulée UI"
        const val CONSUMPTION_COMMENT = "Consommation à annuler UI"
        const val PURCHASE_DATE = 1_700_006_400_000L
        const val CONSUMPTION_DATE = 1_730_006_400_000L
    }
}
