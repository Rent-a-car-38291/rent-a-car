package com.avans.rentacar.organizations

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.avans.rentacar.api.Api
import com.avans.rentacar.components.AcidTextField
import com.avans.rentacar.components.PrimaryButton
import com.avans.rentacar.theme.AcidTheme

// shortcut: the way into the fleet report until pages 22 and 23 exist (they need #154)
@Composable
fun OrganizationsStub(api: Api, onLogIn: () -> Unit) {
    var reportOf by rememberSaveable { mutableStateOf<Int?>(null) }
    reportOf?.let { id ->
        FleetReportScreen(api, id, onBack = { reportOf = null })
        return
    }
    var idText by rememberSaveable { mutableStateOf("") }
    val id = idText.trim().toIntOrNull()?.takeIf { it > 0 }
    Column(
        Modifier.fillMaxSize().background(AcidTheme.colors.bg).padding(20.dp).wrapContentWidth(Alignment.Start).widthIn(max = 480.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("organizations", style = AcidTheme.type.headline)
        if (api.token == null) {
            Text("Log in to see the fleet report of your organization.", style = AcidTheme.type.body)
            PrimaryButton("Log in", onLogIn)
            return@Column
        }
        Text(
            "The organization pages come later. Until then, open the fleet report of an organization you are a member of by its id.",
            style = AcidTheme.type.body,
        )
        AcidTextField(
            idText, { idText = it }, "organization id",
            placeholder = "1",
            error = if (idText.isNotBlank() && id == null) "Enter a number." else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        PrimaryButton("Fleet report", { reportOf = id }, enabled = id != null)
    }
}
