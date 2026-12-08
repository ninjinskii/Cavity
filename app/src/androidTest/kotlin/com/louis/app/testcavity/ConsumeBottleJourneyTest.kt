package com.louis.app.testcavity

import androidx.recyclerview.widget.RecyclerView
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.DrawerActions
import androidx.test.espresso.contrib.NavigationViewActions
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.datepicker.MaterialDatePicker
import com.louis.app.cavity.R
import com.louis.app.cavity.domain.history.HistoryEntryType
import com.louis.app.cavity.ui.ActivityMain
import com.louis.app.cavity.util.DateFormatter
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.not
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import java.util.Calendar
import java.util.TimeZone

@LargeTest
class ConsumeBottleJourneyTest {
    private val fixture = BottleConsumptionFixtureRule()
    private val activity = ActivityScenarioRule(ActivityMain::class.java)

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(fixture)
        .around(notificationPermissionRule())
        .around(activity)

    @Test
    fun giftBottle_toFriend_marksItConsumedAndCreatesGiftHistory() {
        val consumptionDate = tomorrowInUtcMillis()

        openBottleDetails()
        onView(allOf(withId(R.id.buttonGiftTo), isDisplayed())).perform(click())
        selectDate(R.id.giftDate, consumptionDate)
        selectFriend()
        onView(allOf(withId(R.id.buttonSubmit), isDisplayed())).perform(click())

        assertBottleIsMarkedConsumed()
        assertBottleIsAbsentFromAvailableStock()
        openHistory()
        assertHistoryEntryIsDisplayed(
            expectedComment = localizedString(
                R.string.gifted_to_someone,
                BottleConsumptionFixtureRule.FRIEND_NAME
            ),
            consumptionDate = consumptionDate
        )
        assertHistoryDetailsShowFriend()
        assertConsumptionWasPersisted(
            type = HistoryEntryType.GIFTED_TO,
            comment = "",
            consumptionDate = consumptionDate
        )
    }

    @Test
    fun tasteBottle_withFriendAndComment_marksItConsumedAndCreatesRemoveHistory() {
        val consumptionDate = tomorrowInUtcMillis()

        openBottleDetails()
        onView(allOf(withId(R.id.buttonConsume), isDisplayed())).perform(click())
        selectDate(R.id.consumeDate, consumptionDate)
        onView(withId(R.id.tasteComment)).perform(
            replaceText(BottleConsumptionFixtureRule.TASTING_COMMENT)
        )
        selectFriend()
        onView(allOf(withId(R.id.buttonSubmit), isDisplayed())).perform(click())

        assertBottleIsMarkedConsumed()
        assertBottleIsAbsentFromAvailableStock()
        openHistory()
        assertHistoryEntryIsDisplayed(
            expectedComment = BottleConsumptionFixtureRule.TASTING_COMMENT,
            consumptionDate = consumptionDate
        )
        assertHistoryDetailsShowFriend()
        assertConsumptionWasPersisted(
            type = HistoryEntryType.REMOVE,
            comment = BottleConsumptionFixtureRule.TASTING_COMMENT,
            consumptionDate = consumptionDate
        )
    }

    private fun openBottleDetails() {
        onView(withId(R.id.drawer)).perform(DrawerActions.open())
        onView(withId(R.id.navView)).perform(
            NavigationViewActions.navigateTo(R.id.search_dest)
        )
        eventually("the available bottle to appear") {
            onView(allOf(withId(R.id.bottleList), isDisplayed())).check(
                matches(hasDescendant(withText(BottleConsumptionFixtureRule.WINE_NAME)))
            )
        }
        clickRecyclerItemWithText(R.id.bottleList, BottleConsumptionFixtureRule.WINE_NAME)
        eventually("the bottle details to appear") {
            onView(allOf(withId(R.id.bottleName), isDisplayed())).check(
                matches(withText(BottleConsumptionFixtureRule.WINE_NAME))
            )
        }
    }

    private fun selectDate(dateFieldId: Int, date: Long) {
        onView(allOf(withId(dateFieldId), isDisplayed())).perform(click())
        if (!isSameUtcMonth(MaterialDatePicker.todayInUtcMilliseconds(), date)) {
            onView(withId(com.google.android.material.R.id.month_navigation_next)).perform(click())
        }
        onView(
            allOf(
                withId(com.google.android.material.R.id.month_grid),
                isDisplayed()
            )
        ).perform(selectCalendarDay(date))
        onView(withId(com.google.android.material.R.id.confirm_button)).perform(click())
    }

    private fun selectFriend() {
        onView(allOf(withId(R.id.friendPicker), isDisplayed())).perform(click())
        eventually("friend ${BottleConsumptionFixtureRule.FRIEND_NAME} to appear") {
            onView(allOf(withId(R.id.friendList), isDisplayed())).perform(
                RecyclerViewActions.actionOnItem<RecyclerView.ViewHolder>(
                    hasDescendant(withText(BottleConsumptionFixtureRule.FRIEND_NAME)),
                    click()
                )
            )
        }
        pressBack()
        eventually("the selected friend to appear") {
            onView(allOf(withId(R.id.friendPicker), isDisplayed())).check(
                matches(hasDescendant(withText(BottleConsumptionFixtureRule.FRIEND_NAME)))
            )
        }
    }

    private fun assertBottleIsMarkedConsumed() {
        eventually("the bottle to be marked as consumed") {
            onView(allOf(withId(R.id.warningBanner), isDisplayed())).check(matches(isDisplayed()))
            onView(allOf(withId(R.id.bannerText), isDisplayed())).check(
                matches(withText(R.string.consumed))
            )
            onView(withId(R.id.buttonGroupInteract)).check(matches(not(isDisplayed())))
        }
    }

    private fun assertBottleIsAbsentFromAvailableStock() {
        onView(allOf(withId(R.id.backButton), isDisplayed())).perform(click())
        eventually("the consumed bottle to disappear from available stock") {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val noResults = context.resources.getQuantityString(R.plurals.matching_wines, 0, 0)
            onView(allOf(withId(R.id.matchingWines), isDisplayed())).check(
                matches(withContentDescription(noResults))
            )
            onView(allOf(withId(R.id.emptyState), isDisplayed())).check(matches(isDisplayed()))
        }
    }

    private fun openHistory() {
        onView(withId(R.id.drawer)).perform(DrawerActions.open())
        onView(withId(R.id.navView)).perform(
            NavigationViewActions.navigateTo(R.id.history_dest)
        )
    }

    private fun assertHistoryEntryIsDisplayed(expectedComment: String, consumptionDate: Long) {
        eventually("the consumption entry to appear in history") {
            onView(allOf(withId(R.id.historyEntryList), isDisplayed())).check(
                matches(
                    allOf(
                        hasDescendant(withText(BottleConsumptionFixtureRule.WINE_NAME)),
                        hasDescendant(withText(BottleConsumptionFixtureRule.VINTAGE.toString())),
                        hasDescendant(withText(expectedComment)),
                        hasDescendant(withText(DateFormatter.formatDate(consumptionDate)))
                    )
                )
            )
        }
    }

    private fun assertHistoryDetailsShowFriend() {
        clickRecyclerItemWithText(R.id.historyEntryList, BottleConsumptionFixtureRule.WINE_NAME)
        eventually("the history details and friend to appear") {
            onView(allOf(withId(R.id.friendChipGroup), isDisplayed())).check(
                matches(hasDescendant(withText(BottleConsumptionFixtureRule.FRIEND_NAME)))
            )
        }
    }

    private fun assertConsumptionWasPersisted(
        type: HistoryEntryType,
        comment: String,
        consumptionDate: Long
    ) {
        eventually("the consumption transaction to complete") {
            assertEquals(1, runBlocking {
                TestDatabase.instance.historyDao().getAllEntriesNotPagedNotLive().size
            })
        }

        runBlocking {
            val database = TestDatabase.instance
            val bottle = database.bottleDao().getBottleByIdNotLive(fixture.bottleId)
            val entry = database.historyDao().getAllEntriesNotPagedNotLive().single()
            val friendLink = database.historyXFriendDao().getAllHistoryXFriendsNotLive().single()

            assertEquals(1, bottle.consumed)
            assertNull(bottle.tastingId)
            assertEquals(fixture.bottleId, entry.bottleId)
            assertEquals(type, entry.type)
            assertEquals(comment, entry.comment)
            assertEquals(consumptionDate, entry.date)
            assertEquals(entry.id, friendLink.historyEntryId)
            assertEquals(fixture.friendId, friendLink.friendId)
        }
    }

    private fun localizedString(resId: Int, vararg args: Any): String {
        return InstrumentationRegistry.getInstrumentation().targetContext.getString(resId, *args)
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
}
