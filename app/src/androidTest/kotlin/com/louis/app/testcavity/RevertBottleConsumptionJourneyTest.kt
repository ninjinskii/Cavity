package com.louis.app.testcavity

import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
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
import com.louis.app.cavity.domain.history.HistoryEntryType
import com.louis.app.cavity.ui.ActivityMain
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.not
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

@LargeTest
class RevertBottleConsumptionJourneyTest {
    private val fixture = RevertBottleConsumptionFixtureRule()
    private val activity = ActivityScenarioRule(ActivityMain::class.java)

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(fixture)
        .around(notificationPermissionRule())
        .around(activity)

    @Test
    fun cancelConsumption_restoresBottleAndWineWhileKeepingPurchaseHistory() {
        openConsumedBottleFromHistory()
        cancelConsumption()
        assertBottleIsBackInStock()
        assertHistoryOnlyKeepsPurchase()
        assertRestorationWasPersisted()
    }

    private fun openConsumedBottleFromHistory() {
        onView(withId(R.id.drawer)).perform(DrawerActions.open())
        onView(withId(R.id.navView)).perform(
            NavigationViewActions.navigateTo(R.id.history_dest)
        )
        eventually("the consumption history entry to appear") {
            onView(allOf(withId(R.id.historyEntryList), isDisplayed())).check(
                matches(
                    allOf(
                        hasDescendant(withText(RevertBottleConsumptionFixtureRule.WINE_NAME)),
                        hasDescendant(
                            withText(RevertBottleConsumptionFixtureRule.CONSUMPTION_COMMENT)
                        )
                    )
                )
            )
        }

        clickRecyclerItemWithText(
            R.id.historyEntryList,
            RevertBottleConsumptionFixtureRule.CONSUMPTION_COMMENT
        )
        eventually("the history details to appear") {
            onView(allOf(withId(R.id.buttonShowBottle), isDisplayed()))
                .check(matches(isDisplayed()))
        }
        onView(allOf(withId(R.id.buttonShowBottle), isDisplayed())).perform(click())

        eventually("the consumed bottle details to appear") {
            onView(allOf(withId(R.id.bottleName), isDisplayed())).check(
                matches(withText(RevertBottleConsumptionFixtureRule.WINE_NAME))
            )
            onView(allOf(withId(R.id.warningBanner), isDisplayed())).check(
                matches(hasDescendant(withText(R.string.consumed)))
            )
        }
    }

    private fun cancelConsumption() {
        onView(allOf(withId(R.id.buttonRevertConsumption), isDisplayed()))
            .perform(click())
    }

    private fun assertBottleIsBackInStock() {
        eventually("the bottle to return to available stock") {
            onView(withId(R.id.warningBanner)).check(matches(not(isDisplayed())))
            onView(allOf(withId(R.id.buttonGroupInteract), isDisplayed()))
                .check(matches(isDisplayed()))
            onView(allOf(withText(R.string.back_in_stock), isDisplayed()))
                .check(matches(isDisplayed()))
        }
    }

    private fun assertHistoryOnlyKeepsPurchase() {
        onView(allOf(withId(R.id.backButton), isDisplayed())).perform(click())

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val purchaseLabel = context.getString(
            R.string.buyed_at,
            RevertBottleConsumptionFixtureRule.PURCHASE_LOCATION
        )
        eventually("history to only retain the purchase entry") {
            onView(allOf(withId(R.id.historyEntryList), isDisplayed())).check(
                matches(
                    allOf(
                        hasDescendant(withText(RevertBottleConsumptionFixtureRule.WINE_NAME)),
                        hasDescendant(withText(purchaseLabel)),
                        not(
                            hasDescendant(
                                withText(RevertBottleConsumptionFixtureRule.CONSUMPTION_COMMENT)
                            )
                        )
                    )
                )
            )
        }
    }

    private fun assertRestorationWasPersisted() {
        eventually("the restored bottle state to be persisted") {
            runBlocking {
                val database = TestDatabase.instance
                val bottle = database.bottleDao().getBottleByIdNotLive(fixture.bottleId)
                val wine = database.wineDao().getWineByIdNotLive(fixture.wineId)
                val entries = database.historyDao().getAllEntriesNotPagedNotLive()
                val friendLinks = database.historyXFriendDao().getAllHistoryXFriendsNotLive()

                assertEquals(0, bottle.consumed)
                assertNull(bottle.tastingId)
                assertFalse(wine.hidden == 1)
                assertEquals(1, entries.size)
                assertEquals(fixture.replenishmentHistoryId, entries.single().id)
                assertEquals(HistoryEntryType.ADD, entries.single().type)
                assertFalse(entries.any { it.id == fixture.consumptionHistoryId })
                assertEquals(0, friendLinks.size)
            }
        }
    }
}
