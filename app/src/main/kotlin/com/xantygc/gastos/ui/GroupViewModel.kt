package com.xantygc.gastos.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xantygc.gastos.domain.Group
import com.xantygc.gastos.domain.GroupRepository
import com.xantygc.gastos.domain.LedgerRepository
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.domain.RecurringGenerator
import com.xantygc.gastos.domain.SessionRepository
import com.xantygc.gastos.domain.Settlement
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface GroupUiState {
    data object Loading : GroupUiState
    data object NoGroups : GroupUiState
    data class Ready(val groups: List<Group>, val current: CurrentGroup) : GroupUiState
}

/** Estado del grupo abierto, compartido por el inicio y la pantalla de saldos. */
class GroupViewModel(
    groups: GroupRepository,
    private val ledgers: LedgerRepository,
    private val sessions: SessionRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
    generator: RecurringGenerator? = null,
) : ViewModel() {
    init {
        // Apunta los gastos recurrentes que ya han vencido, al abrir la app y cuando cambian los grupos.
        if (generator != null) {
            viewModelScope.launch {
                groups.groups.map { all -> all.map { it.id } }.distinctUntilChanged().collect { ids ->
                    ids.forEach { generator.run(it, LocalDate.now(clock)) }
                }
            }
        }
    }


    val state: StateFlow<GroupUiState> = combine(
        groups.groups,
        CurrentGroupSource(groups, ledgers, sessions).current,
    ) { all, current ->
        if (current == null) GroupUiState.NoGroups else GroupUiState.Ready(all, current)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GroupUiState.Loading)

    fun selectGroup(id: String) {
        viewModelScope.launch { sessions.selectGroup(id) }
    }

    fun actAs(member: MemberId) = withCurrent { sessions.actAs(it.group.id, member) }

    fun confirm(settlement: Settlement) = withCurrent { current ->
        if (settlement.canBeResolvedBy(current.me)) {
            ledgers.save(current.group.id, settlement.confirm(current.me, clock.instant()))
        }
    }

    fun reject(settlement: Settlement, reason: String) = withCurrent { current ->
        if (settlement.canBeResolvedBy(current.me)) {
            val cleanReason = reason.trim().ifEmpty { null }
            ledgers.save(current.group.id, settlement.reject(current.me, clock.instant(), cleanReason))
        }
    }

    private fun withCurrent(action: suspend (CurrentGroup) -> Unit) {
        val ready = state.value as? GroupUiState.Ready ?: return
        viewModelScope.launch { action(ready.current) }
    }
}
