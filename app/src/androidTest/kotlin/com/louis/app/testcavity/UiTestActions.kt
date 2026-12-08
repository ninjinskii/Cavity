package com.louis.app.testcavity

import android.Manifest
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.GridView
import android.widget.NumberPicker
import androidx.annotation.IdRes
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.ViewMatchers.hasDescendant
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.recyclerview.widget.RecyclerView
import org.hamcrest.Matcher
import org.hamcrest.Matchers.allOf
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.rules.TestRule

fun clickChild(@IdRes childId: Int): ViewAction = object : ViewAction {
    override fun getConstraints(): Matcher<View> = isDisplayed()

    override fun getDescription() = "click child view with id $childId"

    override fun perform(uiController: UiController, view: View) {
        val child = view.findViewById<View>(childId)
        assertNotNull("No child with id $childId in the selected row", child)
        child!!.performClick()
        uiController.loopMainThreadUntilIdle()
    }
}

fun assertChildChecked(@IdRes childId: Int): ViewAction = object : ViewAction {
    override fun getConstraints(): Matcher<View> = isDisplayed()

    override fun getDescription() = "assert child view with id $childId is checked"

    override fun perform(uiController: UiController, view: View) {
        val child = view.findViewById<View>(childId) as? android.widget.Checkable
        assertNotNull("No checkable child with id $childId in the selected row", child)
        assertTrue("Child with id $childId is not checked", child!!.isChecked)
    }
}

fun selectCalendarDay(dayInUtcMillis: Long): ViewAction = object : ViewAction {
    override fun getConstraints(): Matcher<View> = allOf(
        isAssignableFrom(GridView::class.java),
        isDisplayed()
    )

    override fun getDescription() = "select calendar day $dayInUtcMillis"

    override fun perform(uiController: UiController, view: View) {
        val grid = view as GridView
        val adapter = grid.adapter
        val position = (0 until adapter.count).firstOrNull {
            adapter.getItem(it) == dayInUtcMillis
        }

        assertNotNull("The requested day is not displayed in the calendar", position)
        val child = grid.getChildAt(position!! - grid.firstVisiblePosition)
        assertNotNull("The requested calendar cell is not visible", child)
        grid.performItemClick(child, position, adapter.getItemId(position))
        uiController.loopMainThreadUntilIdle()
    }
}

fun setNumberPickerValue(value: Int): ViewAction = object : ViewAction {
    override fun getConstraints(): Matcher<View> = allOf(
        isAssignableFrom(NumberPicker::class.java),
        isDisplayed()
    )

    override fun getDescription() = "set number picker value to $value"

    override fun perform(uiController: UiController, view: View) {
        val picker = view as NumberPicker
        check(value in picker.minValue..picker.maxValue) {
            "$value is outside ${picker.minValue}..${picker.maxValue}"
        }
        picker.value = value
        uiController.loopMainThreadUntilIdle()
    }
}

fun clickRecyclerItemWithText(@IdRes recyclerId: Int, text: String) {
    onView(allOf(withId(recyclerId), isDisplayed())).perform(
        RecyclerViewActions.actionOnItem<RecyclerView.ViewHolder>(
            hasDescendant(withText(text)),
            androidx.test.espresso.action.ViewActions.click()
        )
    )
}

fun notificationPermissionRule(): TestRule =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        TestRule { base, _ -> base }
    }

fun eventually(description: String, assertion: () -> Unit) {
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

private const val EVENTUALLY_TIMEOUT_MS = 5_000L
private const val EVENTUALLY_POLL_MS = 50L
