package com.abaga129.tekisuto.util

import android.content.Context
import com.abaga129.tekisuto.text.PitchAccent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.abaga129.tekisuto.R

/**
 * Helper class for displaying pitch accent information in a Yomichan-style format
 * Provides visual graphs and formatted text for Japanese pitch accent patterns
 */
object PitchAccentDisplayHelper {
        
        /**
         * Setup the complete pitch accent display including graph and text
         *
         * @param context The context for accessing resources
         * @param container The main container for the pitch accent display
         * @param reading The reading of the word (hiragana/katakana)
         * @param pitchAccent The pitch accent pattern (number or formatted string)
         */
        fun setupPitchAccentDisplay(
            context: Context,
            container: LinearLayout,
            reading: String,
            pitchAccent: String
        ) {
            // Find child views
            val readingView = container.findViewById<TextView>(R.id.pitch_accent_reading)
            val graphContainer = container.findViewById<LinearLayout>(R.id.pitch_graph_container)
            val patternTypeView = container.findViewById<TextView>(R.id.pitch_pattern_type)
            
            if (readingView == null || graphContainer == null) {
                container.visibility = View.GONE
                return
            }
            
            // Parse the pitch accent data
            val pitchData = parsePitchAccentData(reading, pitchAccent)
            if (pitchData == null) {
                container.visibility = View.GONE
                return
            }
            
            // Setup the reading text with pitch markings
            setupReadingText(context, readingView, pitchData)
            
            // Setup the visual pitch graph
            setupPitchGraph(context, graphContainer, pitchData)
            
            // Setup pattern type indicator if needed
            if (patternTypeView != null) {
                setupPatternType(context, patternTypeView, pitchData)
            }
            
            // Make the container visible
            container.visibility = View.VISIBLE
        }
        
        /**
         * Hide the pitch accent display
         */
        fun hidePitchAccentDisplay(container: LinearLayout) {
            container.visibility = View.GONE
        }
        
        private data class PitchAccentData(
            val reading: String,
            val pitchPosition: Int,
            val morae: List<String>,
            val patternType: PitchAccent.Pattern,
            val visualPattern: String,
        )

        private fun parsePitchAccentData(reading: String, pitchAccent: String): PitchAccentData? {
            val accent = PitchAccent.parse(reading, pitchAccent) ?: return null
            return PitchAccentData(reading, accent.downstep, accent.morae, accent.pattern, accent.marked())
        }

        /**
         * Setup the reading text with pitch accent markings
         */
        private fun setupReadingText(context: Context, textView: TextView, pitchData: PitchAccentData) {
            val spannableString = SpannableString(pitchData.visualPattern)
            
            // Apply styling to pitch drop markers
            val dropArrowIndex = pitchData.visualPattern.indexOf("↓")
            if (dropArrowIndex >= 0) {
                spannableString.setSpan(
                    ForegroundColorSpan(ContextCompat.getColor(context, R.color.accent_drop_color)),
                    dropArrowIndex,
                    dropArrowIndex + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                spannableString.setSpan(
                    StyleSpan(android.graphics.Typeface.BOLD),
                    dropArrowIndex,
                    dropArrowIndex + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            
            textView.text = spannableString
        }
        
        /**
         * Setup the visual pitch graph using dots and lines
         */
        private fun setupPitchGraph(context: Context, container: LinearLayout, pitchData: PitchAccentData) {
            container.removeAllViews()
            
            val morae = pitchData.morae
            val pitchPosition = pitchData.pitchPosition
            
            if (morae.isEmpty()) return
            
            // Calculate pitch levels for each mora
            val pitchLevels = calculatePitchLevels(morae.size, pitchPosition)
            
            // Create visual elements for each mora
            for (i in morae.indices) {
                // Add pitch dot
                val dot = createPitchDot(context, pitchLevels[i])
                container.addView(dot)
                
                // Add connecting line (except for last element)
                if (i < morae.size - 1) {
                    val line = createConnectingLine(context, pitchLevels[i], pitchLevels[i + 1])
                    container.addView(line)
                }
            }
        }
        
        private fun calculatePitchLevels(moraeCount: Int, pitchPosition: Int): List<Boolean> =
            PitchAccent(List(moraeCount) { "" }, pitchPosition).levels

        /**
         * Create a pitch dot view
         */
        private fun createPitchDot(context: Context, isHigh: Boolean): View {
            val dot = View(context)
            val size = dpToPx(context, 6)
            val layoutParams = LinearLayout.LayoutParams(size, size)
            
            // Position the dot based on pitch level
            if (isHigh) {
                layoutParams.topMargin = dpToPx(context, 4)
            } else {
                layoutParams.topMargin = dpToPx(context, 14)
            }
            layoutParams.marginEnd = dpToPx(context, 2)
            
            dot.layoutParams = layoutParams
            
            // Style the dot
            val drawable = GradientDrawable()
            drawable.shape = GradientDrawable.OVAL
            drawable.setColor(ContextCompat.getColor(context, 
                if (isHigh) R.color.pitch_high else R.color.pitch_low))
            dot.background = drawable
            
            return dot
        }
        
        /**
         * Create a connecting line between pitch dots
         */
        private fun createConnectingLine(context: Context, fromHigh: Boolean, toHigh: Boolean): View {
            val line = View(context)
            val width = dpToPx(context, 12)
            val height = dpToPx(context, 2)
            
            val layoutParams = LinearLayout.LayoutParams(width, height)
            
            // Position based on pitch transition
            when {
                fromHigh && toHigh -> layoutParams.topMargin = dpToPx(context, 7)      // High to high
                !fromHigh && !toHigh -> layoutParams.topMargin = dpToPx(context, 17)  // Low to low
                fromHigh && !toHigh -> layoutParams.topMargin = dpToPx(context, 12)   // High to low (diagonal)
                !fromHigh && toHigh -> layoutParams.topMargin = dpToPx(context, 12)   // Low to high (diagonal)
            }
            
            line.layoutParams = layoutParams
            line.setBackgroundColor(ContextCompat.getColor(context, R.color.pitch_connector))
            
            return line
        }
        
        /**
         * Setup pattern type indicator
         */
        private fun setupPatternType(context: Context, textView: TextView, pitchData: PitchAccentData) {
            val patternText = "[${pitchData.pitchPosition}] ${pitchData.patternType.japanese}"
            textView.text = patternText
            textView.visibility = View.VISIBLE
        }
        
        /**
         * Convert dp to pixels
         */
        private fun dpToPx(context: Context, dp: Int): Int {
            return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                dp.toFloat(),
                context.resources.displayMetrics
            ).toInt()
        }
    }
