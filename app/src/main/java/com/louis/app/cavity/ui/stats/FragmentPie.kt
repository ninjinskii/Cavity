package com.louis.app.cavity.ui.stats

import android.os.Bundle
import android.view.View
import androidx.annotation.StringRes
import androidx.core.content.res.ResourcesCompat
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.louis.app.cavity.R
import com.louis.app.cavity.databinding.FragmentPieBinding
import com.louis.app.cavity.domain.stats.InventoryStatFilter
import com.louis.app.cavity.domain.stats.StatGroupBy
import com.louis.app.cavity.util.setVisible
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class FragmentPie : Fragment(R.layout.fragment_pie) {
    private var _binding: FragmentPieBinding? = null
    private val binding get() = _binding!!
    private val statsViewModel: StatsViewModel by viewModels(
        ownerProducer = { requireParentFragment() },
        extrasProducer = { requireParentFragment().defaultViewModelCreationExtras },
        factoryProducer = { StatsViewModel.Factory }
    )

    // Support android api < 33
    @Suppress("DEPRECATION")
    private val statGroupBy by lazy {
        requireArguments().getSerializable(STAT_GROUP_BY)!! as StatGroupBy
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentPieBinding.bind(view)
        binding.title.text = requireContext().getString(requireArguments().getInt(TITLE_RES))

        setListeners()
        disableParentLayoutAnimations()

        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    statsViewModel.screenState.collectLatest { state ->
                        with(binding) {
                            toggleGivenBottle.setVisible(state.showIncludeGivenBottlesOption)
                            givenBottle.setVisible(state.showIncludeGivenBottlesOption)
                        }
                    }
                }

                launch {
                    statsViewModel.pageState(statGroupBy).collectLatest { state ->
                        binding.update(state)
                    }
                }

                launch {
                    statsViewModel.pieResults(statGroupBy).collectLatest {
                        binding.pieView.setPieSlices(it, anim = true)
                    }
                }

                launch {
                    statsViewModel.pieComparisons(statGroupBy).collectLatest {
                        binding.comparisonPieView.setPieSlices(it, anim = true)
                    }
                }

                launch {
                    statsViewModel.totalBottlesCount(statGroupBy).collectLatest {
                        binding.total.text = resources.getString(R.string.total, it)
                    }
                }
            }
        }
    }

    private fun setListeners() {
        binding.buttonStock.isChecked = true

        binding.buttonGroupSwitchStat.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) {
                return@addOnButtonCheckedListener
            }

            val statFilter = InventoryStatFilter.fromButtonId(checkedId)
            statsViewModel.setStatFilter(statGroupBy, statFilter)
        }

        binding.toggleGivenBottle.apply {
            thumbDrawable = ResourcesCompat.getDrawable(
                resources,
                R.drawable.switch_thumb,
                requireContext().theme
            )

            setOnCheckedChangeListener { _, isChecked ->
                statsViewModel.setIncludeGifts(statGroupBy, isChecked)
            }
        }

        binding.givenBottle.setOnClickListener {
            binding.toggleGivenBottle.toggle()
        }
    }

    /**
     * Prevents ViewPager exception when both view pager and a view are doing animations
     * at the same time
     */
    private fun disableParentLayoutAnimations() {
        binding.root.layoutTransition?.setAnimateParentHierarchy(false)
    }

    private fun FragmentPieBinding.update(state: StatPageUiState) {
        val comparisonStart = if (state.statsTimeSpan.year != 0)
            state.statsTimeSpan.year.toString()
        else
            requireContext().getString(R.string.combined)

        comparisonText.text = getString(
            R.string.comparison, comparisonStart, state.comparisonTimeSpan.year.toString()
        )
        comparisonPieView.setVisible(state.comparisonEnabled)
        comparisonText.setVisible(state.comparisonEnabled)
        buttonGroupSwitchStat.setVisible(!state.comparisonEnabled)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val TITLE_RES = "com.louis.app.cavity.ui.home.FragmentPie.TITLE_RES"
        private const val STAT_GROUP_BY = "com.louis.app.cavity.ui.home.FragmentPie.STAT_GROUP_BY"

        // Used by StatsPagerAdapter
        fun newInstance(statGroupBy: StatGroupBy, @StringRes titleRes: Int): FragmentPie {
            return FragmentPie().apply {
                arguments = bundleOf(
                    STAT_GROUP_BY to statGroupBy,
                    TITLE_RES to titleRes
                )
            }
        }
    }
}
