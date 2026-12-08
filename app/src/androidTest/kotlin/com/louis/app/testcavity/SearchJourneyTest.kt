package com.louis.app.testcavity

import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.pressImeActionButton
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.DrawerActions
import androidx.test.espresso.contrib.NavigationViewActions
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isNotChecked
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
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
class SearchJourneyTest {
    private val fixture = SearchFixtureRule()
    private val activity = ActivityScenarioRule(ActivityMain::class.java)

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(fixture)
        .around(notificationPermissionRule())
        .around(activity)

    @Test
    fun searchAvailableBottle_openDetailsAndClearQuery_restoresAvailableBottles() {
        openSearch()
        assertInitialAvailableBottles()

        submitSearch(SearchFixtureRule.SEARCH_QUERY)
        assertMatchingBottleOnly()

        clickRecyclerItemWithText(R.id.bottleList, SearchFixtureRule.MATCHING_WINE_NAME)
        assertMatchingBottleDetails()

        onView(allOf(withId(R.id.backButton), isDisplayed())).perform(click())
        assertSearchIsStillFiltered()

        submitSearch(UNKNOWN_QUERY)
        assertEmptySearch()

        submitSearch("")
        assertInitialAvailableBottles()
        assertDatabaseWasNotChanged()
    }

    private fun openSearch() {
        onView(withId(R.id.drawer)).perform(DrawerActions.open())
        onView(withId(R.id.navView)).perform(
            NavigationViewActions.navigateTo(R.id.search_dest)
        )
    }

    private fun submitSearch(query: String) {
        eventually("the search field to become available") {
            try {
                onView(allOf(withId(R.id.searchView), isDisplayed()))
                    .check(matches(isDisplayed()))
            } catch (_: AssertionError) {
                onView(allOf(withId(R.id.searchButton), isDisplayed(), isNotChecked()))
                    .perform(click())
                onView(allOf(withId(R.id.searchView), isDisplayed()))
                    .check(matches(isDisplayed()))
            } catch (_: RuntimeException) {
                onView(allOf(withId(R.id.searchButton), isDisplayed(), isNotChecked()))
                    .perform(click())
                onView(allOf(withId(R.id.searchView), isDisplayed()))
                    .check(matches(isDisplayed()))
            }
        }
        onView(allOf(withId(R.id.searchView), isDisplayed()))
            .perform(replaceText(query), pressImeActionButton())
    }

    private fun assertInitialAvailableBottles() {
        eventually("the two available bottles to appear") {
            assertResultCount(2)
            onView(allOf(withId(R.id.bottleList), isDisplayed())).check(
                matches(
                    allOf(
                        hasDescendant(withText(SearchFixtureRule.MATCHING_WINE_NAME)),
                        hasDescendant(withText(SearchFixtureRule.OTHER_WINE_NAME)),
                        not(hasDescendant(withText(SearchFixtureRule.CONSUMED_WINE_NAME)))
                    )
                )
            )
        }
    }

    private fun assertMatchingBottleOnly() {
        eventually("only the matching available bottle to remain") {
            assertResultCount(1)
            assertCurrentQuery(SearchFixtureRule.SEARCH_QUERY)
            onView(allOf(withId(R.id.bottleList), isDisplayed())).check(
                matches(
                    allOf(
                        hasDescendant(withText(SearchFixtureRule.MATCHING_WINE_NAME)),
                        hasDescendant(withText(SearchFixtureRule.MATCHING_WINE_NAMING)),
                        hasDescendant(withText(SearchFixtureRule.MATCHING_VINTAGE.toString())),
                        not(hasDescendant(withText(SearchFixtureRule.OTHER_WINE_NAME))),
                        not(hasDescendant(withText(SearchFixtureRule.CONSUMED_WINE_NAME)))
                    )
                )
            )
        }
    }

    private fun assertMatchingBottleDetails() {
        eventually("the matching bottle details to appear") {
            onView(allOf(withId(R.id.bottleName), isDisplayed()))
                .check(matches(withText(SearchFixtureRule.MATCHING_WINE_NAME)))
            onView(withId(R.id.bottlesList)).check(
                matches(hasDescendant(withText(SearchFixtureRule.MATCHING_VINTAGE.toString())))
            )
            onView(withId(R.id.cuvee)).check(
                matches(hasDescendant(withText(SearchFixtureRule.MATCHING_WINE_CUVEE)))
            )
        }
    }

    private fun assertSearchIsStillFiltered() {
        eventually("the filtered search to be restored") {
            assertResultCount(1)
            assertCurrentQuery(SearchFixtureRule.SEARCH_QUERY)
            onView(withId(R.id.bottleList)).check(
                matches(hasDescendant(withText(SearchFixtureRule.MATCHING_WINE_NAME)))
            )
        }
    }

    private fun assertEmptySearch() {
        eventually("the empty search state to appear") {
            assertResultCount(0)
            assertCurrentQuery(UNKNOWN_QUERY)
            onView(allOf(withId(R.id.emptyState), isDisplayed())).check(matches(isDisplayed()))
        }
    }

    private fun assertResultCount(count: Int) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val expected = context.resources.getQuantityString(R.plurals.matching_wines, count, count)
        onView(allOf(withId(R.id.matchingWines), isDisplayed()))
            .check(matches(withContentDescription(expected)))
    }

    private fun assertCurrentQuery(query: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val expected = context.getString(R.string.query_feedback, query)
        onView(allOf(withId(R.id.currentQuery), isDisplayed()))
            .check(matches(withText(expected)))
    }

    private fun assertDatabaseWasNotChanged() {
        runBlocking {
            val bottles = TestDatabase.instance.bottleDao().getAllBottlesNotLive()
            assertEquals(3, bottles.size)
            assertEquals(1, bottles.count { it.consumed == 1 })
            assertEquals(
                fixture.matchingBottleId,
                bottles.single { it.vintage == SearchFixtureRule.MATCHING_VINTAGE }.id
            )
        }
    }

    companion object {
        private const val UNKNOWN_QUERY = "Recherche sans résultat UI"
    }
}
