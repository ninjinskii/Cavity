package com.louis.app.testcavity

import com.louis.app.cavity.domain.history.HistoryEntryType
import com.louis.app.cavity.model.Bottle
import com.louis.app.cavity.model.BottleSize
import com.louis.app.cavity.model.County
import com.louis.app.cavity.model.FReview
import com.louis.app.cavity.model.Friend
import com.louis.app.cavity.model.Grape
import com.louis.app.cavity.model.HistoryEntry
import com.louis.app.cavity.model.HistoryXFriend
import com.louis.app.cavity.model.QGrape
import com.louis.app.cavity.model.Review
import com.louis.app.cavity.model.Tag
import com.louis.app.cavity.model.TagXBottle
import com.louis.app.cavity.model.Wine
import com.louis.app.cavity.model.WineColor
import kotlinx.coroutines.runBlocking
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import java.util.Calendar

class EditBottleFixtureRule : TestRule {
    var bottleId: Long = 0
        private set
    var oldGrapeId: Long = 0
        private set
    var newGrapeId: Long = 0
        private set
    var oldReviewId: Long = 0
        private set
    var newReviewId: Long = 0
        private set
    var oldTagId: Long = 0
        private set
    var newTagId: Long = 0
        private set

    val originalVintage: Int = Calendar.getInstance().get(Calendar.YEAR) - 8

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
                    vintage = originalVintage,
                    apogee = originalVintage + 5,
                    isFavorite = 1,
                    price = ORIGINAL_PRICE,
                    currency = ORIGINAL_CURRENCY,
                    otherInfo = ORIGINAL_OTHER_INFORMATION,
                    buyLocation = ORIGINAL_BUY_LOCATION,
                    buyDate = PURCHASE_DATE,
                    tastingTasteComment = "",
                    bottleSize = BottleSize.NORMAL,
                    pdfPath = "",
                    storageLocation = "",
                    alcohol = ORIGINAL_ALCOHOL,
                    consumed = 0
                )
            )

            oldGrapeId = database.grapeDao().insertGrape(Grape(0, OLD_GRAPE_NAME))
            newGrapeId = database.grapeDao().insertGrape(Grape(0, NEW_GRAPE_NAME))
            database.qGrapeDao().insertQGrape(QGrape(bottleId, oldGrapeId, 100))

            oldReviewId = database.reviewDao().insertReview(
                Review(contestName = OLD_REVIEW_NAME, type = 0)
            )
            newReviewId = database.reviewDao().insertReview(
                Review(contestName = NEW_REVIEW_NAME, type = 1)
            )
            database.fReviewDao().insertFReview(FReview(bottleId, oldReviewId, 2))

            oldTagId = database.tagDao().insertTag(Tag(name = OLD_TAG_NAME))
            newTagId = database.tagDao().insertTag(Tag(name = NEW_TAG_NAME))
            database.tagXBottleDao().insertTagXBottle(TagXBottle(oldTagId, bottleId))

            val friendId = database.friendDao().insertFriend(
                Friend(name = FRIEND_NAME, imgPath = "")
            )
            val historyId = database.historyDao().insertEntry(
                HistoryEntry(
                    date = PURCHASE_DATE,
                    bottleId = bottleId,
                    comment = "",
                    type = HistoryEntryType.GIVEN_BY,
                    favorite = 0
                )
            )
            database.historyXFriendDao().insertHistoryXFriend(
                HistoryXFriend(historyId, friendId)
            )
        }
    }

    companion object {
        const val COUNTY_NAME = "Région édition UI"
        const val WINE_NAME = "Vin à modifier UI"
        const val WINE_NAMING = "Bourgogne"
        const val WINE_CUVEE = "Fixture édition"
        const val OLD_GRAPE_NAME = "Ancien cépage UI"
        const val NEW_GRAPE_NAME = "Nouveau cépage UI"
        const val OLD_REVIEW_NAME = "Ancien avis UI"
        const val NEW_REVIEW_NAME = "Nouvel avis UI"
        const val OLD_TAG_NAME = "Ancien tag UI"
        const val NEW_TAG_NAME = "Nouveau tag UI"
        const val FRIEND_NAME = "Donateur édition UI"
        const val ORIGINAL_BUY_LOCATION = "Ancien caviste UI"
        const val ORIGINAL_OTHER_INFORMATION = "Ancienne information UI"
        const val ORIGINAL_PRICE = 18.5f
        const val ORIGINAL_CURRENCY = "€"
        const val ORIGINAL_ALCOHOL = 12.0
        const val PURCHASE_DATE = 1_700_006_400_000L
    }
}
