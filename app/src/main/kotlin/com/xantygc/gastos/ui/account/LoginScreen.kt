package com.xantygc.gastos.ui.account

import android.content.SharedPreferences
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xantygc.gastos.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Si la persona eligió seguir sin cuenta. Se guarda en el móvil y se olvida al entrar con una cuenta
 * verificada, para que tras cerrar sesión vuelva a salir la pantalla de entrada.
 */
class LoginChoice(private val preferences: SharedPreferences) {
    private val mutableSkipped = MutableStateFlow(preferences.getBoolean(KEY, false))
    val skipped: StateFlow<Boolean> = mutableSkipped.asStateFlow()

    fun setSkipped(skipped: Boolean) {
        preferences.edit().putBoolean(KEY, skipped).apply()
        mutableSkipped.value = skipped
    }

    private companion object {
        const val KEY = "login_skipped"
    }
}

/** Pantalla de entrada: logotipo, bienvenida, Google o correo y contraseña, o seguir sin cuenta. */
@Composable
fun LoginScreen(viewModel: AccountViewModel, googleClientId: String?, appName: String, onSkip: () -> Unit) {
    val account by viewModel.account.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Image(painterResource(R.drawable.ic_logo), stringResource(R.string.login_logo), Modifier.size(96.dp))
                Text(
                    stringResource(R.string.login_title, appName),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.headlineMedium,
                    textAlign = TextAlign.Center,
                )
                Text(stringResource(R.string.login_text), textAlign = TextAlign.Center)
                val current = account
                if (current == null) {
                    SignInForm(state, viewModel, googleClientId, showReason = false)
                } else {
                    VerifyEmail(current, state, viewModel)
                }
                TextButton(onSkip) { Text(stringResource(R.string.login_skip)) }
                Text(
                    stringResource(R.string.login_skip_help),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
