package com.abaga129.tekisuto.debug

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Debug-only screen that shows large black-on-white lines of text, so tests have something
 * stable for the floating button to scan and translate. Not part of release builds.
 */
class SampleTextActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val lines = intent.getStringArrayExtra(EXTRA_LINES) ?: arrayOf(DEFAULT_TEXT)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.WHITE)
        }
        lines.forEach { line ->
            column.addView(
                TextView(this).apply {
                    text = line
                    setTextColor(Color.BLACK)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 34f)
                    gravity = Gravity.CENTER
                    setPadding(0, 48, 0, 48)
                },
            )
        }
        setContentView(column)
    }

    companion object {
        const val EXTRA_LINES = "lines"
        const val DEFAULT_TEXT = "猫が好きです"

        fun intent(context: Context, vararg lines: String): Intent =
            Intent(context, SampleTextActivity::class.java)
                .putExtra(EXTRA_LINES, arrayOf(*lines))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
