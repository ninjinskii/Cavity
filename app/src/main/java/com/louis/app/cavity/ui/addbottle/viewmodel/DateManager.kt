package com.louis.app.cavity.ui.addbottle.viewmodel

import android.os.Parcelable
import androidx.lifecycle.SavedStateHandle
import com.louis.app.cavity.model.Bottle
import com.louis.app.cavity.util.save
import kotlinx.parcelize.Parcelize

class DateManager(private val savedStateHandle: SavedStateHandle) {
    private var savedBuyDateTimestamp: Long? by savedStateHandle save BUY_DATE_KEY

    var partialBottle: Step1Bottle? by savedStateHandle save PARTIAL_BOTTLE_KEY
        private set

    fun loadEditedBottle(bottle: Bottle) {
        if (!savedStateHandle.contains(BUY_DATE_KEY)) {
            setBuyDate(bottle.buyDate)
        }
    }

    fun setBuyDate(timestamp: Long) {
        savedBuyDateTimestamp = timestamp
    }

    fun submitDates(
        vintage: Int,
        apogee: Int?,
        count: Int,
        price: Float,
        currency: String,
        location: String
    ) {
        partialBottle = Step1Bottle(
            vintage,
            apogee,
            count,
            price,
            currency,
            location,
            savedBuyDateTimestamp ?: System.currentTimeMillis()
        )
    }

    @Parcelize
    data class Step1Bottle(
        val vintage: Int,
        val apogee: Int?,
        val count: Int,
        val price: Float,
        val currency: String,
        val location: String,
        val buyDate: Long
    ) : Parcelable

    companion object {
        private const val BUY_DATE_KEY = "addBottle.buyDate"
        private const val PARTIAL_BOTTLE_KEY = "addBottle.step1"
    }
}
