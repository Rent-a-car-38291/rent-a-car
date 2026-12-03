package com.avans.rentacar.files

import androidx.compose.runtime.Composable

@OptIn(ExperimentalWasmJsInterop::class)
private fun download(fileName: String, csv: String): Unit = js(
    """{
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
    const link = document.createElement('a');
    link.href = url;
    link.download = fileName;
    document.body.appendChild(link);
    link.click();
    link.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
}""",
)

private val BrowserCsvSaver = CsvSaver { fileName, csv -> download(fileName, csv) }

@Composable
actual fun rememberCsvSaver(): CsvSaver = BrowserCsvSaver
