package com.louis.app.cavity.ui.bottle.adapter

import android.content.Context
import androidx.recyclerview.widget.LinearSmoothScroller
import androidx.recyclerview.widget.RecyclerView

open class JumpSmoothScroller(
    context: Context,
    private val jumpThreshold: Int
) :
    LinearSmoothScroller(context) {

    override fun getVerticalSnapPreference() = SNAP_TO_START

    override fun getHorizontalSnapPreference() = SNAP_TO_START

    override fun onSeekTargetStep(dx: Int, dy: Int, state: RecyclerView.State, action: Action) {
        val layoutManager = layoutManager
        if (layoutManager != null && layoutManager.childCount > 0) {
            val visiblePositions = (0 until layoutManager.childCount)
                .mapNotNull { index ->
                    layoutManager.getChildAt(index)
                        ?.let(layoutManager::getPosition)
                        ?.takeUnless { it == RecyclerView.NO_POSITION }
                }

            val first = visiblePositions.minOrNull()
            val last = visiblePositions.maxOrNull()

            when {
                first != null && targetPosition + jumpThreshold < first -> {
                    action.jumpTo(targetPosition + jumpThreshold)
                    return
                }
                last != null && targetPosition - jumpThreshold > last -> {
                    action.jumpTo(targetPosition - jumpThreshold)
                    return
                }
            }
        }

        super.onSeekTargetStep(dx, dy, state, action)
    }
}
