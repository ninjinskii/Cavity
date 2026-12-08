package com.louis.app.testcavity

import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.longClick
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isChecked
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withParent
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.filters.LargeTest
import androidx.recyclerview.widget.RecyclerView
import com.louis.app.cavity.R
import com.louis.app.cavity.model.WineColor
import com.louis.app.cavity.ui.ActivityMain
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.not
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

@LargeTest
class WineOptionsJourneyTest {
    private val fixture = WineOptionsFixtureRule()
    private val activity = ActivityScenarioRule(ActivityMain::class.java)

    @get:Rule val rules: RuleChain = RuleChain.outerRule(fixture)
        .around(notificationPermissionRule()).around(activity)

    @Test
    fun editWine_fromOptions_updatesHomeAndExistingWine() {
        openOptions(WineOptionsFixtureRule.WINE_NAME)
        onView(allOf(withId(R.id.editWine), isDisplayed())).perform(click())
        eventually("wine edit form to load") {
            onView(withId(R.id.name)).check(matches(withText(WineOptionsFixtureRule.WINE_NAME)))
        }
        onView(withId(R.id.name)).perform(scrollTo(), replaceText(UPDATED_NAME))
        onView(withId(R.id.naming)).perform(scrollTo(), replaceText(UPDATED_NAMING))
        onView(withId(R.id.cuvee)).perform(scrollTo(), replaceText(UPDATED_CUVEE))
        closeSoftKeyboard()
        onView(withId(R.id.colorWhite)).perform(scrollTo(), click()).check(matches(isChecked()))
        onView(withId(R.id.organicWine)).perform(scrollTo(), click()).check(matches(isChecked()))
        onView(withId(R.id.submitAddWine)).perform(scrollTo(), click())

        eventually("updated wine to appear on home") {
            onView(allOf(withId(R.id.wineList), isDisplayed())).check(matches(allOf(
                hasDescendant(withText(UPDATED_NAME)),
                hasDescendant(withText(UPDATED_NAMING)),
                hasDescendant(withText(UPDATED_CUVEE)),
                not(hasDescendant(withText(WineOptionsFixtureRule.WINE_NAME)))
            )))
        }
        runBlocking {
            val wines = TestDatabase.instance.wineDao().getAllWinesNotLive()
            assertEquals(1, wines.size)
            val wine = wines.single()
            assertEquals(fixture.wineId, wine.id)
            assertEquals(UPDATED_NAME, wine.name)
            assertEquals(UPDATED_NAMING, wine.naming)
            assertEquals(UPDATED_CUVEE, wine.cuvee)
            assertEquals(WineColor.WHITE, wine.color)
            assertEquals(1, wine.isOrganic)
            assertEquals(0, wine.hidden)
            assertEquals(fixture.wineId,
                TestDatabase.instance.bottleDao().getAllBottlesNotLive().single().wineId)
        }
    }

    @Test
    fun deleteWine_withConsumedBottle_hidesThenSameWineCreationRestoresIt() {
        openOptions(WineOptionsFixtureRule.WINE_NAME)
        onView(allOf(withId(R.id.deleteWine), isDisplayed())).perform(click())
        onView(allOf(withText(R.string.submit), isDisplayed())).perform(click())

        eventually("wine to disappear from home") {
            onView(allOf(
                withId(R.id.emptyState),
                withParent(withId(R.id.constraint)),
                isDisplayed()
            )).check(matches(isDisplayed()))
            assertEquals(1, runBlocking {
                TestDatabase.instance.wineDao().getWineByIdNotLive(fixture.wineId).hidden
            })
        }
        assertEquals(fixture.bottleId, runBlocking {
            TestDatabase.instance.bottleDao().getAllBottlesNotLive().single().id
        })

        onView(allOf(withId(R.id.fab), isDisplayed())).perform(click())
        eventually("county to appear in add wine form") {
            onView(allOf(withText(WineOptionsFixtureRule.COUNTY_NAME), isDisplayed()))
                .perform(click())
        }
        onView(withId(R.id.name)).perform(scrollTo(), replaceText(WineOptionsFixtureRule.WINE_NAME))
        onView(withId(R.id.naming)).perform(scrollTo(), replaceText(WineOptionsFixtureRule.WINE_NAMING))
        onView(withId(R.id.cuvee)).perform(scrollTo(), replaceText(WineOptionsFixtureRule.WINE_CUVEE))
        closeSoftKeyboard()
        eventually("the deletion snackbar to clear") {
            onView(allOf(withId(com.google.android.material.R.id.snackbar_text), isDisplayed()))
                .check(doesNotExist())
        }
        onView(withId(R.id.submitAddWine)).perform(scrollTo(), click())

        eventually("the wine to be reactivated in the database") {
            assertEquals(0, runBlocking {
                TestDatabase.instance.wineDao().getWineByIdNotLive(fixture.wineId).hidden
            })
        }
        eventually("reactivated wine to appear on home") {
            onView(allOf(withId(R.id.wineList), isDisplayed())).check(
                matches(hasDescendant(withText(WineOptionsFixtureRule.WINE_NAME))))
        }
        runBlocking {
            assertEquals(1, TestDatabase.instance.wineDao().getAllWinesNotLive().size)
            val bottle = TestDatabase.instance.bottleDao().getAllBottlesNotLive().single()
            assertEquals(fixture.bottleId, bottle.id)
            assertEquals(fixture.wineId, bottle.wineId)
            assertEquals(1, bottle.consumed)
        }
    }

    private fun openOptions(wineName: String) {
        eventually("wine to appear on home") {
            onView(allOf(withId(R.id.wineList), isDisplayed())).check(
                matches(hasDescendant(withText(wineName))))
        }
        onView(allOf(withId(R.id.wineList), isDisplayed())).perform(
            RecyclerViewActions.actionOnItem<RecyclerView.ViewHolder>(
                hasDescendant(withText(wineName)), longClick()
            )
        )
        onView(allOf(withId(R.id.editWine), isDisplayed())).check(matches(isDisplayed()))
    }

    companion object {
        private const val UPDATED_NAME = "Vin Options Modifié UI"
        private const val UPDATED_NAMING = "Appellation Modifiée"
        private const val UPDATED_CUVEE = "Cuvée Modifiée"
    }
}
