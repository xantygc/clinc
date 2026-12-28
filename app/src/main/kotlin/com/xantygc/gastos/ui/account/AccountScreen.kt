package com.xantygc.gastos.ui.account

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xantygc.gastos.R
import com.xantygc.gastos.domain.Account
import com.xantygc.gastos.ui.common.ErrorText
import com.xantygc.gastos.ui.common.ScreenScaffold
import com.xantygc.gastos.ui.common.SectionTitle
import com.xantygc.gastos.ui.common.message

@Composable
fun AccountScreen(
    viewModel: AccountViewModel,
    googleClientId: String?,
    unsentCount: Int,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    ScreenScaffold(stringResource(R.string.account), onBack) {
        RequireAccount(viewModel, googleClientId) { account ->
            Text(stringResource(R.string.signed_in_as, account.email), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.sign_out_help))
            if (unsentCount > 0) ErrorText(pluralStringResource(R.plurals.sign_out_unsent, unsentCount, unsentCount))
            OutlinedButton(viewModel::signOut) { Text(stringResource(R.string.sign_out)) }

            SectionTitle(stringResource(R.string.your_data))
            Text(stringResource(R.string.your_data_help))
            OutlinedButton(onExport) { Text(stringResource(R.string.export_data)) }
            OutlinedButton(
                onClick = onDelete,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(stringResource(R.string.delete_account)) }
        }
    }
}

/** Muestra [content] solo con una cuenta verificada; si no, los pasos que faltan para tenerla. */
@Composable
fun RequireAccount(
    viewModel: AccountViewModel,
    googleClientId: String?,
    content: @Composable (Account) -> Unit,
) {
    val account by viewModel.account.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val current = account
    when {
        current == null -> SignInForm(state, viewModel, googleClientId)
        !current.verified -> VerifyEmail(current, state, viewModel)
        else -> content(current)
    }
}

@Composable
internal fun SignInForm(
    state: AccountUiState,
    viewModel: AccountViewModel,
    googleClientId: String?,
    showReason: Boolean = true,
) {
    val activity = LocalActivity.current
    if (showReason) Text(stringResource(R.string.sign_in_reason))
    if (googleClientId != null && activity != null) {
        Button(
            onClick = { viewModel.signInWithGoogle { requestGoogleIdToken(activity, googleClientId) } },
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.busy,
        ) { Text(stringResource(R.string.sign_in_google)) }
    }

    val action = if (state.creating) R.string.sign_up else R.string.sign_in
    SectionTitle(stringResource(action))
    OutlinedTextField(
        value = state.email,
        onValueChange = { viewModel.edit { copy(email = it) } },
        modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.EmailAddress },
        label = { Text(stringResource(R.string.email)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        singleLine = true,
    )
    OutlinedTextField(
        value = state.password,
        onValueChange = { viewModel.edit { copy(password = it) } },
        modifier = Modifier.fillMaxWidth().semantics {
            contentType = if (state.creating) ContentType.NewPassword else ContentType.Password
        },
        label = { Text(stringResource(if (state.creating) R.string.new_password else R.string.password)) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { viewModel.submit() }),
        singleLine = true,
    )
    Feedback(state)
    OutlinedButton(viewModel::submit, Modifier.fillMaxWidth(), enabled = state.canSubmit) {
        Text(stringResource(if (state.creating) R.string.sign_up_action else R.string.sign_in_action))
    }
    TextButton({ viewModel.edit { copy(creating = !creating) } }) {
        Text(stringResource(if (state.creating) R.string.switch_to_sign_in else R.string.switch_to_sign_up))
    }
    if (!state.creating) {
        TextButton(viewModel::resetPassword, enabled = state.canReset) { Text(stringResource(R.string.forgot_password)) }
    }
}

@Composable
internal fun VerifyEmail(account: Account, state: AccountUiState, viewModel: AccountViewModel) {
    SectionTitle(stringResource(R.string.verify_title))
    Text(stringResource(R.string.verify_text, account.email))
    Feedback(state)
    Button(viewModel::checkVerification, Modifier.fillMaxWidth(), enabled = !state.busy) {
        Text(stringResource(R.string.verify_done))
    }
    TextButton(viewModel::resendVerification, enabled = !state.busy) { Text(stringResource(R.string.verify_resend)) }
    TextButton(viewModel::signOut, enabled = !state.busy) { Text(stringResource(R.string.sign_out)) }
}

@Composable
private fun Feedback(state: AccountUiState) {
    state.error?.let { ErrorText(stringResource(it.message)) }
    when (state.notice) {
        AccountNotice.RESET_SENT -> Text(stringResource(R.string.reset_sent))
        AccountNotice.VERIFICATION_SENT -> Text(stringResource(R.string.verify_resent))
        AccountNotice.NOT_VERIFIED_YET -> ErrorText(stringResource(R.string.verify_pending))
        null -> Unit
    }
}
