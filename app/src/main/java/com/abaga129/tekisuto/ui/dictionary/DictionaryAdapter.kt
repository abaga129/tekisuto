package com.abaga129.tekisuto.ui.dictionary

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.data.db.entity.DictionaryMetadataEntity
import com.abaga129.tekisuto.databinding.ItemDictionaryBinding

/** Imported dictionaries with priority arrows, a delete button and a "use in profile" box. */
class DictionaryAdapter(
    private val onDelete: (DictionaryMetadataEntity) -> Unit,
    private val onMove: (position: Int, offset: Int) -> Unit,
    private val onInProfileChanged: (DictionaryMetadataEntity, Boolean) -> Unit,
) : ListAdapter<DictionaryItem, DictionaryAdapter.Holder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemDictionaryBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(getItem(position))

    inner class Holder(private val binding: ItemDictionaryBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: DictionaryItem) = with(binding) {
            val dictionary = item.dictionary
            val context = root.context
            dictionaryTitle.text = dictionary.title
            dictionaryInfo.text = buildList {
                add(context.getString(R.string.dictionary_author, dictionary.author.ifEmpty { "Unknown" }))
                add(context.getString(R.string.dictionary_entry_count, dictionary.entryCount))
                if (dictionary.sourceLanguage.isNotEmpty() && dictionary.targetLanguage.isNotEmpty()) {
                    add(context.getString(R.string.dictionary_languages, dictionary.sourceLanguage.uppercase(), dictionary.targetLanguage.uppercase()))
                }
            }.joinToString("\n")
            dictionaryPriority.text = context.getString(R.string.dictionary_priority_format, bindingAdapterPosition + 1)

            profileCheckbox.setOnCheckedChangeListener(null)
            profileCheckbox.isChecked = item.inProfile
            profileCheckbox.setOnCheckedChangeListener { _, checked -> onInProfileChanged(dictionary, checked) }

            val position = bindingAdapterPosition
            btnUp.isEnabled = position > 0
            btnUp.alpha = if (btnUp.isEnabled) 1f else 0.3f
            btnDown.isEnabled = position < itemCount - 1
            btnDown.alpha = if (btnDown.isEnabled) 1f else 0.3f
            btnUp.setOnClickListener { onMove(bindingAdapterPosition, -1) }
            btnDown.setOnClickListener { onMove(bindingAdapterPosition, 1) }
            btnDelete.setOnClickListener { onDelete(dictionary) }
        }
    }

    private object Diff : DiffUtil.ItemCallback<DictionaryItem>() {
        override fun areItemsTheSame(oldItem: DictionaryItem, newItem: DictionaryItem) = oldItem.dictionary.id == newItem.dictionary.id
        override fun areContentsTheSame(oldItem: DictionaryItem, newItem: DictionaryItem) = oldItem == newItem
    }
}
