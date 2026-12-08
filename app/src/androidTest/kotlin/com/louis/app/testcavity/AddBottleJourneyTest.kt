package com.louis.app.testcavity

import androidx.recyclerview.widget.RecyclerView
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isChecked
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.filters.LargeTest
import com.google.android.material.datepicker.MaterialDatePicker
import com.louis.app.cavity.R
import com.louis.app.cavity.domain.history.HistoryEntryType
import com.louis.app.cavity.model.BottleSize
import com.louis.app.cavity.ui.ActivityMain
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import java.util.Calendar
import java.util.TimeZone

@LargeTest
class AddBottleJourneyTest {
    private val fixture = InventoryFixtureRule(seedWine = true)
    private val activity = ActivityScenarioRule(ActivityMain::class.java)

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(fixture)
        .around(notificationPermissionRule())
        .around(activity)

    @Test
    fun addBottle_withPurchaseAndBottleDetails_displaysItForItsWine() {
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)
        val vintage = currentYear - 3
        val apogee = currentYear + 4
        val purchaseDate = purchaseDateInCurrentMonth()

        eventually("the seeded wine to appear on home") {
            clickRecyclerItemWithText(R.id.wineList, InventoryFixtureRule.SEEDED_WINE_NAME)
        }

        fillPurchaseStep(vintage, apogee, purchaseDate)
        goToNextStep(R.id.grapeTitle)
        goToNextStep(R.id.reviewTitle)
        fillOtherInformationStep()

        assertBottleCountOnHome()
        assertBottleDetailsAreDisplayed(vintage)
        assertBottleWasPersisted(vintage, apogee, purchaseDate)
    }

    private fun fillPurchaseStep(vintage: Int, apogee: Int, purchaseDate: Long) {
        eventually("the bottle purchase form to appear") {
            onView(allOf(withId(R.id.vintage), isDisplayed()))
                .perform(setNumberPickerValue(vintage))
        }
        onView(withId(R.id.apogee)).perform(scrollTo(), setNumberPickerValue(apogee))
        onView(withId(R.id.count)).perform(scrollTo(), replaceText("1"))
        onView(withId(R.id.price)).perform(scrollTo(), replaceText(BOTTLE_PRICE.toString()))
        onView(withId(R.id.currency)).perform(scrollTo(), replaceText(CURRENCY))
        onView(withId(R.id.buyLocation)).perform(scrollTo(), replaceText(BUY_LOCATION))
        closeSoftKeyboard()

        onView(withId(R.id.buyDate)).perform(scrollTo(), click())
        onView(
            allOf(
                withId(com.google.android.material.R.id.month_grid),
                isDisplayed()
            )
        ).perform(selectCalendarDay(purchaseDate))
        onView(withId(com.google.android.material.R.id.confirm_button)).perform(click())

        onView(allOf(withId(R.id.next), isDisplayed())).perform(click())
    }

    private fun goToNextStep(stepTitleId: Int) {
        eventually("step $stepTitleId to appear") {
            onView(allOf(withId(stepTitleId), isDisplayed())).check(matches(isDisplayed()))
        }
        onView(allOf(withId(R.id.next), isDisplayed())).perform(click())
    }

    private fun fillOtherInformationStep() {
        eventually("the bottle information form to appear") {
            onView(allOf(withId(R.id.otherInfoTitle), isDisplayed()))
                .check(matches(isDisplayed()))
        }

        onView(withId(R.id.alcohol)).perform(scrollTo(), replaceText(ALCOHOL.toString()))
        onView(withId(R.id.otherInfo)).perform(scrollTo(), replaceText(OTHER_INFORMATION))
        closeSoftKeyboard()
        onView(withId(R.id.rbMagnum)).perform(scrollTo(), click())
            .check(matches(isChecked()))
        onView(withId(R.id.addToFavorite)).perform(scrollTo(), click())
            .check(matches(isChecked()))
        onView(allOf(withId(R.id.next), isDisplayed())).perform(click())
    }

    private fun assertBottleCountOnHome() {
        eventually("the wine bottle count to become one") {
            onView(allOf(withId(R.id.wineList), isDisplayed())).check(
                matches(
                    allOf(
                        hasDescendant(withText(InventoryFixtureRule.SEEDED_WINE_NAME)),
                        hasDescendant(allOf(withId(R.id.bottlesCount), withText("1")))
                    )
                )
            )
        }
    }

    private fun assertBottleDetailsAreDisplayed(vintage: Int) {
        onView(allOf(withId(R.id.wineList), isDisplayed())).perform(
            RecyclerViewActions.actionOnItem<RecyclerView.ViewHolder>(
                hasDescendant(withText(InventoryFixtureRule.SEEDED_WINE_NAME)),
                click()
            )
        )

        eventually("the created bottle details to appear") {
            onView(allOf(withId(R.id.bottleName), isDisplayed()))
                .check(matches(withText(InventoryFixtureRule.SEEDED_WINE_NAME)))
            onView(withId(R.id.bottlesList)).check(
                matches(hasDescendant(withText(vintage.toString())))
            )
            onView(withId(R.id.buyLocation)).check(
                matches(hasDescendant(withText(BUY_LOCATION)))
            )
            onView(withId(R.id.favorite)).check(matches(isChecked()))
        }
    }

    private fun assertBottleWasPersisted(vintage: Int, apogee: Int, purchaseDate: Long) {
        eventually("the bottle transaction to complete") {
            assertEquals(1, runBlocking {
                TestDatabase.instance.bottleDao().getAllBottlesNotLive().size
            })
        }

        runBlocking {
            val database = TestDatabase.instance
            val bottle = database.bottleDao().getAllBottlesNotLive().single()
            val historyEntry = database.historyDao().getAllEntriesNotPagedNotLive().single()

            assertEquals(fixture.wineId, bottle.wineId)
            assertEquals(vintage, bottle.vintage)
            assertEquals(apogee, bottle.apogee)
            assertEquals(1, bottle.isFavorite)
            assertEquals(BOTTLE_PRICE, bottle.price, 0f)
            assertEquals(CURRENCY, bottle.currency)
            assertEquals(OTHER_INFORMATION, bottle.otherInfo)
            assertEquals(BUY_LOCATION, bottle.buyLocation)
            assertEquals(purchaseDate, bottle.buyDate)
            assertEquals(BottleSize.MAGNUM, bottle.bottleSize)
            assertEquals("", bottle.pdfPath)
            assertEquals("", bottle.storageLocation)
            assertEquals(ALCOHOL, bottle.alcohol)
            assertEquals(0, bottle.consumed)
            assertNull(bottle.tastingId)

            assertEquals(bottle.id, historyEntry.bottleId)
            assertEquals(purchaseDate, historyEntry.date)
            assertEquals(HistoryEntryType.ADD, historyEntry.type)
        }
    }

    private fun purchaseDateInCurrentMonth(): Long {
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).run {
            timeInMillis = MaterialDatePicker.todayInUtcMilliseconds()
            if (get(Calendar.DAY_OF_MONTH) == 1) add(Calendar.DAY_OF_MONTH, 1)
            else add(Calendar.DAY_OF_MONTH, -1)
            timeInMillis
        }
    }

    companion object {
        private const val BOTTLE_PRICE = 24.5f
        private const val CURRENCY = "€"
        private const val BUY_LOCATION = "Caviste Espresso"
        private const val ALCOHOL = 13.5
        private const val OTHER_INFORMATION = "Bouteille créée par le test UI"
    }
}
