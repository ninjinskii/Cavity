package com.louis.app.testcavity

import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isChecked
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.filters.LargeTest
import com.louis.app.cavity.R
import com.louis.app.cavity.model.WineColor
import com.louis.app.cavity.ui.ActivityMain
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

@LargeTest
class CreateWineJourneyTest {
    private val fixture = InventoryFixtureRule(seedWine = false)
    private val activity = ActivityScenarioRule(ActivityMain::class.java)

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(fixture)
        .around(notificationPermissionRule())
        .around(activity)

    @Test
    fun createWine_withIdentificationAndAttributes_displaysItOnHome() {
        onView(allOf(withId(R.id.fab), isDisplayed())).perform(click())

        eventually("the county to appear in the wine form") {
            onView(allOf(withText(InventoryFixtureRule.COUNTY_NAME), isDisplayed()))
                .perform(click())
        }

        onView(withId(R.id.name)).perform(scrollTo(), replaceText(WINE_NAME))
        onView(withId(R.id.naming)).perform(scrollTo(), replaceText(WINE_NAMING))
        onView(withId(R.id.cuvee)).perform(scrollTo(), replaceText(WINE_CUVEE))
        closeSoftKeyboard()

        onView(withId(R.id.colorWhite)).perform(scrollTo(), click())
            .check(matches(isChecked()))
        onView(withId(R.id.organicWine)).perform(scrollTo(), click())
            .check(matches(isChecked()))
        onView(withId(R.id.submitAddWine)).perform(scrollTo(), click())

        assertWineIsDisplayedOnHome()
        assertWineWasPersisted()
    }

    private fun assertWineIsDisplayedOnHome() {
        eventually("the created wine to appear on home") {
            onView(allOf(withId(R.id.wineList), isDisplayed())).check(
                matches(
                    allOf(
                        hasDescendant(allOf(withId(R.id.wineName), withText(WINE_NAME))),
                        hasDescendant(allOf(withId(R.id.wineNaming), withText(WINE_NAMING))),
                        hasDescendant(allOf(withId(R.id.cuvee), withText(WINE_CUVEE))),
                        hasDescendant(allOf(withId(R.id.bottlesCount), withText("0")))
                    )
                )
            )
        }
    }

    private fun assertWineWasPersisted() {
        eventually("the wine transaction to complete") {
            assertEquals(1, runBlocking {
                TestDatabase.instance.wineDao().getAllWinesNotLive().size
            })
        }

        runBlocking {
            val wine = TestDatabase.instance.wineDao().getAllWinesNotLive().single()
            assertEquals(WINE_NAME, wine.name)
            assertEquals(WINE_NAMING, wine.naming)
            assertEquals(WINE_CUVEE, wine.cuvee)
            assertEquals(WineColor.WHITE, wine.color)
            assertEquals(1, wine.isOrganic)
            assertEquals("", wine.imgPath)
            assertEquals(fixture.countyId, wine.countyId)
            assertEquals(0, wine.hidden)
        }
    }

    companion object {
        private const val WINE_NAME = "Château Espresso"
        private const val WINE_NAMING = "Saint-Émilion"
        private const val WINE_CUVEE = "Cuvée Interface"
    }
}
