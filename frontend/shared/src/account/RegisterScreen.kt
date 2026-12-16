package com.avans.rentacar.account

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.avans.rentacar.api.Api
import com.avans.rentacar.api.ApiError
import com.avans.rentacar.components.AcidTextField
import com.avans.rentacar.components.PrimaryButton
import com.avans.rentacar.components.ErrorBanner
import kotlinx.coroutines.launch

/** What is wrong with each field of the register form; all null when it can be sent. */
data class RegisterErrors(val name: String? = null, val email: String? = null, val password: String? = null) {
    val none get() = name == null && email == null && password == null
}

/** The same checks as `POST /accounts`, so the person hears about them before sending. */
fun registerErrors(name: String, email: String, password: String) = RegisterErrors(
    name = if (name.isBlank()) "Enter your name." else null,
    email = emailError(email),
    password = when {
        password.length < 8 -> "Use at least 8 characters."
        password.length > 128 -> "Use at most 128 characters."
        else -> null
    },
)

/** Page 2, register: name, email and password, then logged in. [onDone] goes on to Car search. */
@Composable
fun RegisterScreen(api: Api, onDone: () -> Unit, onLogIn: () -> Unit, onBack: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    // Errors show after the first try and then follow the typing.
    var tried by remember { mutableStateOf(false) }
    var taken by remember { mutableStateOf<String?>(null) }
    var failure by remember { mutableStateOf<ApiError?>(null) }
    var busy by remember { mutableStateOf(false) }
    // When the account exists but logging in failed, a retry only logs in.
    var registered by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val errors = if (tried) registerErrors(name, email, password) else RegisterErrors()

    val submit: () -> Unit = submit@{
        tried = true
        if (!registerErrors(name, email, password).none || busy) return@submit
        busy = true
        failure = null
        scope.launch {
            try {
                if (!registered) api.register(name.trim(), email.trim(), password)
                registered = true
                api.logIn(email.trim(), password)
                onDone()
            } catch (e: ApiError) {
                if (e.status == 409) taken = email else failure = e
            }
            busy = false
        }
    }

    AccountPage("create account", onBack) {
        failure?.let { ErrorBanner(it, api, submit) }
        AcidTextField(name, { name = it }, "name", error = errors.name)
        EmailField(email, { email = it; registered = false }, errors.email ?: "There is already an account with this email.".takeIf { taken == email })
        PasswordField(password, { password = it }, errors.password, placeholder = "8 to 128 characters")
        PrimaryButton(if (busy) "creating account…" else "Create account", submit, Modifier.fillMaxWidth(), enabled = !busy)
        SwitchLink("Already have an account?", "Log in", onLogIn)
    }
}
