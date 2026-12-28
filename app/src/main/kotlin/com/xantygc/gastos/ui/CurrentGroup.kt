package com.xantygc.gastos.ui

import com.xantygc.gastos.domain.Group
import com.xantygc.gastos.domain.GroupRepository
import com.xantygc.gastos.domain.Ledger
import com.xantygc.gastos.domain.LedgerRepository
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.domain.Session
import com.xantygc.gastos.domain.SessionRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** Grupo que se está viendo, con sus movimientos y quién usa la app en él. */
data class CurrentGroup(val group: Group, val me: MemberId, val ledger: Ledger) {
    fun nameOf(id: MemberId): String = group.members.find { it.id == id }?.name ?: id.value
}

class CurrentGroupSource(
    private val groups: GroupRepository,
    private val ledgers: LedgerRepository,
    private val sessions: SessionRepository,
) {
    /** `null` si todavía no hay ningún grupo. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val current: Flow<CurrentGroup?> = combine(groups.groups, sessions.session) { groups, session ->
        (groups.find { it.id == session.selectedGroupId } ?: groups.firstOrNull())
            ?.let { it to it.memberUsingApp(session) }
    }.distinctUntilChanged().flatMapLatest { selection ->
        if (selection == null) return@flatMapLatest flowOf(null)
        val (group, me) = selection
        ledgers.ledger(group.id).map { CurrentGroup(group, me, it) }
    }

    /** En un grupo compartido lo decide la cuenta; si no, se elige a mano. */
    private fun Group.memberUsingApp(session: Session): MemberId =
        sharing?.me ?: (activeMembers.find { it.id == session.identities[id] } ?: activeMembers.first()).id
}
