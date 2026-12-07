package com.avans.rentacar.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.avans.rentacar.components.AcidTextField
import com.avans.rentacar.components.SecondaryButton
import com.avans.rentacar.components.WaveLine
import com.avans.rentacar.theme.AcidShapes
import com.avans.rentacar.theme.AcidTheme
import io.github.lyxnx.compose.ui.tablericons.TablerIcons
import io.github.lyxnx.compose.ui.tablericons.outline.Eye
import io.github.lyxnx.compose.ui.tablericons.outline.EyeOff

// The API's own rule: something@domain.tld, nothing stricter.
private val EmailPattern = Regex("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")

/** The message for an email field, or null when it looks like an address. */
fun emailError(email: String): String? = if (EmailPattern.matches(email.trim())) null else "Enter a valid email address."

/** The 429 text: the server's wait in seconds, rounded up to whole minutes. */
fun waitText(seconds: Int): String {
    val minutes = maxOf(1, (seconds + 59) / 60)
    return "Too many attempts. Try again in $minutes ${if (minutes == 1) "minute" else "minutes"}."
}

/**
 * Register and Log in share this: a back button, a lowercase headline with the one wave, then the form,
 * in a column no wider than a phone so text lines stay short on desktop.
 */
@Composable
internal fun AccountPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(AcidTheme.colors.bg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SecondaryButton("Back", onBack)
            Text(title, style = AcidTheme.type.headline)
            WaveLine(Modifier.clipToBounds())
            content()
        }
    }
}

/** A password field with a show/hide toggle at its end. */
@Composable
internal fun PasswordField(value: String, onValueChange: (String) -> Unit, error: String? = null, placeholder: String = "") {
    var shown by remember { mutableStateOf(false) }
    AcidTextField(
        value, onValueChange, "password",
        placeholder = placeholder,
        error = error,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        trailing = {
            Icon(
                if (shown) TablerIcons.Outline.EyeOff else TablerIcons.Outline.Eye,
                contentDescription = if (shown) "Hide password" else "Show password",
                tint = AcidTheme.colors.fg,
                modifier = Modifier
                    .clickable(role = Role.Button) { shown = !shown }
                    .padding(start = 8.dp)
                    .size(22.dp),
            )
        },
    )
}

@Composable
internal fun EmailField(value: String, onValueChange: (String) -> Unit, error: String? = null) =
    AcidTextField(value, onValueChange, "email", placeholder = "you@example.com", error = error, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))

/** A message about the whole form ("Wrong email or password."), with the "!" every warning has. */
@Composable
internal fun FormMessage(text: String, modifier: Modifier = Modifier) {
    val c = AcidTheme.colors
    val message = buildAnnotatedString {
        // Space Grotesk's "!" reads as a capital I, so the mark is drawn in Unbounded, like the field errors.
        withStyle(SpanStyle(fontFamily = AcidTheme.type.number.fontFamily, fontWeight = FontWeight.Bold)) { append("!") }
        append(" $text")
    }
    Text(message, style = AcidTheme.type.body, color = c.fg, modifier = modifier.fillMaxWidth().border(2.dp, c.error, AcidShapes.card).padding(16.dp))
}

/** "Already have an account? Log in": the question, then the action as an underlined link. */
@Composable
internal fun SwitchLink(question: String, action: String, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$question ", color = AcidTheme.colors.muted)
        Text(
            action,
            color = AcidTheme.colors.fg,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier.heightIn(min = AcidShapes.minTouch).clickable(role = Role.Button, onClick = onClick).padding(vertical = 12.dp),
        )
    }
}
