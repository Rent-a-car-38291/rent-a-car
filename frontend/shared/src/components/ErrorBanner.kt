package com.avans.rentacar.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.avans.rentacar.api.Api
import com.avans.rentacar.api.ApiError
import com.avans.rentacar.theme.AcidShapes
import com.avans.rentacar.theme.AcidTheme

/**
 * The server's message with "Try again". When the server didn't answer at all, also its address,
 * so a phone can point at the computer that runs the API.
 */
@Composable
fun ErrorBanner(error: ApiError, api: Api, onRetry: () -> Unit) {
    val c = AcidTheme.colors
    // shortcut: the address only lives until the app closes; keep it on the device if people need it more often
    var address by remember { mutableStateOf(api.baseUrl) }
    Column(
        Modifier.fillMaxWidth().border(2.dp, c.error, AcidShapes.card).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("! ${error.message}", style = AcidTheme.type.body, color = c.fg)
        if (error.unreachable) AcidTextField(address, { address = it }, "server address", placeholder = "http://192.168.1.20:8080")
        Spacer(Modifier.height(4.dp))
        PrimaryButton("Try again", {
            api.baseUrl = address.trim().trimEnd('/')
            onRetry()
        })
    }
}
