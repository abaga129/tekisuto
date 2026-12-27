package com.abaga129.tekisuto.ui.whitelist

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.data.repository.AppWhitelistRepository.App
import com.abaga129.tekisuto.databinding.ItemAppBinding

/** Installed apps with a checkbox each; [filter] narrows by name or package. */
class AppWhitelistAdapter(
    private val apps: List<App>,
    private val selected: MutableSet<String>,
    private val onToggle: (App, Boolean) -> Unit,
) : RecyclerView.Adapter<AppWhitelistAdapter.Holder>() {

    private var visible = apps

    fun filter(query: String) {
        visible = if (query.isBlank()) apps else apps.filter {
            it.appName.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true)
        }
        notifyDataSetChanged()
    }

    override fun getItemCount() = visible.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemAppBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(visible[position])

    inner class Holder(private val binding: ItemAppBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(app: App) = with(binding) {
            appName.text = app.appName
            packageName.text = app.packageName
            val pm = root.context.packageManager
            runCatching { appIcon.setImageDrawable(pm.getApplicationIcon(app.packageName)) }
                .onFailure { appIcon.setImageResource(R.drawable.ic_app_default) }

            checkbox.setOnCheckedChangeListener(null)
            checkbox.isChecked = app.packageName in selected
            checkbox.setOnCheckedChangeListener { _, checked ->
                if (checked) selected += app.packageName else selected -= app.packageName
                onToggle(app, checked)
            }
            root.setOnClickListener { checkbox.toggle() }
        }
    }
}
