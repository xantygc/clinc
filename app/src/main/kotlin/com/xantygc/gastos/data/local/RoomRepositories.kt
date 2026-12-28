package com.xantygc.gastos.data.local

import com.xantygc.gastos.domain.Expense
import com.xantygc.gastos.domain.ExpenseChange
import com.xantygc.gastos.domain.Group
import com.xantygc.gastos.domain.GroupRepository
import com.xantygc.gastos.domain.Ledger
import com.xantygc.gastos.domain.LedgerRepository
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.domain.RecurringExpense
import com.xantygc.gastos.domain.RecurringRepository
import com.xantygc.gastos.domain.Session
import com.xantygc.gastos.domain.SessionRepository
import com.xantygc.gastos.domain.Settlement
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class RoomGroupRepository(private val dao: GroupDao) : GroupRepository {
    override val groups: Flow<List<Group>> = dao.groups().map { rows -> rows.map { it.toDomain() } }

    override suspend fun save(group: Group, original: Group?) = dao.save(group.toEntity(), group.memberEntities())
}

class RoomLedgerRepository(private val groups: GroupRepository, private val dao: LedgerDao) : LedgerRepository {
    override fun ledger(groupId: String): Flow<Ledger> = combine(
        groups.groups,
        dao.expenses(groupId),
        dao.settlements(groupId),
        dao.unsent(groupId),
    ) { groups, expenses, settlements, unsent ->
        Ledger(
            members = groups.find { it.id == groupId }?.activeMembers.orEmpty().mapTo(mutableSetOf()) { it.id },
            expenses = expenses.map { it.toDomain() },
            settlements = settlements.map { it.toDomain() },
            unsent = unsent.toSet(),
        )
    }

    override fun history(groupId: String): Flow<List<ExpenseChange>> =
        dao.changes(groupId).map { changes -> changes.map { it.toDomain() } }

    override suspend fun save(groupId: String, expense: Expense, change: ExpenseChange?) =
        dao.saveAndEnqueue(expense.toEntity(groupId), expense.partEntities(), change?.toEntity(groupId))

    override suspend fun save(groupId: String, settlement: Settlement) = 
        dao.saveAndEnqueue(settlement.toEntity(groupId))
}

class RoomSessionRepository(private val dao: SessionDao) : SessionRepository {
    override val session: Flow<Session> = combine(dao.selection(), dao.identities()) { selection, identities ->
        Session(selection?.groupId, identities.associate { it.groupId to MemberId(it.memberId) })
    }

    override suspend fun selectGroup(groupId: String) = dao.upsert(SelectionEntity(groupId = groupId))

    override suspend fun actAs(groupId: String, member: MemberId) = dao.upsert(IdentityEntity(groupId, member.value))
}

class RoomRecurringRepository(private val dao: RecurringDao) : RecurringRepository {
    override fun recurring(groupId: String): Flow<List<RecurringExpense>> =
        dao.recurring(groupId).map { rows -> rows.map { it.toDomain() } }

    override suspend fun save(groupId: String, recurring: RecurringExpense) =
        dao.save(recurring.toEntity(groupId), recurring.partEntities())

    override suspend fun stop(recurringId: String) = dao.delete(recurringId)
}
