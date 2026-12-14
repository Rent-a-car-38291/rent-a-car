package com.avans.rentacar.files

import androidx.compose.runtime.Composable

fun interface CsvSaver {
    fun save(fileName: String, csv: String)
}

@Composable
expect fun rememberCsvSaver(): CsvSaver
