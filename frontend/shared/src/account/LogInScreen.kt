package com.avans.rentacar.account

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.avans.rentacar.api.Api
import com.avans.rentacar.api.ApiError
import com.avans.rentacar.components.PrimaryButton
import com.avans.rentacar.components.ErrorBanner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Page 3, log in. [notice] says why the person is here, like "Your session expired. Log in again.".
 * [onDone] goes on to Car search.
 */
@Composable
fun LogInScreen(api: Api, notice: String?, onDone: () -> Unit, onCreateAccount: () -> Unit, onBack: () -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<ApiError?>(null) }
    var busy by remember { mutableStateOf(false) }
    // Seconds left of a 429; the button stays off until it reaches 0.
    var wait by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(wait > 0) {
        while (wait > 0) {
            delay(1000)
            wait--
        }
    }

    val submit: () -> Unit = submit@{
        if (busy || wait > 0) return@submit
        busy = true
        wrong = false
        failure = null
        scope.launch {
            try {
                api.logIn(email.trim(), password)
                onDone()
            } catch (e: ApiError) {
                when (e.status) {
                    401 -> wrong = true
                    429 -> wait = e.retryAfter ?: 60
                    else -> failure = e
                }
            }
            busy = false
        }
    }

    AccountPage("log in", onBack) {
        failure?.let { ErrorBanner(it, api, submit) }
        if (notice != null && !wrong && wait == 0) FormMessage(notice)
        if (wrong) FormMessage("Wrong email or password.")
        if (wait > 0) FormMessage(waitText(wait))
        EmailField(email, { email = it })
        PasswordField(password, { password = it })
        PrimaryButton(if (busy) "logging in…" else "Log in", submit, Modifier.fillMaxWidth(), enabled = !busy && wait == 0)
        SwitchLink("No account yet?", "Create one", onCreateAccount)
    }
}
