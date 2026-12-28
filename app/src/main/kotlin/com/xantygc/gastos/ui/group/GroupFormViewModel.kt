package com.xantygc.gastos.ui.group

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xantygc.gastos.domain.CloudError
import com.xantygc.gastos.domain.CloudException
import com.xantygc.gastos.domain.Group
import com.xantygc.gastos.domain.GroupRepository
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.domain.SessionRepository
import com.xantygc.gastos.ui.CurrentGroup
import com.xantygc.gastos.ui.CurrentGroupSource
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * [form] es `null` mientras se carga. [locked] son los miembros que no se pueden quitar: quien usa
 * la app, quien tiene saldo o pagos pendientes y, salvo para quien creó el grupo, quien ya entra con su cuenta.
 */
data class GroupFormUiState(
    val form: GroupForm? = null,
    val locked: Set<MemberId> = emptySet(),
    val saving: Boolean = false,
    val error: CloudError? = null,
    val done: Boolean = false,
)

/** Alta de un grupo, o edición del grupo abierto si [editCurrent]. */
class GroupFormViewModel(
    editCurrent: Boolean,
    source: CurrentGroupSource,
    private val groups: GroupRepository,
    private val sessions: SessionRepository,
) : ViewModel() {
    private val mutableState = MutableStateFlow(GroupFormUiState())
    val state: StateFlow<GroupFormUiState> = mutableState.asStateFlow()

    private var original: Group? = null
    private val newId = UUID.randomUUID().toString()

    init {
        if (editCurrent) {
            viewModelScope.launch {
                val current = source.current.filterNotNull().first()
                original = current.group
                mutableState.update { it.copy(form = GroupForm.edit(current.group), locked = current.lockedMembers()) }
            }
        } else {
            mutableState.update { it.copy(form = GroupForm()) }
        }
    }

    fun edit(change: GroupForm.() -> GroupForm) = mutableState.update { it.copy(form = it.form?.change()) }

    fun save() {
        val current = state.value
        val form = current.form?.takeIf { it.error == null } ?: return
        if (current.saving) return
        mutableState.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            val group = form.toGroup(id = original?.id ?: newId, previous = original)
            try {
                groups.save(group, original)
            } catch (e: CloudException) {
                mutableState.update { it.copy(saving = false, error = e.error) }
                return@launch
            }
            if (original == null) {
                // En un grupo nuevo, la primera persona es quien lo crea.
                sessions.actAs(group.id, group.members.first().id)
                sessions.selectGroup(group.id)
            }
            mutableState.update { it.copy(done = true) }
        }
    }

    private fun CurrentGroup.lockedMembers(): Set<MemberId> =
        group.activeMembers.filter { member ->
            val isTheirAccount = member.hasAccount && group.sharing?.canRemoveAccounts == false
            member.id == me || isTheirAccount || !ledger.canLeave(member.id)
        }.mapTo(mutableSetOf()) { it.id }
}
