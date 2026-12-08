package com.louis.app.cavity.ui.history

import android.os.Bundle
import android.os.Parcel
import android.view.View
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.doOnPreDraw
import androidx.core.view.marginStart
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.chip.ChipGroup
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import com.louis.app.cavity.R
import com.louis.app.cavity.databinding.FragmentHistoryBinding
import com.louis.app.cavity.db.dao.BoundedHistoryEntry
import com.louis.app.cavity.ui.ChipLoader
import com.louis.app.cavity.ui.bottle.adapter.JumpSmoothScroller
import com.louis.app.cavity.ui.history.adapter.HistoryDivider
import com.louis.app.cavity.ui.history.adapter.HistoryRecyclerAdapter
import com.louis.app.cavity.ui.history.adapter.HistoryRecyclerAdapter.Companion.TYPE_SEPARATOR
import com.louis.app.cavity.ui.history.adapter.ReboundingSwipeActionCallback
import com.louis.app.cavity.ui.history.adapter.StickyItemDecorator
import com.louis.app.cavity.util.*
import kotlin.math.max
import kotlin.math.min
import androidx.core.net.toUri
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

class FragmentHistory : Fragment(R.layout.fragment_history) {
    private lateinit var colorUtil: ColorUtil
    private var bottomSheetBehavior: BottomSheetBehavior<ConstraintLayout>? = null
    private var _binding: FragmentHistoryBinding? = null
    private val binding get() = _binding!!
    private val historyViewModel: HistoryViewModel by viewModels { HistoryViewModel.Factory }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        postponeEnterTransition()
        view.doOnPreDraw { startPostponedEnterTransition() }

        _binding = FragmentHistoryBinding.bind(view)

        setupNavigation(binding.toolbar)

        colorUtil = ColorUtil(requireContext())

        bottomSheetBehavior = BottomSheetBehavior.from(binding.bottomSheet).apply {
            state = BottomSheetBehavior.STATE_HIDDEN
            isHideable = true
            isFitToContents = true
        }

        applyInsets()
        initRecyclerView()
        observe()
        setListeners()
        applyBottomSheetShape()
    }

    private fun applyInsets() {
        binding.coordinator.prepareWindowInsets { view, windowInsets, left, top, right, _ ->
            view.updatePadding(top = top, left = left, right = right)
            windowInsets
        }

        binding.historyEntryList.prepareWindowInsets { view, _, _, _, _, bottom ->
            view.updatePadding(bottom = bottom)
            WindowInsetsCompat.CONSUMED
        }

        binding.bottomSheet.prepareWindowInsets { view, _, _, _, _, bottom ->
            view.updatePadding(bottom = bottom)
            WindowInsetsCompat.CONSUMED
        }
    }

    private fun initRecyclerView() {
        val height = resources.getDimensionPixelSize(R.dimen.divider_height)
        val color = ContextCompat.getColor(requireContext(), R.color.divider_color)
        val itemTouchHelper = ItemTouchHelper(ReboundingSwipeActionCallback())
        val historyAdapter = HistoryRecyclerAdapter(
            requireContext(),
            colorUtil,
            onHeaderClick = { historyViewModel.requestDatePicker() },
            onItemClick = {
                binding.filterChipGroup.clearCheck()
                historyViewModel.setFilter(HistoryFilter.BottleFilter(it.model.bottleAndWine.bottle.id))
                historyViewModel.setSelectedHistoryEntry(it.model)
            },
            onSwiped = {
                val entry = it.model.historyEntry
                val newEntry = entry.copy(favorite = entry.favorite.toggleBoolean())
                historyViewModel.updateHistoryEntry(newEntry)
            },
            onEditBottleComment = { entry, tasteComment ->
                val entry = entry.model.historyEntry
                val newEntry = entry.copy(comment = tasteComment)
                historyViewModel.updateHistoryEntry(newEntry)
            }
        )

        val isHeader = { itemPos: Int -> historyAdapter.getItemViewType(itemPos) == TYPE_SEPARATOR }
        binding.historyEntryList.apply {
            layoutManager = LinearLayoutManager(context)
            adapter = historyAdapter
            setHasFixedSize(false)

            addItemDecoration(HistoryDivider(height, color))
            addItemDecoration(StickyItemDecorator(this, isHeader) {
                historyViewModel.requestDatePicker()
            })

            itemTouchHelper.attachToRecyclerView(this)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                historyViewModel.entries.collectLatest {
                    historyAdapter.submitData(viewLifecycleOwner.lifecycle, it)
                }
            }
        }

        historyAdapter.addLoadStateListener { loadState ->
            if (loadState.append.endOfPaginationReached) {
                binding.emptyState.apply {
                    val checkedId = binding.filterChipGroup.checkedChipId

                    if (checkedId == R.id.chipFavorites) {
                        setIcon(R.drawable.ic_star)
                        setText(getString(R.string.empty_history_favorite))
                    } else {
                        setIcon(R.drawable.ic_history)
                        setText(getString(R.string.empty_history))
                    }
                }

                binding.emptyState.setVisible(historyAdapter.itemCount < 1)
            }
        }
    }

    private suspend fun scrollToHistoryEntry(event: HistoryEvent.ScrollTo) {
        if (event.filter != historyViewModel.filterFlow.value) return

        val entryIndex = event.entryIndex
        val jumpThreshold = 5
        val list = binding.historyEntryList
        val adapter = list.adapter as HistoryRecyclerAdapter
        val layout = list.layoutManager as LinearLayoutManager
        val snapshot = adapter.snapshot()
        val entryCount = snapshot.items.count { it is HistoryUiModel.EntryModel }
        val indexInLoadedEntries = entryIndex - snapshot.placeholdersBefore

        if (indexInLoadedEntries !in 0 until entryCount) {
            // Access a placeholder near the target so Paging can load around it.
            val separatorCount = snapshot.items.size - entryCount
            val nearbyPosition = when {
                indexInLoadedEntries < 0 -> (entryIndex + jumpThreshold).coerceAtMost(snapshot.placeholdersBefore - 1)
                else -> (entryIndex + separatorCount - jumpThreshold)
                    .coerceAtLeast(snapshot.placeholdersBefore + snapshot.items.size)
            }
            if (nearbyPosition !in 0 until snapshot.size) return

            list.stopScroll()
            layout.scrollToPositionWithOffset(nearbyPosition, 0)
        }

        // Separators change adapter positions as pages arrive.
        val target = adapter.onPagesUpdatedFlow
            .onStart { emit(Unit) }
            .combine(historyViewModel.filterFlow) { _, filter ->
                val current = adapter.snapshot()
                var index = current.placeholdersBefore
                val itemIndex = current.items.indexOfFirst {
                    it is HistoryUiModel.EntryModel && index++ == entryIndex
                }
                val position = if (itemIndex >= 0) {
                    val previousItem = current.items.getOrNull(itemIndex - 1)
                    val headerOffset = if (previousItem is HistoryUiModel.HeaderModel) 1 else 0
                    current.placeholdersBefore + itemIndex - headerOffset
                } else {
                    null
                }
                filter to position
            }
            .first { (filter, position) -> filter != event.filter || position != null }

        val (filter, position) = target
        if (filter != event.filter || position == null) return

        val scroller = JumpSmoothScroller(requireContext(), jumpThreshold)
        scroller.targetPosition = position
        layout.startSmoothScroll(scroller)
    }

    private fun observe() {
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    historyViewModel.event.collectLatest { event ->
                        when (event) {
                            is HistoryEvent.ScrollTo -> scrollToHistoryEntry(event)
                            is HistoryEvent.ShowDatePicker -> showDatePicker(event.oldestEntryDate)
                        }
                    }
                }
                launch {
                    historyViewModel.selectedEntry.collect(::bindBottomSheet)
                }
                launch {
                    historyViewModel.filterFlow.collect { filter ->
                        val externalFilterEnabled =
                            filter !is HistoryFilter.NoFilter && filter !is HistoryFilter.TypeFilter

                        with(binding) {
                            externalFilter.text = getText(filter.getDisplayTextResId())
                            filterScrollView.isScrollEnabled = !externalFilterEnabled
                            filterChipGroup.setVisible(!externalFilterEnabled, invisible = true)
                            externalFilter.setVisible(externalFilterEnabled)
                            externalFilterIcon.setVisible(externalFilterEnabled)
                        }
                    }
                }
            }
        }
    }

    private fun setListeners() {
        val filterChipGroup = binding.filterChipGroup

        filterChipGroup.setOnCheckedStateChangeListener { _, _ ->
            val checkedId = filterChipGroup.checkedChipId
            historyViewModel.setFilter(HistoryFilter.TypeFilter(checkedId))
        }

        binding.bottleDetails.buttonCloseBottomSheet.setOnClickListener {
            bottomSheetBehavior?.state = BottomSheetBehavior.STATE_HIDDEN
        }

        binding.bottleDetails.root.setOnClickListener {
            bottomSheetBehavior?.state = BottomSheetBehavior.STATE_EXPANDED
        }

        binding.bottleDetails.buttonShowBottle.setOnClickListener {
            historyViewModel.selectedEntry.value?.let {
                val (bottle, wine) = it.bottleAndWine
                val action = FragmentHistoryDirections.historyToBottle(wine.id, bottle.id)

                findNavController().navigate(action)
            }
        }

        binding.externalFilterIcon.setOnClickListener {
            historyViewModel.setFilter(HistoryFilter.NoFilter)
        }

        bottomSheetBehavior?.addBottomSheetCallback(object :
            BottomSheetBehavior.BottomSheetCallback() {

            override fun onStateChanged(bottomSheet: View, newState: Int) {
                val checkedId = binding.filterChipGroup.checkedChipId

                if (newState == BottomSheetBehavior.STATE_HIDDEN) {
                    if (checkedId != ChipGroup.NO_ID) {
                        historyViewModel.setFilter(HistoryFilter.TypeFilter(checkedId))
                    } else {
                        resetFilters()
                    }
                }
            }

            override fun onSlide(bottomSheet: View, slideOffset: Float) = Unit
        })
    }

    private fun showDatePicker(startDate: Long) {
        val today = MaterialDatePicker.todayInUtcMilliseconds()
        val min = min(startDate, today)
        val max = max(startDate, today)

        val constraint = CalendarConstraints.Builder()
            .setEnd(max)
            .setStart(min)
            .setValidator(object : CalendarConstraints.DateValidator {
                override fun describeContents() = -1

                override fun writeToParcel(p0: Parcel, p1: Int) = Unit

                override fun isValid(date: Long) = date in min..max
            })
            .build()

        val datePicker = MaterialDatePicker.Builder
            .datePicker()
            .setCalendarConstraints(constraint)
            .setTitleText(R.string.go_to)
            .build()

        datePicker.addOnPositiveButtonClickListener {
            it?.let { timestamp ->
                historyViewModel.requestScrollToDate(timestamp)
            }
        }

        datePicker.show(childFragmentManager, getString(R.string.tag_date_picker))
    }

    private fun bindBottomSheet(entry: BoundedHistoryEntry?) {
        if (entry == null) {
            bottomSheetBehavior?.state = BottomSheetBehavior.STATE_HIDDEN
        } else {
            val (bottle, wine) = entry.bottleAndWine
            val wineColor = ContextCompat.getColor(requireContext(), wine.color.colorRes)
            val label = if (entry.tastingWithBottles != null) {
                entry.tastingWithBottles?.tasting?.opportunity ?: ""
            } else {
                getString(entry.historyEntry.getResources().detailsLabel)
            }

            bottomSheetBehavior?.state = BottomSheetBehavior.STATE_EXPANDED

            // Ensure friends are in the correct order by forcing all chips to be inflated again
            binding.bottleDetails.friendChipGroup.removeAllViews()

            with(binding.bottleDetails) {
                ChipLoader.Builder()
                    .with(lifecycleScope)
                    .useInflater(layoutInflater)
                    .toInflate(R.layout.chip_friend)
                    .load(entry.friends)
                    .into(friendChipGroup)
                    .useAvatar(true)
                    .selectable(false)
                    .build()
                    .go()

                vintage.text = bottle.vintage.toString()

                wineDetails.wineColorIndicator.setColorFilter(wineColor)
                wineDetails.wineName.text = wine.name
                wineDetails.wineNaming.text = wine.naming
                wineDetails.organicImage.setVisible(wine.isOrganic.toBoolean())

                participants.setVisible(entry.friends.isNotEmpty(), invisible = true)
                participants.text = label

                Glide.with(requireContext())
                    .load(wine.imgPath.toUri())
                    .centerCrop()
                    .into(wineImage)
            }
        }
    }

    private fun applyBottomSheetShape() {
        val bg = MaterialShapeDrawable.createWithElevationOverlay(context).apply {
            binding.bottomSheet.let {
                elevation = it.elevation
                it.background = this
            }
        }

        binding.bottomSheet.doOnLayout {
            with(binding.bottleDetails.wineImage) {
                val diameter = marginStart * 2 + measuredWidth

                bg.shapeAppearanceModel = ShapeAppearanceModel.builder()
                    .setTopEdge(BinderEdgeTreatment(diameter.toFloat()))
                    .build()
            }
        }
    }

    private fun resetFilters() {
        binding.filterChipGroup.clearCheck()
        historyViewModel.setFilter(HistoryFilter.NoFilter)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        bottomSheetBehavior = null
        _binding = null
    }
}
