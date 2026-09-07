package com.louis.app.cavity.ui.addwine

import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Bundle
import android.os.Parcelable
import android.view.View
import android.widget.ArrayAdapter
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.navArgs
import com.bumptech.glide.Glide
import com.google.android.material.chip.Chip
import com.louis.app.cavity.R
import com.louis.app.cavity.databinding.FragmentAddWineBinding
import com.louis.app.cavity.model.County
import com.louis.app.cavity.model.WineColor
import com.louis.app.cavity.ui.ActivityMain
import com.louis.app.cavity.ui.ChipLoader
import com.louis.app.cavity.ui.SimpleInputDialog
import com.louis.app.cavity.ui.manager.AddItemViewModel
import com.louis.app.cavity.util.*
import androidx.core.net.toUri
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.louis.app.cavity.ui.home.FragmentHome.Companion.ADD_WINE_RESULT_KEY
import com.louis.app.cavity.ui.navigation.AddWineRoute
import com.louis.app.cavity.ui.navigation.navigateUp
import com.louis.app.cavity.ui.navigation.fragmentResultListener
import com.louis.app.cavity.ui.navigation.navigate
import com.louis.app.cavity.ui.navigation.putFragmentResult
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.parcelize.Parcelize

class FragmentAddWine : Fragment(R.layout.fragment_add_wine) {
    private lateinit var pickImage: ActivityResultLauncher<Array<String>>
    private var _binding: FragmentAddWineBinding? = null
    private val binding get() = _binding!!
    private val addItemViewModel: AddItemViewModel by activityViewModels()
    private val addWineViewModel: AddWineViewModel by viewModels { AddWineViewModel.Factory }
    private val args: FragmentAddWineArgs by navArgs()
    private lateinit var namingAdapter: ArrayAdapter<String>

    companion object {
        const val CAMERA_RESULT_KEY = "com.louis.app.cavity.ui.CAMERA_RESULT_KEY"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        pickImage = registerForActivityResult(ActivityResultContracts.OpenDocument()) { imageUri ->
            onImageSelected(imageUri)
        }

    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        postponeEnterTransition()
        view.doOnPreDraw { startPostponedEnterTransition() }

        _binding = FragmentAddWineBinding.bind(view)

        setupNavigation(binding.appBar.toolbar)

        if (args.editedWineId != 0L) {
            binding.appBar.toolbar.title = getString(R.string.edit_wine_title)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                addWineViewModel.event.collect {
                    when (it) {
                        is AddWineEvent.WineSaved -> {
                            val result = Result(it.wine.id, it.wine.countyId)
                            putFragmentResult(ADD_WINE_RESULT_KEY, result)
                            navigateUp()
                        }
                    }
                }
            }
        }

        applyInsets()
        listenForCameraResult()
        setupDropdown()
        setListeners()
        setFormListeners()
        observeState()
    }

    private fun applyInsets() {
        binding.appBar.toolbarLayout.prepareWindowInsets { view, _, left, top, right, _ ->
            view.updatePadding(left = left, top = top, right = right)
            WindowInsetsCompat.CONSUMED
        }

        binding.nestedScrollView.prepareWindowInsets { view, _, left, _, right, bottom ->
            view.updatePadding(left = left, right = right, bottom = bottom)
            WindowInsetsCompat.CONSUMED
        }
    }

    private fun listenForCameraResult() {
        fragmentResultListener<FragmentCamera.Result>(CAMERA_RESULT_KEY) { result ->
            result?.let {
                addWineViewModel.onImageChanged(it.imageUri)
            }
        }
    }

    private fun setupDropdown() {
        namingAdapter = ArrayAdapter(requireContext(), R.layout.item_naming)
        binding.naming.setAdapter(namingAdapter)
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    addWineViewModel.state
                        .map { it.counties to it.form.selectedCountyId }
                        .distinctUntilChanged()
                        .collect { (counties, selectedCountyId) ->
                            renderCounties(counties, selectedCountyId)
                        }
                }
                launch {
                    addWineViewModel.state
                        .map { state: AddWineUiState -> state.namings }
                        .distinctUntilChanged()
                        .collect(::renderNamings)
                }
                launch {
                    addWineViewModel.state
                        .map { formState ->
                            formState.form.copy(selectedCountyId = null, imagePath = "")
                        }
                        .distinctUntilChanged()
                        .collect(::renderForm)
                }
                launch {
                    addWineViewModel.state
                        .map { it.form.imagePath }
                        .distinctUntilChanged()
                        .collect(::loadImage)
                }
            }
        }
    }

    private fun renderCounties(counties: List<County>, selectedCountyId: Long?) {
        binding.buttonAddCountyIfEmpty.setVisible(counties.isEmpty())

        ChipLoader.Builder()
            .with(viewLifecycleOwner.lifecycleScope)
            .useInflater(layoutInflater)
            .load(counties)
            .into(binding.countyChipGroup)
            .preselect(selectedCountyId ?: -1L)
            .doOnClick(::setCounty)
            .build()
            .go()
    }

    private fun renderNamings(namings: List<String>) {
        namingAdapter.clear()
        namingAdapter.addAll(namings)
    }

    private fun renderForm(form: AddWineForm) {
        with(binding) {
            if (naming.text?.toString() != form.naming) naming.setText(form.naming)
            if (name.text?.toString() != form.name) name.setText(form.name)
            if (cuvee.text?.toString() != form.cuvee) cuvee.setText(form.cuvee)
            if (colorChipGroup.checkedChipId != form.color.chipId()) {
                colorChipGroup.check(form.color.chipId())
            }
            if (organicWine.isChecked != form.isOrganic) organicWine.isChecked = form.isOrganic
        }
    }

    private fun setListeners() {
        binding.submitAddWine.setOnClickListener {
            with(binding) {
                root.hideKeyboard()

                val valid = namingLayout.validate() and nameLayout.validate()

                if (valid) {
                    addWineViewModel.saveWine()
                }
            }
        }

        binding.buttonAddCounty.setOnClickListener {
            showCountyDialog()
        }

        binding.buttonAddCountyIfEmpty.setOnClickListener {
            showCountyDialog()
        }

        binding.buttonBrowsePhoto.setOnClickListener {
            try {
                pickImage.launch(arrayOf("image/*"))
            } catch (_: ActivityNotFoundException) {
                binding.coordinator.showSnackbar(R.string.no_file_explorer)
            }
        }

        binding.buttonTakePhoto.setOnClickListener {
            navigate(AddWineRoute.Camera)
        }

        binding.buttonRemoveWineImage.setOnClickListener {
            addWineViewModel.onImageChanged("")
        }
    }

    private fun setFormListeners() {
        binding.name.doAfterTextChanged { addWineViewModel.onNameChanged(it?.toString().orEmpty()) }
        binding.naming.doAfterTextChanged { addWineViewModel.onNamingChanged(it?.toString().orEmpty()) }
        binding.cuvee.doAfterTextChanged { addWineViewModel.onCuveeChanged(it?.toString().orEmpty()) }
        binding.organicWine.setOnCheckedChangeListener { _, isChecked ->
            addWineViewModel.onOrganicChanged(isChecked)
        }
        binding.colorChipGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            checkedIds.singleOrNull()?.let { checkedId ->
                addWineViewModel.onColorSelected(checkedId.toWineColor())
            }
        }
    }

    private fun showCountyDialog() {
        val dialogResources = SimpleInputDialog.DialogContent(
            title = R.string.add_county,
            hint = R.string.county
        ) {
            addItemViewModel.insertCounty(it.trim())
        }

        SimpleInputDialog(requireContext(), layoutInflater, viewLifecycleOwner)
            .show(dialogResources)
    }

    private fun onImageSelected(imageUri: Uri?) {
        if (imageUri == null) {
            binding.coordinator.showSnackbar(R.string.base_error)
            return
        }

        (activity as ActivityMain).requestMediaPersistentPermission(imageUri)

        addWineViewModel.onImageChanged(imageUri.toString())
    }

    private fun loadImage(uri: String) {
        if (uri.isNotEmpty()) {
            Glide.with(requireContext())
                .load(uri.toUri())
                .centerCrop()
                .into(binding.wineMiniImage)

            binding.nestedScrollView.run { post { scrollTo(0, height) } }
            toggleImageViews(true)
        } else {
            toggleImageViews(false)
        }
    }

    private fun toggleImageViews(hasImage: Boolean) {
        with(binding) {
            buttonRemoveWineImage.setVisible(hasImage)
            hexagonPreview.setVisible(hasImage)
            buttonBrowsePhoto.setVisible(!hasImage)
            buttonTakePhoto.setVisible(!hasImage)
            textButtonTakePhoto.setVisible(!hasImage)
            textButtonBrowsePhoto.setVisible(!hasImage)
        }
    }

    private fun setCounty(view: View) {
        val county = view.getTag(R.string.tag_chip_id) as County?
        county?.let { addWineViewModel.onCountySelected(it.id) }
    }

    private fun Int.toWineColor() = when (this) {
        R.id.colorRed -> WineColor.RED
        R.id.colorWhite -> WineColor.WHITE
        R.id.colorSweet -> WineColor.SWEET
        else -> WineColor.ROSE
    }

    private fun WineColor.chipId() = when (this) {
        WineColor.RED -> R.id.colorRed
        WineColor.WHITE -> R.id.colorWhite
        WineColor.SWEET -> R.id.colorSweet
        WineColor.ROSE -> R.id.colorRose
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    @Parcelize
    data class Result(val wineId: Long, val countyId: Long) : Parcelable
}
