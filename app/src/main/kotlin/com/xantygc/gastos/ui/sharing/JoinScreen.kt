package com.xantygc.gastos.ui.sharing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.xantygc.gastos.R
import com.xantygc.gastos.ui.common.ErrorText
import com.xantygc.gastos.ui.common.message

/** Contenido de la pantalla de unirse, ya con la sesión iniciada. */
@Composable
fun JoinGroup(state: JoinUiState, onEditCode: (String) -> Unit, onSearch: () -> Unit, onJoin: () -> Unit) {
    OutlinedTextField(
        value = state.code,
        onValueChange = onEditCode,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.join_code)) },
        textStyle = MaterialTheme.typography.headlineSmall,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Search,
        ),
        keyboardActions = KeyboardActions(onSearch = { if (state.canSearch) onSearch() }),
        singleLine = true,
    )
    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    state.error?.let { ErrorText(stringResource(it.message)) }

    val invitation = state.invitation
    if (invitation == null) {
        Button(onSearch, Modifier.fillMaxWidth(), enabled = state.canSearch) {
            Text(stringResource(R.string.join_search))
        }
        return
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.join_invitation, invitation.inviterName, invitation.groupName),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(stringResource(R.string.join_as, invitation.memberName))
            Button(onJoin, enabled = !state.busy) { Text(stringResource(R.string.join)) }
        }
    }
}
