package com.avans.rentacar.files

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun rememberCsvSaver(): CsvSaver {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val csv = pending
        pending = null
        if (uri != null && csv != null) context.contentResolver.openOutputStream(uri)?.use { it.write(csv.encodeToByteArray()) }
    }
    return remember(launcher) {
        CsvSaver { fileName, csv ->
            pending = csv
            launcher.launch(fileName)
        }
    }
}
