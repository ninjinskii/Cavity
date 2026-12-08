package com.louis.app.cavity.ui.addbottle.viewmodel

import android.os.Parcelable
import com.louis.app.cavity.domain.stats.QGrapeAndGrape
import kotlinx.parcelize.Parcelize

@Parcelize
data class QGrapeUiModel(val grapeId: Long, val name: String, val percentage: Int) : Parcelable {
    companion object {
        fun fromQGrape(qGrape: QGrapeAndGrape): QGrapeUiModel {
            return QGrapeUiModel(qGrape.qGrape.grapeId, qGrape.grapeName, qGrape.qGrape.percentage)
        }
    }
}

data class GrapeUiModel(val id: Long, val name: String, var isChecked: Boolean)
