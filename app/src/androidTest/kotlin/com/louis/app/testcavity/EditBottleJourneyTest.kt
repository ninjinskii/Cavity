package com.louis.app.testcavity

import android.view.View
import android.widget.CheckedTextView
import android.widget.NumberPicker
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.isChecked
import androidx.test.espresso.matcher.ViewMatchers.isDescendantOfA
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.filters.LargeTest
import com.louis.app.cavity.R
import com.louis.app.cavity.domain.history.HistoryEntryType
import com.louis.app.cavity.model.BottleSize
import com.louis.app.cavity.ui.ActivityMain
import kotlinx.coroutines.runBlocking
import org.hamcrest.Description
import org.hamcrest.Matcher
import org.hamcrest.Matchers.allOf
import org.hamcrest.Matchers.not
import org.hamcrest.TypeSafeMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import java.util.Calendar

@LargeTest
class EditBottleJourneyTest {
    private val fixture = EditBottleFixtureRule()
    private val activity = ActivityScenarioRule(ActivityMain::class.java)

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(fixture)
        .around(notificationPermissionRule())
        .around(activity)

    @Test
    fun editBottle_replacesFieldsAndMetadata_withoutCreatingAnotherBottle() {
        val updatedVintage = Calendar.getInstance().get(Calendar.YEAR) - 2
        val updatedApogee = Calendar.getInstance().get(Calendar.YEAR) + 3

        openBottleEditor()
        editPurchaseInformation(updatedVintage, updatedApogee)
        replaceGrape()
        replaceReview()
        editOtherInformation()

        assertUpdatedBottleDetails(updatedVintage)
        assertBottleAndMetadataWereReplaced(updatedVintage, updatedApogee)
    }

    private fun openBottleEditor() {
        eventually("the seeded wine to appear on home") {
            clickRecyclerItemWithText(R.id.wineList, EditBottleFixtureRule.WINE_NAME)
        }
        eventually("the seeded bottle details to appear") {
            onView(allOf(withId(R.id.bottleName), isDisplayed()))
                .check(matches(withText(EditBottleFixtureRule.WINE_NAME)))
        }
        onView(withId(R.id.buttonEdit)).perform(scrollTo(), click())
    }

    private fun editPurchaseInformation(updatedVintage: Int, updatedApogee: Int) {
        eventually("the edited bottle values to be loaded") {
            onView(allOf(withId(R.id.vintage), isDisplayed()))
                .check(matches(numberPickerWithValue(fixture.originalVintage)))
            onView(withId(R.id.buyLocation))
                .check(matches(withText(EditBottleFixtureRule.ORIGINAL_BUY_LOCATION)))
        }

        onView(withId(R.id.vintage)).perform(setNumberPickerValue(updatedVintage))
        onView(withId(R.id.apogee)).perform(scrollTo(), setNumberPickerValue(updatedApogee))
        onView(withId(R.id.price)).perform(scrollTo(), replaceText(UPDATED_PRICE.toString()))
        onView(withId(R.id.currency)).perform(scrollTo(), replaceText(UPDATED_CURRENCY))
        onView(withId(R.id.buyLocation)).perform(scrollTo(), replaceText(UPDATED_BUY_LOCATION))
        closeSoftKeyboard()
        onView(allOf(withId(R.id.next), isDisplayed())).perform(click())
    }

    private fun replaceGrape() {
        eventually("the existing grape to be loaded") {
            onView(allOf(withId(R.id.grapeList), isDisplayed())).check(
                matches(hasDescendant(withText(EditBottleFixtureRule.OLD_GRAPE_NAME)))
            )
        }

        replaceCheckedDialogItem(
            openButtonId = R.id.buttonSelectGrape,
            oldItem = EditBottleFixtureRule.OLD_GRAPE_NAME,
            newItem = EditBottleFixtureRule.NEW_GRAPE_NAME
        )

        eventually("the replacement grape to appear") {
            onView(withId(R.id.grapeList)).check(
                matches(
                    allOf(
                        hasDescendant(withText(EditBottleFixtureRule.NEW_GRAPE_NAME)),
                        not(hasDescendant(withText(EditBottleFixtureRule.OLD_GRAPE_NAME)))
                    )
                )
            )
        }
        onView(allOf(withId(R.id.next), isDisplayed())).perform(click())
    }

    private fun replaceReview() {
        eventually("the existing review to be loaded") {
            onView(allOf(withId(R.id.reviewList), isDisplayed())).check(
                matches(hasDescendant(withText(EditBottleFixtureRule.OLD_REVIEW_NAME)))
            )
        }

        replaceCheckedDialogItem(
            openButtonId = R.id.buttonSelectReview,
            oldItem = EditBottleFixtureRule.OLD_REVIEW_NAME,
            newItem = EditBottleFixtureRule.NEW_REVIEW_NAME
        )

        eventually("the replacement review to appear") {
            onView(withId(R.id.reviewList)).check(
                matches(
                    allOf(
                        hasDescendant(withText(EditBottleFixtureRule.NEW_REVIEW_NAME)),
                        not(hasDescendant(withText(EditBottleFixtureRule.OLD_REVIEW_NAME)))
                    )
                )
            )
        }
        onView(allOf(withId(R.id.next), isDisplayed())).perform(click())
    }

    private fun replaceCheckedDialogItem(openButtonId: Int, oldItem: String, newItem: String) {
        onView(allOf(withId(openButtonId), isDisplayed())).perform(click())
        val oldRow = dialogRowWithText(oldItem)
        val newRow = dialogRowWithText(newItem)

        eventually("the selection dialog to show $oldItem and $newItem") {
            onView(oldRow).check(matches(isChecked()))
            onView(newRow).check(matches(not(isChecked())))
        }
        onView(oldRow).perform(click())
        onView(newRow).perform(click())
        onView(allOf(withText(R.string.submit), isDisplayed())).perform(click())
    }

    private fun editOtherInformation() {
        eventually("the other information to be loaded") {
            onView(allOf(withId(R.id.otherInfo), isDisplayed()))
                .check(matches(withText(EditBottleFixtureRule.ORIGINAL_OTHER_INFORMATION)))
            onView(withId(R.id.giftedBy)).check(matches(isChecked()))
            onView(
                allOf(
                    withText(EditBottleFixtureRule.OLD_TAG_NAME),
                    isDescendantOfA(withId(R.id.tagChipGroup))
                )
            ).check(matches(isChecked()))
        }

        onView(withId(R.id.alcohol)).perform(scrollTo(), replaceText(UPDATED_ALCOHOL.toString()))
        onView(withId(R.id.otherInfo)).perform(scrollTo(), replaceText(UPDATED_OTHER_INFORMATION))
        closeSoftKeyboard()
        onView(withId(R.id.rbSmall)).perform(scrollTo(), click())
        onView(withId(R.id.addToFavorite)).perform(scrollTo(), click())

        onView(
            allOf(
                withText(EditBottleFixtureRule.OLD_TAG_NAME),
                isDescendantOfA(withId(R.id.tagChipGroup))
            )
        ).perform(scrollTo(), click())
        onView(
            allOf(
                withText(EditBottleFixtureRule.NEW_TAG_NAME),
                isDescendantOfA(withId(R.id.tagChipGroup))
            )
        ).perform(scrollTo(), click())

        onView(withId(R.id.giftedBy)).perform(scrollTo(), click())
        onView(allOf(withId(R.id.next), isDisplayed())).perform(click())
    }

    private fun assertUpdatedBottleDetails(updatedVintage: Int) {
        eventually("the updated bottle details to appear") {
            onView(allOf(withId(R.id.bottleName), isDisplayed()))
                .check(matches(withText(EditBottleFixtureRule.WINE_NAME)))
            onView(withId(R.id.bottlesList)).check(
                matches(hasDescendant(withText(updatedVintage.toString())))
            )
            onView(withId(R.id.buyLocation)).check(
                matches(hasDescendant(withText(UPDATED_BUY_LOCATION)))
            )
            onView(withId(R.id.otherInfo)).check(
                matches(hasDescendant(withText(UPDATED_OTHER_INFORMATION)))
            )
            onView(withId(R.id.favorite)).check(matches(not(isChecked())))
        }
    }

    private fun assertBottleAndMetadataWereReplaced(updatedVintage: Int, updatedApogee: Int) {
        eventually("the bottle update transaction to complete") {
            assertEquals(1, runBlocking {
                TestDatabase.instance.bottleDao().getAllBottlesNotLive().size
            })
        }

        runBlocking {
            val database = TestDatabase.instance
            val bottle = database.bottleDao().getAllBottlesNotLive().single()
            val grapes = database.qGrapeDao().getAllQGrapesNotLive()
            val reviews = database.fReviewDao().getAllFReviewsNotLive()
            val tags = database.tagXBottleDao().getAllTagXBottlesNotLive()
            val historyEntries = database.historyDao().getAllEntriesNotPagedNotLive()
            val friendLinks = database.historyXFriendDao().getAllHistoryXFriendsNotLive()

            assertEquals(fixture.bottleId, bottle.id)
            assertEquals(updatedVintage, bottle.vintage)
            assertEquals(updatedApogee, bottle.apogee)
            assertEquals(UPDATED_PRICE, bottle.price, 0f)
            assertEquals(UPDATED_CURRENCY, bottle.currency)
            assertEquals(UPDATED_BUY_LOCATION, bottle.buyLocation)
            assertEquals(EditBottleFixtureRule.PURCHASE_DATE, bottle.buyDate)
            assertEquals(UPDATED_OTHER_INFORMATION, bottle.otherInfo)
            assertEquals(UPDATED_ALCOHOL, bottle.alcohol)
            assertEquals(BottleSize.SMALL, bottle.bottleSize)
            assertEquals(0, bottle.isFavorite)
            assertEquals(0, bottle.consumed)
            assertNull(bottle.tastingId)

            assertEquals(listOf(fixture.newGrapeId), grapes.map { it.grapeId })
            assertEquals(listOf(100), grapes.map { it.percentage })
            assertEquals(listOf(fixture.newReviewId), reviews.map { it.reviewId })
            assertEquals(listOf(15), reviews.map { it.value })
            assertEquals(listOf(fixture.newTagId), tags.map { it.tagId })

            assertEquals(1, historyEntries.size)
            assertEquals(fixture.bottleId, historyEntries.single().bottleId)
            assertEquals(EditBottleFixtureRule.PURCHASE_DATE, historyEntries.single().date)
            assertEquals(HistoryEntryType.ADD, historyEntries.single().type)
            assertTrue(friendLinks.isEmpty())
        }
    }

    private fun dialogRowWithText(text: String): Matcher<View> = allOf(
        isAssignableFrom(CheckedTextView::class.java),
        withText(text),
        isDisplayed()
    )

    private fun numberPickerWithValue(expected: Int): Matcher<View> =
        object : TypeSafeMatcher<View>() {
            override fun describeTo(description: Description) {
                description.appendText("NumberPicker with value $expected")
            }

            override fun matchesSafely(view: View): Boolean =
                view is NumberPicker && view.value == expected
        }

    companion object {
        private const val UPDATED_PRICE = 31.5f
        private const val UPDATED_CURRENCY = "$"
        private const val UPDATED_BUY_LOCATION = "Nouveau caviste UI"
        private const val UPDATED_OTHER_INFORMATION = "Information modifiée par le test UI"
        private const val UPDATED_ALCOHOL = 13.5
    }
}
