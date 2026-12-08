package com.louis.app.testcavity

import androidx.recyclerview.widget.RecyclerView
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.DrawerActions
import androidx.test.espresso.contrib.NavigationViewActions
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.filters.LargeTest
import com.louis.app.cavity.R
import com.louis.app.cavity.ui.ActivityMain
import com.louis.app.cavity.util.DateFormatter
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import java.util.Calendar
import java.util.TimeZone

@LargeTest
class HistoryDateNavigationJourneyTest {
    private val fixture = HistoryDateNavigationFixtureRule()
    private val activity = ActivityScenarioRule(ActivityMain::class.java)

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(fixture)
        .around(notificationPermissionRule())
        .around(activity)

    @Test
    fun selectPastDate_scrollsHistoryToMatchingDay() {
        openHistory()
        assertHistoryStartsAtNewestEntry()

        openDatePickerFromNewestHeader()
        navigateCalendarTo(fixture.targetDate)
        selectTargetDate(fixture.targetDate)

        assertHistoryScrolledToTargetDate()
        assertDatabaseWasNotChanged()
    }

    private fun openHistory() {
        onView(withId(R.id.drawer)).perform(DrawerActions.open())
        onView(withId(R.id.navView)).perform(
            NavigationViewActions.navigateTo(R.id.history_dest)
        )
    }

    private fun assertHistoryStartsAtNewestEntry() {
        eventually("the newest history entry to appear") {
            onView(
                allOf(
                    withText(HistoryDateNavigationFixtureRule.commentFor(0)),
                    isDisplayed()
                )
            ).check(matches(isDisplayed()))
        }
        onView(withText(HistoryDateNavigationFixtureRule.TARGET_COMMENT)).check(doesNotExist())
    }

    private fun openDatePickerFromNewestHeader() {
        val newestDateLabel = DateFormatter.formatDate(fixture.newestDate)

        onView(allOf(withId(R.id.historyEntryList), isDisplayed())).perform(
            RecyclerViewActions.actionOnItem<RecyclerView.ViewHolder>(
                hasDescendant(withText(newestDateLabel)),
                click()
            )
        )
        eventually("the history date picker to appear") {
            onView(
                allOf(
                    withId(com.google.android.material.R.id.month_grid),
                    isDisplayed()
                )
            ).check(matches(isDisplayed()))
        }
    }

    private fun navigateCalendarTo(targetDate: Long) {
        val monthOffset = monthOffsetFromToday(targetDate)
        val navigationButton = when {
            monthOffset < 0 -> com.google.android.material.R.id.month_navigation_previous
            monthOffset > 0 -> com.google.android.material.R.id.month_navigation_next
            else -> return
        }

        repeat(kotlin.math.abs(monthOffset)) {
            onView(allOf(withId(navigationButton), isDisplayed())).perform(click())
        }
    }

    private fun selectTargetDate(targetDate: Long) {
        onView(
            allOf(
                withId(com.google.android.material.R.id.month_grid),
                isDisplayed()
            )
        ).perform(selectCalendarDay(targetDate))
        onView(
            allOf(
                withId(com.google.android.material.R.id.confirm_button),
                isDisplayed()
            )
        ).perform(click())
    }

    private fun assertHistoryScrolledToTargetDate() {
        eventually("history to scroll to the selected date") {
            onView(
                allOf(
                    withText(HistoryDateNavigationFixtureRule.TARGET_COMMENT),
                    isDisplayed()
                )
            ).check(matches(isDisplayed()))
            onView(
                allOf(
                    withText(DateFormatter.formatDate(fixture.targetDate)),
                    isDisplayed()
                )
            ).check(matches(isDisplayed()))
        }
    }

    private fun assertDatabaseWasNotChanged() {
        runBlocking {
            val entries = TestDatabase.instance.historyDao().getAllEntriesNotPagedNotLive()

            assertEquals(HistoryDateNavigationFixtureRule.ENTRY_COUNT, entries.size)
            val targetEntry = entries.single { it.id == fixture.targetEntryId }
            assertEquals(fixture.targetDate, targetEntry.date)
            assertEquals(HistoryDateNavigationFixtureRule.TARGET_COMMENT, targetEntry.comment)
        }
    }

    private fun monthOffsetFromToday(targetDate: Long): Int {
        fun monthIndex(timestamp: Long): Int {
            return Calendar.getInstance(TimeZone.getTimeZone("UTC")).run {
                timeInMillis = timestamp
                get(Calendar.YEAR) * 12 + get(Calendar.MONTH)
            }
        }

        return monthIndex(targetDate) - monthIndex(fixture.newestDate)
    }
}
