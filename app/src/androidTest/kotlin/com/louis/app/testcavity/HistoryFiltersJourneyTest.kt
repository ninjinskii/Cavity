package com.louis.app.testcavity

import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.swipeLeft
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.DrawerActions
import androidx.test.espresso.contrib.NavigationViewActions
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.louis.app.cavity.R
import com.louis.app.cavity.ui.ActivityMain
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.not
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

@LargeTest
class HistoryFiltersJourneyTest {
    private val fixture = HistoryStatsFixtureRule()
    private val activity = ActivityScenarioRule(ActivityMain::class.java)

    @get:Rule val rules: RuleChain = RuleChain.outerRule(fixture)
        .around(notificationPermissionRule()).around(activity)

    @Test
    fun filterHistory_byReplenishmentConsumptionAndFavorite_restoresAllEntries() {
        val purchaseLabel = InstrumentationRegistry.getInstrumentation().targetContext
            .getString(R.string.buyed_at, HistoryStatsFixtureRule.PURCHASE_LOCATION)

        onView(withId(R.id.drawer)).perform(DrawerActions.open())
        onView(withId(R.id.navView)).perform(
            NavigationViewActions.navigateTo(R.id.history_dest)
        )
        assertEntries(purchaseLabel,
            HistoryStatsFixtureRule.CONSUMPTION_COMMENT)

        onView(allOf(withId(R.id.chipReplenishments), isDisplayed())).perform(click())
        assertEntries(purchaseLabel,
            absent = HistoryStatsFixtureRule.CONSUMPTION_COMMENT)

        onView(allOf(withId(R.id.chipComsumptions), isDisplayed())).perform(click())
        assertEntries(HistoryStatsFixtureRule.CONSUMPTION_COMMENT,
            absent = purchaseLabel)

        onView(withId(R.id.filterScrollView)).perform(swipeLeft())
        onView(allOf(withId(R.id.chipFavorites), isDisplayed())).perform(click())
        assertEntries(HistoryStatsFixtureRule.CONSUMPTION_COMMENT,
            absent = purchaseLabel)

        onView(allOf(withId(R.id.chipFavorites), isDisplayed())).perform(click())
        assertEntries(purchaseLabel,
            HistoryStatsFixtureRule.CONSUMPTION_COMMENT)

        runBlocking {
            val entries = TestDatabase.instance.historyDao().getAllEntriesNotPagedNotLive()
            assertEquals(2, entries.size)
            assertEquals(setOf(fixture.stockBottleId, fixture.consumedBottleId),
                entries.map { it.bottleId }.toSet())
            assertEquals(1, entries.single {
                it.comment == HistoryStatsFixtureRule.CONSUMPTION_COMMENT
            }.favorite)
        }
    }

    private fun assertEntries(vararg present: String, absent: String? = null) {
        eventually("history filter results") {
            onView(allOf(withId(R.id.historyEntryList), isDisplayed())).check(matches(allOf(
                *present.map { hasDescendant(withText(it)) }.toTypedArray(),
                *(if (absent == null) emptyArray() else arrayOf(not(hasDescendant(withText(absent)))))
            )))
        }
    }
}
