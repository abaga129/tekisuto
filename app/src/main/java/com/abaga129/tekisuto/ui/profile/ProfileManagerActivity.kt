package com.abaga129.tekisuto.ui.profile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.PopupMenu
import android.widget.Toast
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.data.db.entity.ProfileEntity
import com.abaga129.tekisuto.databinding.ActivityProfileManagerBinding
import com.abaga129.tekisuto.databinding.DialogProfileEditBinding
import com.abaga129.tekisuto.databinding.ItemProfileBinding
import com.abaga129.tekisuto.ui.BaseActivity
import dagger.hilt.android.AndroidEntryPoint
import java.text.DateFormat

/** Lists profiles. Tap one to make it active; the menu renames or deletes. */
@AndroidEntryPoint
class ProfileManagerActivity : BaseActivity() {

    private val viewModel: ProfileManagerViewModel by viewModels()
    private val adapter = ProfileAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val binding = ActivityProfileManagerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        padForSystemBars()
        showUpButton(getString(R.string.profile_manager_title))

        binding.profileRecyclerView.layoutManager = LinearLayoutManager(this)
        binding.profileRecyclerView.adapter = adapter
        binding.addProfileButton.setOnClickListener { showEditDialog(null) }

        viewModel.state.collectWhileStarted { state ->
            adapter.activeId = state.activeId
            adapter.submitList(state.profiles)
            binding.noProfilesText.isVisible = state.profiles.isEmpty()
        }
    }

    private fun showEditDialog(profile: ProfileEntity?) {
        val dialog = DialogProfileEditBinding.inflate(layoutInflater)
        dialog.dialogTitle.setText(if (profile == null) R.string.add_profile else R.string.edit_profile)
        dialog.profileNameInput.setText(profile?.name)
        dialog.defaultProfileCheckbox.isVisible = profile == null
        dialog.defaultProfileCheckbox.setText(R.string.switch_to_new_profile)

        val alert = AlertDialog.Builder(this).setView(dialog.root).create()
        dialog.cancelButton.setOnClickListener { alert.dismiss() }
        dialog.saveButton.setOnClickListener {
            val name = dialog.profileNameInput.text?.toString()?.trim().orEmpty()
            if (name.isEmpty()) {
                dialog.profileNameLayout.error = getString(R.string.profile_name_hint)
                return@setOnClickListener
            }
            if (profile == null) viewModel.create(name, dialog.defaultProfileCheckbox.isChecked) else viewModel.rename(profile, name)
            alert.dismiss()
        }
        alert.show()
    }

    private fun showOptions(anchor: View, profile: ProfileEntity) {
        PopupMenu(this, anchor).apply {
            menuInflater.inflate(R.menu.profile_menu, menu)
            menu.findItem(R.id.action_set_default).isVisible = false
            menu.findItem(R.id.action_delete).isVisible = adapter.itemCount > 1
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    R.id.action_edit -> showEditDialog(profile)
                    R.id.action_delete -> confirmDelete(profile)
                }
                true
            }
        }.show()
    }

    private fun confirmDelete(profile: ProfileEntity) {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_profile)
            .setMessage(R.string.delete_profile_confirm)
            .setPositiveButton(R.string.delete_profile) { _, _ -> viewModel.delete(profile) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private inner class ProfileAdapter : ListAdapter<ProfileEntity, ProfileAdapter.Holder>(Diff) {
        var activeId: Long? = null
            set(value) {
                if (field != value) {
                    field = value
                    notifyItemRangeChanged(0, itemCount)
                }
            }

        private val dateFormat = DateFormat.getDateInstance(DateFormat.MEDIUM)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(ItemProfileBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

        inner class Holder(private val binding: ItemProfileBinding) : RecyclerView.ViewHolder(binding.root) {
            fun bind(profile: ProfileEntity) {
                binding.profileNameText.text = profile.name
                binding.profileDateText.text = dateFormat.format(profile.createdDate)
                binding.profileDefaultChip.isVisible = profile.id == activeId
                binding.profileDefaultChip.setText(R.string.active_profile)
                binding.root.setOnClickListener {
                    viewModel.activate(profile)
                    Toast.makeText(this@ProfileManagerActivity, getString(R.string.profile_switched, profile.name), Toast.LENGTH_SHORT).show()
                }
                binding.profileOptionsButton.setOnClickListener { showOptions(it, profile) }
            }
        }
    }

    private object Diff : DiffUtil.ItemCallback<ProfileEntity>() {
        override fun areItemsTheSame(oldItem: ProfileEntity, newItem: ProfileEntity) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: ProfileEntity, newItem: ProfileEntity) = oldItem == newItem
    }
}
