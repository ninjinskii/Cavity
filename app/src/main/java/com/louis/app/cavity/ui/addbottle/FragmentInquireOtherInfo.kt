package com.louis.app.cavity.ui.addbottle

import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Checkable
import android.widget.CompoundButton
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import com.louis.app.cavity.R
import com.louis.app.cavity.databinding.FragmentInquireOtherInfoBinding
import com.louis.app.cavity.model.Bottle
import com.louis.app.cavity.model.BottleSize
import com.louis.app.cavity.model.Tag
import com.louis.app.cavity.ui.ActivityMain
import com.louis.app.cavity.ui.ChipLoader
import com.louis.app.cavity.ui.SimpleInputDialog
import com.louis.app.cavity.ui.addbottle.viewmodel.AddBottleViewModel
import com.louis.app.cavity.ui.addbottle.viewmodel.OtherInfoManager
import com.louis.app.cavity.ui.settings.SettingsViewModel
import com.louis.app.cavity.ui.stepper.Step
import com.louis.app.cavity.ui.widget.friendpicker.FriendPickerBottomSheet
import com.louis.app.cavity.ui.widget.friendpicker.FriendPickerView
import com.louis.app.cavity.ui.widget.friendpicker.FriendPickerViewModel
import com.louis.app.cavity.util.*

class FragmentInquireOtherInfo : Step(R.layout.fragment_inquire_other_info) {
    private lateinit var otherInfoManager: OtherInfoManager
    private lateinit var pickPdf: ActivityResultLauncher<Array<String>>
    private var _binding: FragmentInquireOtherInfoBinding? = null
    private val binding get() = _binding!!
    private val settingsViewModel: SettingsViewModel by activityViewModels { SettingsViewModel.Factory }
    private val addBottleViewModel: AddBottleViewModel by viewModels(
        ownerProducer = { requireParentFragment() },
        extrasProducer = { requireParentFragment().defaultViewModelCreationExtras },
        factoryProducer = { AddBottleViewModel.Factory }
    )
    private val friendPickerViewModel: FriendPickerViewModel by viewModels(
        ownerProducer = { requireParentFragment() },
        extrasProducer = { requireParentFragment().defaultViewModelCreationExtras },
        factoryProducer = { FriendPickerViewModel.Factory }
    )

    private var lockBottomSheet = true
    private var onGiftedByCheckedChange = { binding: FragmentInquireOtherInfoBinding ->
        { _: CompoundButton, isChecked: Boolean ->
            with(binding) {
                buttonAddFriend.setVisible(isChecked)
                friendPicker.setVisible(isChecked)

                if (isChecked) {
                    showPickFriendDialog()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        pickPdf = registerForActivityResult(ActivityResultContracts.OpenDocument()) { pdfUri ->
            onPdfSelected(pdfUri)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentInquireOtherInfoBinding.bind(view)

        otherInfoManager = addBottleViewModel.otherInfoManager

        binding.apply {
            val storageLocationEnabled = settingsViewModel.getEnableBottleStorageLocation()
            storageLocationLayout.setVisible(storageLocationEnabled)
            autoAnimate.layoutTransition.setAnimateParentHierarchy(false)
            rbNormal.isChecked = true
        }

        applyInsets()
        setListeners()
        initStorageLocationDropdown()
        observe()
    }

    private fun applyInsets() {
        binding.nestedScrollView.prepareWindowInsets { view, _, _, _, _, bottom ->
            view.updatePadding(bottom = bottom)
            WindowInsetsCompat.CONSUMED
        }
    }

    private fun setListeners() {
        binding.buttonAddPdf.setOnClickListener {
            if (!otherInfoManager.hasPdf) {
                try {
                    pickPdf.launch(arrayOf("application/pdf"))
                } catch (_: ActivityNotFoundException) {
                    binding.coordinator.showSnackbar(R.string.no_file_explorer)
                }
            } else {
                onPdfRemoved()
            }
        }

        binding.buttonAddFriend.setOnClickListener { showAddFriendDialog() }

        binding.giftedBy.setOnCheckedChangeListener(onGiftedByCheckedChange(binding))

        binding.friendPicker.setConfig(
            FriendPickerView.FriendPickerConfig(
                onRootViewClick = { showPickFriendDialog() },
                onFriendCloseIconClicked = { friendPickerViewModel.updateFriendStatus(it) },
                onFriendChipClicked = { showPickFriendDialog() }
            )
        )

        binding.buttonAddTag.setOnClickListener { showAddTagDialog() }
    }

    private fun initStorageLocationDropdown() {
        val adapter = ArrayAdapter<String>(requireContext(), R.layout.item_naming)
        binding.storageLocation.setAdapter(adapter)

        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                addBottleViewModel.storageLocations.collect {
                    adapter.clear()
                    adapter.addAll(it)
                }
            }
        }
    }

    private fun observe() {
        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    addBottleViewModel.editedBottle.collect { bottle ->
                        bottle?.let(::updateFields)
                    }
                }
                launch {
                    addBottleViewModel.editedBottleHistoryEntry.collect { entry ->
                        with(binding) {
                            entry?.let {
                                val isAGift = entry.friends.isNotEmpty()
                                silentGivenBySetChecked(isAGift)
                                buttonAddFriend.setVisible(isAGift)
                                friendPicker.setVisible(isAGift)
                            }
                        }

                        lockBottomSheet = false
                    }
                }
                launch {
                    addBottleViewModel.otherInfoManager.getAllTagsWithSelection().collect {
                        ChipLoader.Builder()
                            .with(lifecycleScope)
                            .useInflater(layoutInflater)
                            .toInflate(R.layout.chip_tag)
                            .load(it)
                            .into(binding.tagChipGroup)
                            .selectable(true)
                            .doOnLongClick { view ->
                                true.also { showUpdateTagDialog(view.getTag(R.string.tag_chip_id) as Tag) }
                            }
                            .emptyText(getString(R.string.empty_tag))
                            .build()
                            .go()
                    }
                }
                launch {
                    friendPickerViewModel.selectedFriends.collect { friends ->
                        binding.friendPicker.setSelectedFriends(friends)
                        lockBottomSheet = false
                    }
                }
            }
        }
    }

    private fun silentGivenBySetChecked(checked: Boolean) {
        with(binding) {
            giftedBy.setOnCheckedChangeListener(null)
            giftedBy.isChecked = checked
            giftedBy.setOnCheckedChangeListener(onGiftedByCheckedChange(binding))
        }
    }

    private fun updateFields(editedBottle: Bottle) {
        with(binding) {
            storageLocation.setText(editedBottle.storageLocation)
            alcohol.setText(editedBottle.alcohol?.toString() ?: "")
            otherInfo.setText(editedBottle.otherInfo)
            addToFavorite.isChecked = editedBottle.isFavorite.toBoolean()
            otherInfoManager.setPdfPath(editedBottle.pdfPath)

            val checkedButtonPos = when (editedBottle.bottleSize) {
                BottleSize.SLIM -> 0
                BottleSize.SMALL -> 1
                BottleSize.NORMAL -> 2
                BottleSize.MAGNUM -> 3
            }

            (binding.rbGroupSize.getChildAt(checkedButtonPos) as Checkable).isChecked = true

            if (otherInfoManager.hasPdf) {
                buttonAddPdf.icon = ContextCompat.getDrawable(requireContext(), R.drawable.ic_close)
                buttonAddPdf.text = resources.getString(R.string.remove_pdf)
            }
        }
    }

    private fun onPdfRemoved() {
        otherInfoManager.setPdfPath("")
        binding.buttonAddPdf.icon = ContextCompat.getDrawable(requireContext(), R.drawable.ic_pdf)
        binding.buttonAddPdf.text = resources.getString(R.string.add_pdf)
    }

    private fun onPdfSelected(pdfUri: Uri?) {
        if (pdfUri == null) {
            binding.coordinator.showSnackbar(R.string.base_error)
            return
        }

        (activity as ActivityMain).requestMediaPersistentPermission(pdfUri)

        otherInfoManager.setPdfPath(pdfUri.toString())
        binding.buttonAddPdf.icon = ContextCompat.getDrawable(requireContext(), R.drawable.ic_close)
        binding.buttonAddPdf.text = getString(R.string.remove_pdf)
    }

    private fun showAddTagDialog() {
        val dialogResources = SimpleInputDialog.DialogContent(
            title = R.string.add_tag,
            hint = R.string.tag,
            icon = R.drawable.ic_tag,
        ) {
            addBottleViewModel.createTag(it)
        }

        SimpleInputDialog(requireContext(), layoutInflater, viewLifecycleOwner)
            .show(dialogResources)
    }

    private fun showAddFriendDialog() {
        val dialogResources = SimpleInputDialog.DialogContent(
            title = R.string.add_friend,
            hint = R.string.add_friend_label,
            icon = R.drawable.ic_person,
        ) {
            addBottleViewModel.createFriend(it)
        }

        SimpleInputDialog(requireContext(), layoutInflater, viewLifecycleOwner)
            .show(dialogResources)
    }

    private fun showPickFriendDialog() {
        if (lockBottomSheet) {
            return
        }

        FriendPickerBottomSheet().show(
            parentFragmentManager,
            getString(R.string.tag_friend_picker_modal_sheet)
        )
    }

    private fun showUpdateTagDialog(tag: Tag) {
        val dialogResource = SimpleInputDialog.DialogContent(
            title = R.string.rename_tag,
            hint = R.string.tag,
            icon = R.drawable.ic_tag
        ) {
            addBottleViewModel.updateTag(tag.copy(name = it))
        }

        SimpleInputDialog(requireContext(), layoutInflater, viewLifecycleOwner)
            .showForEdit(dialogResource, tag.name)
    }

    override fun requestNextPage(): Boolean {
        val tags = binding.tagChipGroup.collectAs<Tag>()
        val friends =
            if (binding.giftedBy.isChecked) friendPickerViewModel.getSelectedFriendsIds()
            else emptyList()

        with(binding) {
            otherInfoManager.submitOtherInfo(
                storageLocation.text.toString().trim(),
                alcohol.text.toString().toDoubleOrNull(),
                otherInfo.text.toString(),
                rbGroupSize.checkedButtonId,
                addToFavorite.isChecked,
                friends,
                tags
            )

            addBottleViewModel.submitBottleForm()
        }

        return true
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.buttonAddFriend.setOnClickListener(null)
        binding.giftedBy.setOnCheckedChangeListener(null)
        _binding = null
    }
}
