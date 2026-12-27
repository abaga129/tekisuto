package com.abaga129.tekisuto.ui.adapter

import android.content.res.ColorStateList
import android.text.Html
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.data.db.entity.DictionaryEntryEntity
import com.abaga129.tekisuto.databinding.ItemDictionaryMatchBinding
import com.abaga129.tekisuto.dictionary.DictionaryMatch
import com.abaga129.tekisuto.util.FrequencyShieldHelper
import com.abaga129.tekisuto.util.PitchAccentDisplayHelper
import com.google.android.material.color.MaterialColors

/** Shows dictionary matches. All data arrives ready in [DictionaryMatch]; nothing is queried here. */
class DictionaryMatchAdapter(
    private val onExportToAnki: (DictionaryMatch) -> Unit,
    private val onPlayAudio: (DictionaryMatch) -> Unit,
) : ListAdapter<DictionaryMatch, DictionaryMatchAdapter.ViewHolder>(Diff) {

    /** Hides the play buttons when the active profile has audio turned off. */
    var audioEnabled: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                notifyItemRangeChanged(0, itemCount)
            }
        }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        ViewHolder(ItemDictionaryMatchBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(getItem(position))

    inner class ViewHolder(private val binding: ItemDictionaryMatchBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(match: DictionaryMatch) = with(binding) {
            val entry = match.entry
            val context = root.context

            termText.text = if (match.isExported) "${entry.term} ✓" else entry.term
            termText.isVisible = entry.term.isNotBlank()
            readingText.text = entry.reading
            readingText.isVisible = entry.reading.isNotBlank()
            partOfSpeechText.text = entry.partOfSpeech
            partOfSpeechText.isVisible = entry.partOfSpeech.isNotBlank()
            definitionText.text = formatDefinition(entry)

            if (match.isExported) {
                dictionaryItemCard.setCardBackgroundColor(ContextCompat.getColor(context, R.color.card_exported))
                exportToAnkiButton.imageTintList =
                    ColorStateList.valueOf(ContextCompat.getColor(context, R.color.exported_hint))
            } else {
                dictionaryItemCard.setCardBackgroundColor(
                    MaterialColors.getColor(root, com.google.android.material.R.attr.colorSurface),
                )
                exportToAnkiButton.imageTintList = null
            }

            val shield = frequencyShield
            val frequency = match.frequency
            if (frequency != null && match.frequencySource != null) {
                FrequencyShieldHelper.setupFrequencyShield(
                    context,
                    shield.shieldContainer,
                    shield.shieldDictionaryName,
                    shield.shieldFrequencyValue,
                    FrequencyShieldHelper.getShortDictionaryName(match.frequencySource),
                    frequency.frequency,
                    frequency.displayValue,
                )
            } else {
                shield.shieldContainer.visibility = View.GONE
            }

            val pitchAccent = match.pitchAccent
            if (pitchAccent != null) {
                PitchAccentDisplayHelper.setupPitchAccentDisplay(context, pitchAccentDisplay.root, entry.reading, pitchAccent)
            } else {
                pitchAccentDisplay.root.visibility = View.GONE
            }

            exportToAnkiButton.setOnClickListener { onExportToAnki(match) }
            playAudioButton.isVisible = audioEnabled && entry.term.isNotBlank()
            playAudioButton.setOnClickListener { onPlayAudio(match) }
        }

        private fun formatDefinition(entry: DictionaryEntryEntity): CharSequence {
            val definition = entry.definition
            return when {
                definition.isBlank() -> itemView.context.getString(R.string.no_definition_available)
                entry.isHtmlContent || looksLikeHtml(definition) ->
                    Html.fromHtml(definition, Html.FROM_HTML_MODE_COMPACT)
                else -> definition.replace("\n", "\n\n")
            }
        }
    }

    private object Diff : DiffUtil.ItemCallback<DictionaryMatch>() {
        override fun areItemsTheSame(oldItem: DictionaryMatch, newItem: DictionaryMatch) =
            oldItem.entry.id == newItem.entry.id

        override fun areContentsTheSame(oldItem: DictionaryMatch, newItem: DictionaryMatch) = oldItem == newItem
    }

    private companion object {
        /** Older imports stored HTML without setting isHtmlContent. */
        fun looksLikeHtml(text: String) =
            text.contains("<div") || text.contains("<p>") || text.contains("<ol") || text.contains("<span")
    }
}
