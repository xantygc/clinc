package com.xantygc.gastos.ui.sharing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xantygc.gastos.domain.CloudError
import com.xantygc.gastos.domain.CloudException
import com.xantygc.gastos.domain.Invitation
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.domain.SessionRepository
import com.xantygc.gastos.domain.SharingRepository
import com.xantygc.gastos.ui.CurrentGroup
import com.xantygc.gastos.ui.CurrentGroupSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ShareUiState(
    val invitation: Invitation? = null,
    val busy: Boolean = false,
    val error: CloudError? = null,
    val done: Boolean = false,
)

/** Invitar a los miembros del grupo abierto, o salir de él. */
class ShareViewModel(source: CurrentGroupSource, private val sharing: SharingRepository) : ViewModel() {
    val current: StateFlow<CurrentGroup?> =
        source.current.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val mutableState = MutableStateFlow(ShareUiState())
    val state: StateFlow<ShareUiState> = mutableState.asStateFlow()

    fun invite(member: MemberId) = run { current ->
        val invitation = sharing.invite(current.group, current.me, member)
        mutableState.update { it.copy(invitation = invitation) }
    }

    fun leave() = run { current ->
        sharing.leave(current.group.id)
        mutableState.update { it.copy(done = true) }
    }

    private fun run(action: suspend (CurrentGroup) -> Unit) {
        val current = current.value ?: return
        if (state.value.busy) return
        mutableState.value = ShareUiState(busy = true)
        viewModelScope.launch {
            val error = errorOf { action(current) }
            mutableState.update { it.copy(busy = false, error = error) }
        }
    }
}

data class JoinUiState(
    val code: String = "",
    val invitation: Invitation? = null,
    val busy: Boolean = false,
    val error: CloudError? = null,
    val done: Boolean = false,
) {
    val canSearch: Boolean get() = !busy && code.isNotBlank()
}

/** Entrar en un grupo con un código. Antes de aceptar se ve de qué grupo es y quién invita. */
class JoinViewModel(private val sharing: SharingRepository, private val sessions: SessionRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(JoinUiState())
    val state: StateFlow<JoinUiState> = mutableState.asStateFlow()

    fun editCode(code: String) = mutableState.update { it.copy(code = code, invitation = null, error = null) }

    fun search() = run {
        // Se admite en minúsculas y con espacios o guiones, tal como se muestra al invitar.
        val invitation = sharing.findInvitation(it.code.uppercase().filter(Char::isLetterOrDigit))
        mutableState.update { state -> state.copy(invitation = invitation) }
    }

    fun join() = run {
        val invitation = it.invitation ?: return@run
        sharing.join(invitation)
        sessions.selectGroup(invitation.groupId)
        mutableState.update { state -> state.copy(done = true) }
    }

    private fun run(action: suspend (JoinUiState) -> Unit) {
        val before = state.value
        if (before.busy) return
        mutableState.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val error = errorOf { action(before) }
            mutableState.update { it.copy(busy = false, error = error) }
        }
    }
}

private suspend fun errorOf(action: suspend () -> Unit): CloudError? = try {
    action()
    null
} catch (e: CloudException) {
    e.error
}
