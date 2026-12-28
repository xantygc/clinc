package com.xantygc.gastos.ui.sharing

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.xantygc.gastos.R
import com.xantygc.gastos.domain.Invitation
import com.xantygc.gastos.domain.Member
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.ui.CurrentGroup
import com.xantygc.gastos.ui.common.ErrorText
import com.xantygc.gastos.ui.common.SectionTitle
import com.xantygc.gastos.ui.common.formatLong
import com.xantygc.gastos.ui.common.message
import java.time.ZoneId

/** Contenido de la pantalla de compartir, ya con la sesión iniciada. */
@Composable
fun ShareGroup(current: CurrentGroup, state: ShareUiState, onInvite: (MemberId) -> Unit, onLeave: () -> Unit) {
    val group = current.group
    Text(stringResource(R.string.share_help))
    if (group.sharing == null) {
        Text(
            stringResource(R.string.share_first_time, current.nameOf(current.me)),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    SectionTitle(group.name)
    group.activeMembers.forEach { member ->
        MemberRow(member, isMe = member.id == current.me, enabled = !state.busy) { onInvite(member.id) }
    }
    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    state.error?.let { ErrorText(stringResource(it.message)) }
    // Cuando la persona invitada entra, su código ya no sirve.
    val connected = group.members.filter { it.hasAccount }.map { it.id }
    state.invitation?.takeIf { it.memberId !in connected }?.let { InvitationCard(it) }
    if (group.sharing != null) LeaveGroup(current, enabled = !state.busy, onLeave)
}

@Composable
private fun MemberRow(member: Member, isMe: Boolean, enabled: Boolean, onInvite: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(if (isMe) stringResource(R.string.you, member.name) else member.name)
            if (!isMe) {
                Text(
                    stringResource(if (member.hasAccount) R.string.member_connected else R.string.member_not_connected),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (!isMe && !member.hasAccount) {
            val description = stringResource(R.string.invite_member, member.name)
            Button(onInvite, Modifier.semantics { contentDescription = description }, enabled = enabled) {
                Text(stringResource(R.string.invite))
            }
        }
    }
}

@Composable
private fun InvitationCard(invitation: Invitation) {
    val context = LocalContext.current
    val code = invitation.code.chunked(4).joinToString("-")
    val expires = invitation.expiresAt.atZone(ZoneId.systemDefault()).toLocalDate().formatLong()
    val message = stringResource(R.string.invitation_message, invitation.groupName, stringResource(R.string.app_name), code)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.invitation_for, invitation.memberName), style = MaterialTheme.typography.titleMedium)
            SelectionContainer {
                Text(code, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.headlineMedium)
            }
            Text(stringResource(R.string.invitation_expires, expires), style = MaterialTheme.typography.bodyMedium)
            Button({ context.shareText(message) }) { Text(stringResource(R.string.invitation_send)) }
        }
    }
}

@Composable
private fun LeaveGroup(current: CurrentGroup, enabled: Boolean, onLeave: () -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    val canLeave = current.ledger.canLeave(current.me)
    OutlinedButton(
        onClick = { asking = true },
        modifier = Modifier.padding(top = 24.dp),
        enabled = enabled && canLeave,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
    ) { Text(stringResource(R.string.leave_group)) }
    if (!canLeave) Text(stringResource(R.string.leave_group_locked), style = MaterialTheme.typography.bodySmall)

    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.leave_group_question)) },
            text = { Text(stringResource(R.string.leave_group_text)) },
            confirmButton = {
                TextButton({
                    asking = false
                    onLeave()
                }) { Text(stringResource(R.string.leave)) }
            },
            dismissButton = { TextButton({ asking = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun Context.shareText(text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    startActivity(Intent.createChooser(send, null))
}
