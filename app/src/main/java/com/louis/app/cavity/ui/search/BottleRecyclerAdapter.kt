package com.louis.app.cavity.ui.search

import android.transition.TransitionManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.louis.app.cavity.R
import com.louis.app.cavity.databinding.ItemBottleBinding
import com.louis.app.cavity.db.dao.BoundedBottle
import com.louis.app.cavity.model.Bottle
import com.louis.app.cavity.model.Wine
import com.louis.app.cavity.util.setVisible
import com.louis.app.cavity.util.toBoolean
import androidx.core.net.toUri

class BottleRecyclerAdapter(
    private val onItemClicked: (View, BoundedBottle) -> Unit,
    private val pickMode: Boolean,
    private val onPicked: (BoundedBottle, Boolean) -> Unit
) :
    ListAdapter<BottleListItem, BottleRecyclerAdapter.BottleViewHolder>(BottleItemDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): BottleViewHolder {
        val binding = ItemBottleBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return BottleViewHolder(binding)
    }

    override fun onBindViewHolder(holder: BottleViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onBindViewHolder(
        holder: BottleViewHolder,
        position: Int,
        payloads: MutableList<Any>
    ) {
        if (payloads.isNotEmpty() && payloads.all { it === SelectionChanged }) {
            holder.bindSelection(getItem(position).isSelected)
        } else {
            holder.bind(getItem(position))
        }
    }

    class BottleItemDiffCallback : DiffUtil.ItemCallback<BottleListItem>() {
        override fun areItemsTheSame(oldItem: BottleListItem, newItem: BottleListItem) =
            oldItem.boundedBottle.bottle.id == newItem.boundedBottle.bottle.id

        override fun areContentsTheSame(oldItem: BottleListItem, newItem: BottleListItem) =
            oldItem == newItem

        override fun getChangePayload(oldItem: BottleListItem, newItem: BottleListItem): Any? {
            return if (
                oldItem.boundedBottle == newItem.boundedBottle &&
                oldItem.isSelected != newItem.isSelected
            ) {
                SelectionChanged
            } else {
                null
            }
        }
    }

    inner class BottleViewHolder(private val binding: ItemBottleBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: BottleListItem) {
            val boundedBottle = item.boundedBottle
            val (bottle, wine) = boundedBottle
            val wineColor = ContextCompat.getColor(itemView.context, wine.color.colorRes)
            val transition =
                itemView.context.getString(R.string.transition_bottle_details, bottle.id)
            ViewCompat.setTransitionName(binding.root, transition)

            with(binding) {
                marker.setVisible(bottle.consumed.toBoolean())
                checkedIcon.setVisible(item.isSelected)
                vintage.text = bottle.vintage.toString()
            }

            with(binding.wineColorNameNaming) {
                wineName.text = wine.name
                wineNaming.text = wine.naming
                organicImage.setVisible(wine.isOrganic.toBoolean())
                wineColorIndicator.setColorFilter(wineColor)
            }

            binding.root.setOnClickListener {
                if (pickMode) {
                    TransitionManager.beginDelayedTransition(it as ViewGroup)
                    onPicked(boundedBottle, !item.isSelected)
                } else {
                    onItemClicked(itemView, boundedBottle)
                }
            }

            // If this view is available, we're on large screen
            if (binding.capacity != null) {
                bindLargeScreenVariant(wine, bottle)
            }
        }

        fun bindSelection(isSelected: Boolean) {
            binding.checkedIcon.setVisible(isSelected)
        }

        private fun bindLargeScreenVariant(wine: Wine, bottle: Bottle) {
            val context = itemView.context
            val formattedPrice = bottle.price.let { if (it != -1F) it.toString() else "" }

            with(binding) {
                wineImage?.let {
                    Glide.with(context)
                        .load(wine.imgPath.toUri())
                        .centerCrop()
                        .into(it)
                }

                capacity?.text = context.getString(bottle.bottleSize.stringRes)
                separatorPrice?.setVisible(formattedPrice.isNotEmpty())
                price?.setVisible(formattedPrice.isNotEmpty())
                price?.text = if (formattedPrice.isNotEmpty()) {
                    context.getString(R.string.price_and_currency, formattedPrice, bottle.currency)
                } else {
                    ""
                }

                apogeeIcon?.setVisible(bottle.isReadyToDrink())
                favoriteIcon?.setVisible(bottle.isFavorite.toBoolean())
            }
        }
    }

    private object SelectionChanged
}
