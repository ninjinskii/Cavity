package com.louis.app.testcavity

import android.view.View
import android.widget.Checkable
import android.widget.TextView
import androidx.annotation.IdRes
import androidx.recyclerview.widget.RecyclerView
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.DrawerActions
import androidx.test.espresso.contrib.NavigationViewActions
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isChecked
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.filters.LargeTest
import com.louis.app.cavity.R
import com.louis.app.cavity.domain.history.HistoryEntryType
import com.louis.app.cavity.ui.ActivityMain
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matcher
import org.hamcrest.Matchers.allOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

@LargeTest
class CompleteTastingJourneyTest {
    private val fixture = CompleteTastingFixtureRule()
    private val activity = ActivityScenarioRule(ActivityMain::class.java)

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(fixture)
        .around(notificationPermissionRule())
        .around(activity)

    @Test
    fun completeTasting_afterUpdatingActionsCommentAndUndoingRemoval_consumesBottles() {
        openTastingOverview()

        checkFirstBottleAction()
        updateFirstBottleComment()
        removeThenRestoreSecondBottle()
        assertEditsWerePersistedBeforeConfirmation()

        onView(allOf(withId(R.id.buttonSubmit), isDisplayed())).perform(click())
        onView(allOf(withText(R.string.ok), isDisplayed())).perform(click())

        assertTastingIsNoLongerActive()
        assertTastingCompletionWasPersisted()
    }

    private fun openTastingOverview() {
        onView(withId(R.id.drawer)).perform(DrawerActions.open())
        onView(withId(R.id.navView)).perform(
            NavigationViewActions.navigateTo(R.id.tasting_dest)
        )
        eventually("the seeded tasting to appear") {
            onView(withId(R.id.tastingList)).perform(
                RecyclerViewActions.actionOnItem<RecyclerView.ViewHolder>(
                    hasDescendant(withText(CompleteTastingFixtureRule.TASTING_NAME)),
                    click()
                )
            )
        }
        eventually("both tasting bottles to appear") {
            onView(withId(R.id.bottleTastingActionsList)).check(
                matches(
                    allOf(
                        hasDescendant(withText(CompleteTastingFixtureRule.FIRST_WINE_NAME)),
                        hasDescendant(withText(CompleteTastingFixtureRule.SECOND_WINE_NAME))
                    )
                )
            )
        }
    }

    private fun checkFirstBottleAction() {
        val actionText = activityText(R.string.set_to_fridge)
        onView(withId(R.id.bottleTastingActionsList)).perform(
            RecyclerViewActions.actionOnItem<RecyclerView.ViewHolder>(
                hasDescendant(withText(CompleteTastingFixtureRule.FIRST_WINE_NAME)),
                clickDescendantWithText(actionText)
            )
        )
        onView(allOf(withText(actionText), isDisplayed()))
            .check(matches(isChecked()))
    }

    private fun updateFirstBottleComment() {
        onView(withId(R.id.bottleTastingActionsList)).perform(
            RecyclerViewActions.actionOnItem<RecyclerView.ViewHolder>(
                hasDescendant(withText(CompleteTastingFixtureRule.FIRST_WINE_NAME)),
                replaceTextInChild(
                    R.id.comment,
                    CompleteTastingFixtureRule.UPDATED_COMMENT
                )
            )
        )
        closeSoftKeyboard()
    }

    private fun removeThenRestoreSecondBottle() {
        onView(withId(R.id.bottleTastingActionsList)).perform(
            RecyclerViewActions.actionOnItem<RecyclerView.ViewHolder>(
                hasDescendant(withText(CompleteTastingFixtureRule.SECOND_WINE_NAME)),
                clickChild(R.id.buttonClose)
            )
        )

        eventually("the second bottle to be removed from the tasting") {
            assertEquals(null, runBlocking {
                TestDatabase.instance.bottleDao()
                    .getBottleByIdNotLive(fixture.secondBottleId).tastingId
            })
        }
        onView(allOf(withText(R.string.cancel), isDisplayed())).perform(click())
        eventually("the removed bottle to be restored") {
            assertEquals(fixture.tastingId, runBlocking {
                TestDatabase.instance.bottleDao()
                    .getBottleByIdNotLive(fixture.secondBottleId).tastingId
            })
            onView(withId(R.id.bottleTastingActionsList)).check(
                matches(hasDescendant(withText(CompleteTastingFixtureRule.SECOND_WINE_NAME)))
            )
        }
    }

    private fun assertEditsWerePersistedBeforeConfirmation() {
        eventually("the action and comment edits to be persisted") {
            runBlocking {
                val database = TestDatabase.instance
                val firstBottle = database.bottleDao().getBottleByIdNotLive(fixture.firstBottleId)
                val firstAction = database.tastingActionDao().getAllTastingActionsNotLive()
                    .single { it.bottleId == fixture.firstBottleId }

                assertEquals(CompleteTastingFixtureRule.UPDATED_COMMENT, firstBottle.tastingTasteComment)
                assertEquals(1, firstAction.done)
            }
        }
    }

    private fun assertTastingIsNoLongerActive() {
        eventually("the tasting overview to close and the active list to be empty") {
            onView(withId(R.id.emptyState)).check(matches(isDisplayed()))
        }
    }

    private fun assertTastingCompletionWasPersisted() {
        eventually("the tasting completion transaction to finish") {
            assertEquals(2, runBlocking {
                TestDatabase.instance.historyDao().getAllEntriesNotPagedNotLive().size
            })
        }

        runBlocking {
            val database = TestDatabase.instance
            val tasting = database.tastingDao().getTastingById(fixture.tastingId)!!
            val bottles = database.bottleDao().getAllBottlesNotLive()
                .associateBy { it.id }
            val entries = database.historyDao().getAllEntriesNotPagedNotLive()
                .associateBy { it.bottleId }
            val tastingFriends = database.tastingXFriendDao().getAllTastingXFriendsNotLive()
                .filter { it.tastingId == fixture.tastingId }
            val historyFriends = database.historyXFriendDao().getAllHistoryXFriendsNotLive()

            assertTrue(tasting.done)
            assertEquals(1, bottles.getValue(fixture.firstBottleId).consumed)
            assertEquals(1, bottles.getValue(fixture.secondBottleId).consumed)
            assertEquals(fixture.tastingId, bottles.getValue(fixture.firstBottleId).tastingId)
            assertEquals(fixture.tastingId, bottles.getValue(fixture.secondBottleId).tastingId)

            assertEquals(
                CompleteTastingFixtureRule.UPDATED_COMMENT,
                entries.getValue(fixture.firstBottleId).comment
            )
            assertEquals(
                CompleteTastingFixtureRule.SECOND_INITIAL_COMMENT,
                entries.getValue(fixture.secondBottleId).comment
            )
            entries.values.forEach { entry ->
                assertEquals(HistoryEntryType.TASTING, entry.type)
                assertEquals(fixture.tastingId, entry.tastingId)
                assertEquals(CompleteTastingFixtureRule.TASTING_DATE, entry.date)
            }

            val expectedFriendIds = setOf(fixture.firstFriendId, fixture.secondFriendId)
            assertEquals(expectedFriendIds, tastingFriends.map { it.friendId }.toSet())
            entries.values.forEach { entry ->
                assertEquals(
                    expectedFriendIds,
                    historyFriends.filter { it.historyEntryId == entry.id }.map { it.friendId }.toSet()
                )
            }
            assertTrue(database.tastingActionDao().getAllTastingActionsNotLive().isEmpty())
            assertFalse(bottles.values.any { it.consumed == 0 })
        }
    }

    private fun activityText(stringRes: Int): String =
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .targetContext.getString(stringRes)

    private fun clickDescendantWithText(text: String): ViewAction = object : ViewAction {
        override fun getConstraints(): Matcher<View> = isDisplayed()

        override fun getDescription() = "click descendant with text $text"

        override fun perform(uiController: UiController, view: View) {
            val child = view.findDescendant { it is TextView && it.text.toString() == text }
                as? Checkable
            checkNotNull(child) { "No checkable descendant with text $text" }
            (child as View).performClick()
            uiController.loopMainThreadUntilIdle()
        }
    }

    private fun replaceTextInChild(@IdRes childId: Int, text: String): ViewAction =
        object : ViewAction {
            override fun getConstraints(): Matcher<View> = isDisplayed()

            override fun getDescription() = "replace text in child view with id $childId"

            override fun perform(uiController: UiController, view: View) {
                val child = checkNotNull(view.findViewById<View>(childId)) {
                    "No child with id $childId"
                }
                replaceText(text).perform(uiController, child)
            }
        }

    private fun View.findDescendant(predicate: (View) -> Boolean): View? {
        if (predicate(this)) return this
        if (this !is android.view.ViewGroup) return null
        for (index in 0 until childCount) {
            getChildAt(index).findDescendant(predicate)?.let { return it }
        }
        return null
    }
}
