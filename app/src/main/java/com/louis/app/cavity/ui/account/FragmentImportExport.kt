package com.louis.app.cavity.ui.account

import android.os.Bundle
import android.view.View
import androidx.annotation.StringRes
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.TextViewCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.navArgs
import androidx.work.WorkInfo
import kotlinx.coroutines.launch
import com.louis.app.cavity.R
import com.louis.app.cavity.databinding.FragmentImportExportBinding
import com.louis.app.cavity.domain.Environment
import com.louis.app.cavity.worker.UploadWorker
import com.louis.app.cavity.ui.navigation.ImportExportRoute
import com.louis.app.cavity.ui.navigation.navigate
import com.louis.app.cavity.util.DateFormatter
import com.louis.app.cavity.util.prepareWindowInsets
import com.louis.app.cavity.util.setVisible
import com.louis.app.cavity.util.setupNavigation
import com.louis.app.cavity.util.showSnackbar
import com.robinhood.ticker.TickerUtils

class FragmentImportExport : Fragment(R.layout.fragment_import_export) {
    private var _binding: FragmentImportExportBinding? = null
    private val binding get() = _binding!!
    private val loginViewModel: LoginViewModel by activityViewModels { LoginViewModel.Factory }
    private val importExportViewModel: ImportExportViewModel by activityViewModels {
        ImportExportViewModel.Factory
    }
    private val args: FragmentImportExportArgs by navArgs()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentImportExportBinding.bind(view)

        setupNavigation(binding.appBar.toolbar)

        with(importExportViewModel) {
            fetchHealth(args.isImport)
            fetchDistantBottleCount()
            fetchLocalBottleCount()
        }

        applyInsets()
        initTickerViews()
        updateUiState()
        observe()
        setListeners()
    }

    private fun applyInsets() {
        binding.appBar.toolbarLayout.prepareWindowInsets { view, _, left, top, right, _ ->
            view.updatePadding(left = left, right = right, top = top)
            WindowInsetsCompat.CONSUMED
        }

        binding.scrollView.prepareWindowInsets { view, _, left, _, right, bottom ->
            view.updatePadding(left = left, right = right, bottom = bottom)
            WindowInsetsCompat.CONSUMED
        }
    }

    private fun initTickerViews() {
        val textAppearanceApplier = AppCompatTextView(requireContext()).apply {
            TextViewCompat.setTextAppearance(this, R.style.TextAppearance_Cavity_Caption)
        }

        binding.bottles.apply {
            textPaint.typeface = textAppearanceApplier.paint.typeface
            setCharacterLists(TickerUtils.provideNumberList())
        }

        binding.deviceBottles.apply {
            textPaint.typeface = textAppearanceApplier.paint.typeface
            setCharacterLists(TickerUtils.provideNumberList())
        }

        binding.lastAction.apply {
            textPaint.typeface = textAppearanceApplier.paint.typeface
            setCharacterLists(TickerUtils.provideAlphabeticalList())
        }
    }

    private fun updateUiState() {
        val import = args.isImport
        val arrowSrc = if (import) R.drawable.ic_arrow_down else R.drawable.ic_arrow_up
        val btn = if (import) R.string.import_ else R.string.export
        val btnSrc = if (import) R.drawable.ic_import else R.drawable.ic_export
        val healthcheck =
            if (import) R.string.healthcheck_import_warn else R.string.healthcheck_export_warn
        val explanation =
            if (import) R.string.backup_erasure_warn_import else R.string.backup_erasure_warn_export

        with(binding) {
            arrow.setImageResource(arrowSrc)
            erasureWarn.text = getString(explanation)
            warn.text = getString(healthcheck)
            submit.text = getString(btn)
            submit.setIconResource(btnSrc)
            cellar.text = getString(R.string.current_device, Environment.getDeviceName())
        }
    }

    private fun observe() {
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    loginViewModel.uiState.collect { loginState ->
                        val account = loginState.account
                        if (account == null) {
                            navigate(ImportExportRoute.Login)
                            return@collect
                        }

                        val fallback = getString(R.string.unknown)
                        binding.backup.text = getString(R.string.backup_device_name, account.lastUser ?: fallback)

                        val date = DateFormatter.formatDate(account.lastUpdateTime, "dd MMMM yyyy, HH:mm")
                        binding.lastAction.text = getString(R.string.last_action, date)
                    }
                }
                launch {
                    importExportViewModel.uiState.collect { state ->
                        changeWarningVisibility(state.health)
                        binding.progressBar.setVisible(state.isLoading, invisible = true)
                        state.distantBottleCount?.let {
                            val text = resources.getQuantityString(R.plurals.bottles, it, it)
                            binding.bottles.text = text
                        }
                        state.localBottleCount?.let {
                            val text = resources.getQuantityString(R.plurals.bottles, it, it)
                            binding.deviceBottles.text = text
                        }
                    }
                }
                launch {
                    importExportViewModel.event.collect { event ->
                        when (event) {
                            is ImportExportEvent.UserFeedback ->
                                binding.coordinator.showSnackbar(event.resId)
                            is ImportExportEvent.UserFeedbackString ->
                                binding.coordinator.showSnackbar(event.message)
                            is ImportExportEvent.NavigateToLogin ->
                                navigate(ImportExportRoute.Login)
                        }
                    }
                }
                launch {
                    importExportViewModel.workProgress.collect {
                        if (it != null) {
                            when (it.state) {
                                WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING -> {
                                    binding.progressBar.setVisible(true)
                                }

                                WorkInfo.State.FAILED -> {
                                    binding.progressBar.setVisible(false)
                                    binding.coordinator.showSnackbar(R.string.base_error)
                                    importExportViewModel.pruneWorks()
                                }

                                WorkInfo.State.SUCCEEDED -> {
                                    val message: Int
                                    val isUpload = it.tags.contains(UploadWorker.WORK_TAG)

                                    importExportViewModel.preventHealthCheckSpam = false

                                    message = if (isUpload) {
                                        loginViewModel.updateAccountLastUpdateLocally()
                                        R.string.export_done
                                    } else {
                                        R.string.import_done
                                    }

                                    binding.progressBar.setVisible(false)
                                    binding.coordinator.showSnackbar(message)

                                    with(importExportViewModel) {
                                        fetchLocalBottleCount()
                                        fetchDistantBottleCount()
                                        pruneWorks()
                                    }
                                }

                                WorkInfo.State.CANCELLED -> {
                                    importExportViewModel.pruneWorks()
                                }

                                else -> Unit
                            }
                        } else {
                            binding.progressBar.setVisible(false)
                        }
                    }
                }
            }
        }
    }

    private fun setListeners() {
        binding.confirmDanger.setOnClickListener {
            changeWarningVisibility(null)
        }

        binding.submit.setOnClickListener {
            importExportViewModel.run {
                if (args.isImport) import() else export()
            }
        }
    }

    private fun changeWarningVisibility(@StringRes text: Int?) {
        val isWarn = text !== null

        with(binding) {
            submit.isEnabled = !isWarn
            text?.let { warn.text = getString(it) }
            healthcheckWarn.setVisible(isWarn)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
