package com.xantygc.gastos.ui.account

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.xantygc.gastos.R
import com.xantygc.gastos.domain.Account
import com.xantygc.gastos.domain.AccountRepository
import com.xantygc.gastos.domain.CloudError
import com.xantygc.gastos.domain.CloudException
import com.xantygc.gastos.domain.Reauthentication
import com.xantygc.gastos.ui.common.ErrorText
import com.xantygc.gastos.ui.common.ScreenScaffold
import com.xantygc.gastos.ui.common.SectionTitle
import com.xantygc.gastos.ui.common.message
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DeleteAccountUiState(
    val password: String = "",
    val busy: Boolean = false,
    val error: CloudError? = null,
    val done: Boolean = false,
)

class DeleteAccountViewModel(private val accounts: AccountRepository, private val formerMemberName: String) : ViewModel() {
    val account: StateFlow<Account?> = accounts.account

    private val mutableState = MutableStateFlow(DeleteAccountUiState())
    val state: StateFlow<DeleteAccountUiState> = mutableState.asStateFlow()

    fun editPassword(password: String) = mutableState.update { it.copy(password = password, error = null) }

    fun delete(proof: Reauthentication) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                accounts.delete(proof, formerMemberName)
                mutableState.update { it.copy(busy = false, done = true) }
            } catch (e: CloudException) {
                mutableState.update { it.copy(busy = false, error = e.error) }
            }
        }
    }

    /** [requestToken] devuelve `null` si se cancela el selector de cuentas de Google. */
    fun deleteWithGoogle(requestToken: suspend () -> String?) {
        if (state.value.busy) return
        viewModelScope.launch {
            val token = try {
                requestToken()
            } catch (e: CloudException) {
                mutableState.update { it.copy(error = e.error) }
                null
            }
            token?.let { delete(Reauthentication.Google(it)) }
        }
    }
}

/** Explica qué se borra y qué no, y pide volver a identificarse antes de hacerlo. */
@Composable
fun DeleteAccountScreen(viewModel: DeleteAccountViewModel, googleClientId: String?, onBack: () -> Unit) {
    val account by viewModel.account.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    ScreenScaffold(stringResource(R.string.delete_account), onBack) {
        val current = account ?: return@ScreenScaffold
        SectionTitle(stringResource(R.string.delete_account_what))
        Text(stringResource(R.string.delete_account_removed))
        Text(stringResource(R.string.delete_account_stays))
        Text(stringResource(R.string.delete_account_debts), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.delete_account_export_first), style = MaterialTheme.typography.bodyMedium)

        SectionTitle(stringResource(R.string.delete_account_confirm_title))
        if (current.usesGoogle) {
            Text(stringResource(R.string.delete_account_google, current.email))
        } else {
            OutlinedTextField(
                value = state.password,
                onValueChange = viewModel::editPassword,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.password)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { viewModel.delete(Reauthentication.Password(state.password)) }),
                singleLine = true,
            )
        }
        if (state.busy) {
            Text(stringResource(R.string.deleting_account))
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        state.error?.let { ErrorText(stringResource(it.message)) }
        Button(
            onClick = {
                if (current.usesGoogle && googleClientId != null && activity != null) {
                    viewModel.deleteWithGoogle { requestGoogleIdToken(activity, googleClientId) }
                } else {
                    viewModel.delete(Reauthentication.Password(state.password))
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.busy && (current.usesGoogle || state.password.isNotEmpty()),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        ) { Text(stringResource(R.string.delete_account_action)) }
    }
}
