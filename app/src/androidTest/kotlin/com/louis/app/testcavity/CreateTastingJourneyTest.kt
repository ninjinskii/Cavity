package com.louis.app.testcavity

import android.Manifest
import android.os.Build
import android.os.SystemClock
import androidx.recyclerview.widget.RecyclerView
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.DrawerActions
import androidx.test.espresso.contrib.NavigationViewActions
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isChecked
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.google.android.material.datepicker.MaterialDatePicker
import com.louis.app.cavity.R
import com.louis.app.cavity.model.TastingAction
import com.louis.app.cavity.ui.ActivityMain
import com.louis.app.cavity.util.DateFormatter
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import java.util.Calendar
import java.util.TimeZone

@LargeTest
class CreateTastingJourneyTest {
    private val fixture = TastingFixtureRule()
    private val permission: TestRule = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        TestRule { base, _ -> base }
    }
    private val activity = ActivityScenarioRule(ActivityMain::class.java)

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(fixture)
        .around(permission)
        .around(activity)

    @Test
    fun createTasting_withParticipantsBottlesAndActions_displaysItInTastingList() {
        val tastingDate = tomorrowInUtcMillis()

        openTastingList()
        eventually("the tasting form to appear") {
            try {
                onView(allOf(withId(R.id.opportunity), isDisplayed()))
                    .check(matches(isDisplayed()))
            } catch (_: AssertionError) {
                onView(allOf(withId(R.id.buttonAddTasting), isDisplayed())).perform(click())
                onView(allOf(withId(R.id.opportunity), isDisplayed()))
                    .check(matches(isDisplayed()))
            } catch (_: RuntimeException) {
                onView(allOf(withId(R.id.buttonAddTasting), isDisplayed())).perform(click())
                onView(allOf(withId(R.id.opportunity), isDisplayed()))
                    .check(matches(isDisplayed()))
            }
        }

        fillTastingDetails(tastingDate)
        selectParticipants()
        onView(allOf(withId(R.id.buttonSubmit), isDisplayed())).perform(click())

        selectBottle(TastingFixtureRule.FIRST_WINE_NAME)
        selectBottle(TastingFixtureRule.SECOND_WINE_NAME)
        assertTwoBottlesAreSelected()
        onView(allOf(withId(R.id.buttonSubmit), isDisplayed(), isEnabled())).perform(click())

        setBottleAction(TastingFixtureRule.FIRST_WINE_NAME, R.id.fridge)
        setBottleAction(TastingFixtureRule.SECOND_WINE_NAME, R.id.uncork)
        onView(allOf(withId(R.id.buttonSubmit), isDisplayed())).perform(click())

        assertTastingIsDisplayed(tastingDate)
        assertTastingWasPersisted(tastingDate)
    }

    private fun openTastingList() {
        onView(withId(R.id.drawer)).perform(DrawerActions.open())
        onView(withId(R.id.navView)).perform(
            NavigationViewActions.navigateTo(R.id.tasting_dest)
        )
    }

    private fun fillTastingDetails(tastingDate: Long) {
        onView(withId(R.id.opportunity)).perform(
            replaceText(TASTING_NAME)
        )
        closeSoftKeyboard()

        onView(withId(R.id.date)).perform(click())
        if (!isSameUtcMonth(MaterialDatePicker.todayInUtcMilliseconds(), tastingDate)) {
            onView(withId(com.google.android.material.R.id.month_navigation_next)).perform(click())
        }
        onView(
            allOf(
                withId(com.google.android.material.R.id.month_grid),
                isDisplayed()
            )
        ).perform(selectCalendarDay(tastingDate))
        onView(withId(com.google.android.material.R.id.confirm_button)).perform(click())

        onView(withId(R.id.rbMidday)).perform(click()).check(matches(isChecked()))
    }

    private fun selectParticipants() {
        onView(withId(R.id.friendPicker)).perform(click())
        eventually("participant ${TastingFixtureRule.FIRST_FRIEND_NAME} to appear") {
            selectRecyclerItem(R.id.friendList, TastingFixtureRule.FIRST_FRIEND_NAME)
        }
        eventually("participant ${TastingFixtureRule.SECOND_FRIEND_NAME} to appear") {
            selectRecyclerItem(R.id.friendList, TastingFixtureRule.SECOND_FRIEND_NAME)
        }
        pressBack()

        eventually("the selected participants to appear") {
            onView(withId(R.id.friendPicker)).check(
                matches(
                    allOf(
                        hasDescendant(withText(TastingFixtureRule.FIRST_FRIEND_NAME)),
                        hasDescendant(withText(TastingFixtureRule.SECOND_FRIEND_NAME))
                    )
                )
            )
        }
    }

    private fun selectBottle(wineName: String) {
        eventually("bottle $wineName to appear") {
            selectRecyclerItem(R.id.bottleList, wineName)
        }
    }

    private fun assertTwoBottlesAreSelected() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        eventually("two bottles to be selected") {
            onView(withId(R.id.chipSelected)).check(
                matches(withText(context.getString(R.string.selected_bottles, 2)))
            )
            onView(allOf(withId(R.id.buttonSubmit), isDisplayed())).check(matches(isEnabled()))
        }
    }

    private fun setBottleAction(wineName: String, actionId: Int) {
        val rowMatcher = hasDescendant(withText(wineName))
        eventually("schedule row for $wineName to appear") {
            onView(withId(R.id.tastingBottleList)).perform(
                RecyclerViewActions.actionOnItem<RecyclerView.ViewHolder>(
                    rowMatcher,
                    clickChild(actionId)
                )
            )
        }
        onView(withId(R.id.tastingBottleList)).perform(
            RecyclerViewActions.actionOnItem<RecyclerView.ViewHolder>(
                rowMatcher,
                assertChildChecked(actionId)
            )
        )
    }

    private fun assertTastingIsDisplayed(tastingDate: Long) {
        eventually("the created tasting to appear in the list") {
            onView(withId(R.id.tastingList)).check(
                matches(
                    allOf(
                        hasDescendant(withText(TASTING_NAME)),
                        hasDescendant(withText(DateFormatter.formatDate(tastingDate))),
                        hasDescendant(allOf(withId(R.id.bottleCount), withText("2"))),
                        hasDescendant(withText(TastingFixtureRule.FIRST_FRIEND_NAME)),
                        hasDescendant(withText(TastingFixtureRule.SECOND_FRIEND_NAME))
                    )
                )
            )
        }
    }

    private fun assertTastingWasPersisted(tastingDate: Long) {
        eventually("the tasting transaction to complete") {
            assertEquals(1, runBlocking {
                TestDatabase.instance.tastingDao().getAllTastingsNotLive().size
            })
        }

        runBlocking {
            val database = TestDatabase.instance
            val tasting = database.tastingDao().getAllTastingsNotLive().single()
            val bottles = database.bottleDao().getAllBottlesNotLive()
            val friendLinks = database.tastingXFriendDao().getAllTastingXFriendsNotLive()
            val actions = database.tastingActionDao().getAllTastingActionsNotLive()

            assertEquals(TASTING_NAME, tasting.opportunity)
            assertEquals(tastingDate, DateFormatter.roundToDay(tasting.date))
            assertTrue(tasting.isMidday)
            assertFalse(tasting.done)
            assertEquals(
                setOf(fixture.firstBottleId, fixture.secondBottleId),
                bottles.filter { it.tastingId == tasting.id }.map { it.id }.toSet()
            )
            assertEquals(
                setOf(fixture.firstFriendId, fixture.secondFriendId),
                friendLinks.filter { it.tastingId == tasting.id }.map { it.friendId }.toSet()
            )
            assertEquals(
                listOf(TastingAction.Action.SET_TO_FRIDGE),
                actions.filter { it.bottleId == fixture.firstBottleId }.map { it.type }
            )
            assertEquals(
                listOf(TastingAction.Action.UNCORK),
                actions.filter { it.bottleId == fixture.secondBottleId }.map { it.type }
            )
        }
    }

    private fun selectRecyclerItem(recyclerId: Int, text: String) {
        onView(withId(recyclerId)).perform(
            RecyclerViewActions.actionOnItem<RecyclerView.ViewHolder>(
                hasDescendant(withText(text)),
                click()
            )
        )
    }

    private fun tomorrowInUtcMillis(): Long {
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).run {
            timeInMillis = MaterialDatePicker.todayInUtcMilliseconds()
            add(Calendar.DAY_OF_MONTH, 1)
            timeInMillis
        }
    }

    private fun isSameUtcMonth(first: Long, second: Long): Boolean {
        fun monthKey(timestamp: Long): Pair<Int, Int> {
            return Calendar.getInstance(TimeZone.getTimeZone("UTC")).run {
                timeInMillis = timestamp
                get(Calendar.YEAR) to get(Calendar.MONTH)
            }
        }

        return monthKey(first) == monthKey(second)
    }

    private fun eventually(description: String, assertion: () -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val deadline = SystemClock.elapsedRealtime() + EVENTUALLY_TIMEOUT_MS
        var lastFailure: Throwable? = null

        while (SystemClock.elapsedRealtime() < deadline) {
            try {
                instrumentation.waitForIdleSync()
                assertion()
                return
            } catch (failure: AssertionError) {
                lastFailure = failure
            } catch (failure: RuntimeException) {
                lastFailure = failure
            }
            SystemClock.sleep(EVENTUALLY_POLL_MS)
        }

        throw AssertionError("Timed out waiting for $description", lastFailure)
    }

    companion object {
        private const val TASTING_NAME = "Dégustation UI Test"
        private const val EVENTUALLY_TIMEOUT_MS = 5_000L
        private const val EVENTUALLY_POLL_MS = 50L
    }
}
