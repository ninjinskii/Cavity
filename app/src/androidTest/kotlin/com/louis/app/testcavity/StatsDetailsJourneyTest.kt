package com.louis.app.testcavity

import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.DrawerActions
import androidx.test.espresso.contrib.NavigationViewActions
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.filters.LargeTest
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
class StatsDetailsJourneyTest {
    private val fixture = HistoryStatsFixtureRule()
    private val activity = ActivityScenarioRule(ActivityMain::class.java)

    @get:Rule val rules: RuleChain = RuleChain.outerRule(fixture)
        .around(notificationPermissionRule()).around(activity)

    @Test
    fun openCountyStatistic_thenStockBottleDetails_preservesInventory() {
        onView(withId(R.id.drawer)).perform(DrawerActions.open())
        onView(withId(R.id.navView)).perform(
            NavigationViewActions.navigateTo(R.id.stats_dest)
        )
        eventually("county statistic to appear") {
            onView(allOf(withId(R.id.statDetailsList), isDisplayed())).check(
                matches(hasDescendant(withText(HistoryStatsFixtureRule.COUNTY_NAME))))
        }
        clickRecyclerItemWithText(R.id.statDetailsList, HistoryStatsFixtureRule.COUNTY_NAME)

        eventually("stock bottle in statistic details") {
            onView(allOf(withId(R.id.bottleList), isDisplayed())).check(matches(allOf(
                hasDescendant(withText(HistoryStatsFixtureRule.WINE_NAME)),
                hasDescendant(withText(HistoryStatsFixtureRule.STOCK_VINTAGE.toString())),
                not(hasDescendant(withText(HistoryStatsFixtureRule.CONSUMED_VINTAGE.toString())))
            )))
        }
        clickRecyclerItemWithText(R.id.bottleList, HistoryStatsFixtureRule.WINE_NAME)
        eventually("bottle details to appear") {
            onView(allOf(withId(R.id.bottleName), isDisplayed())).check(
                matches(withText(HistoryStatsFixtureRule.WINE_NAME)))
            onView(withId(R.id.bottlesList)).check(matches(
                hasDescendant(withText(HistoryStatsFixtureRule.STOCK_VINTAGE.toString()))))
        }
        runBlocking {
            val bottles = TestDatabase.instance.bottleDao().getAllBottlesNotLive()
            assertEquals(2, bottles.size)
            assertEquals(0, bottles.single { it.id == fixture.stockBottleId }.consumed)
            assertEquals(1, bottles.single { it.id == fixture.consumedBottleId }.consumed)
        }
    }
}
