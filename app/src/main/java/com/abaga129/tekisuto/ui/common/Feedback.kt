package com.abaga129.tekisuto.ui.common

import android.app.Activity
import android.content.Intent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import com.abaga129.tekisuto.R
import com.abaga129.tekisuto.anki.AnkiRepository
import com.abaga129.tekisuto.anki.AnkiRepository.ExportResult
import com.abaga129.tekisuto.speech.SpeechService
import com.abaga129.tekisuto.ui.anki.AnkiDroidConfigActivity
import com.abaga129.tekisuto.ui.settings.SettingsActivity

/** Registers the launcher that asks for AnkiDroid's permission. Call during onCreate. */
fun ComponentActivity.registerAnkiPermission(): ActivityResultLauncher<String> =
    registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) Toast.makeText(this, R.string.anki_permission_denied, Toast.LENGTH_LONG).show()
    }

/** Tells the user how an Anki export went, and helps fix what's missing. */
fun Activity.showExportResult(result: ExportResult, permission: ActivityResultLauncher<String>) {
    val message = when (result) {
        ExportResult.Added -> R.string.export_success
        ExportResult.AnkiNotInstalled -> R.string.anki_status_unavailable
        ExportResult.PermissionNeeded -> {
            permission.launch(AnkiRepository.PERMISSION)
            return
        }
        ExportResult.NotConfigured -> {
            startActivity(Intent(this, AnkiDroidConfigActivity::class.java))
            R.string.anki_configuration_not_set
        }
        is ExportResult.Failed -> {
            Toast.makeText(this, getString(R.string.export_error, result.message), Toast.LENGTH_LONG).show()
            return
        }
    }
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}

/** Reports text-to-speech problems; success needs no message. */
fun Activity.showSpeechResult(result: SpeechService.Result) {
    when (result) {
        is SpeechService.Result.Success -> Unit
        SpeechService.Result.MissingApiKey -> {
            Toast.makeText(this, R.string.audio_generation_missing_api_key, Toast.LENGTH_LONG).show()
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        is SpeechService.Result.Failure -> Toast.makeText(this, result.message, Toast.LENGTH_SHORT).show()
    }
}
