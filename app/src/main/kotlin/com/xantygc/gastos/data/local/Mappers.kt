package com.xantygc.gastos.data.local

import com.xantygc.gastos.domain.Category
import com.xantygc.gastos.domain.Cents
import com.xantygc.gastos.domain.Expense
import com.xantygc.gastos.domain.ExpenseChange
import com.xantygc.gastos.domain.ExpenseField
import com.xantygc.gastos.domain.ExpenseMoney
import com.xantygc.gastos.domain.FieldChange
import com.xantygc.gastos.domain.Group
import com.xantygc.gastos.domain.Member
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.domain.RecurringExpense
import com.xantygc.gastos.domain.Repeat
import com.xantygc.gastos.domain.Settlement
import com.xantygc.gastos.domain.Sharing
import com.xantygc.gastos.domain.SplitRule
import java.time.Instant
import java.time.LocalDate
import org.json.JSONArray

fun Group.toEntity() = GroupEntity(id, name, maxMembers)

fun Group.memberEntities() = members.mapIndexed { index, member ->
    MemberEntity(id, member.id.value, index, member.name, member.active, member.hasAccount, defaultPercent?.basisPoints?.get(member.id))
}

fun GroupWithMembers.toDomain(): Group {
    val percents = members.mapNotNull { m -> m.defaultBasisPoints?.let { MemberId(m.id) to it } }.toMap()
    return Group(
        id = group.id,
        name = group.name,
        maxMembers = group.maxMembers,
        members = members.sortedBy { it.position }.map { Member(MemberId(it.id), it.name, it.active, it.hasAccount) },
        defaultPercent = percents.takeIf { it.isNotEmpty() }?.let(SplitRule::Percent),
        sharing = shared?.let { Sharing(MemberId(it.memberId), it.canRemoveAccounts) },
    )
}

fun Expense.toEntity(groupId: String) = ExpenseEntity(
    id = id,
    groupId = groupId,
    description = description,
    note = note,
    category = category.name,
    date = date.toString(),
    totalCents = money.total.value,
    splitType = when (money.rule) {
        is SplitRule.Equal -> SplitType.EQUAL
        is SplitRule.Percent -> SplitType.PERCENT
        is SplitRule.Exact -> SplitType.EXACT
    },
    createdBy = createdBy.value,
    createdAt = createdAt.toEpochMilli(),
    deletedAt = deletedAt?.toEpochMilli(),
)

fun Expense.partEntities(): List<ExpensePartEntity> {
    val ruleValues: Map<MemberId, Long> = when (val rule = money.rule) {
        is SplitRule.Equal -> rule.participants.associateWith { 1L }
        is SplitRule.Percent -> rule.basisPoints.mapValues { it.value.toLong() }
        is SplitRule.Exact -> rule.amounts.mapValues { it.value.value }
    }
    return (money.paidBy.keys + money.shares.keys + ruleValues.keys).map { member ->
        ExpensePartEntity(id, member.value, money.paidBy[member]?.value, money.shares[member]?.value, ruleValues[member])
    }
}

fun ExpenseWithParts.toDomain(): Expense {
    fun values(select: (ExpensePartEntity) -> Long?) =
        parts.mapNotNull { part -> select(part)?.let { MemberId(part.memberId) to it } }.toMap()

    val ruleValues = values { it.ruleValue }
    return Expense(
        id = expense.id,
        description = expense.description,
        note = expense.note,
        category = Category.entries.find { it.name == expense.category } ?: Category.OTHER,
        date = LocalDate.parse(expense.date),
        money = ExpenseMoney(
            total = Cents(expense.totalCents),
            paidBy = values { it.paidCents }.mapValues { Cents(it.value) },
            rule = when (expense.splitType) {
                SplitType.EQUAL -> SplitRule.Equal(ruleValues.keys)
                SplitType.PERCENT -> SplitRule.Percent(ruleValues.mapValues { it.value.toInt() })
                SplitType.EXACT -> SplitRule.Exact(ruleValues.mapValues { Cents(it.value) })
            },
            shares = values { it.shareCents }.mapValues { Cents(it.value) },
        ),
        createdBy = MemberId(expense.createdBy),
        createdAt = Instant.ofEpochMilli(expense.createdAt),
        deletedAt = expense.deletedAt?.let(Instant::ofEpochMilli),
    )
}

fun Settlement.toEntity(groupId: String): SettlementEntity {
    val pending = SettlementEntity(
        id = id,
        groupId = groupId,
        from = from.value,
        to = to.value,
        amountCents = amount.value,
        date = date.toString(),
        registeredBy = registeredBy.value,
        status = SettlementStatus.PENDING,
        resolvedBy = null,
        resolvedAt = null,
        rejectionReason = null,
    )
    return when (val status = status) {
        Settlement.Status.Pending -> pending
        is Settlement.Status.Confirmed -> pending.copy(
            status = SettlementStatus.CONFIRMED,
            resolvedBy = status.by.value,
            resolvedAt = status.at.toEpochMilli(),
        )
        is Settlement.Status.Rejected -> pending.copy(
            status = SettlementStatus.REJECTED,
            resolvedBy = status.by.value,
            resolvedAt = status.at.toEpochMilli(),
            rejectionReason = status.reason,
        )
    }
}

fun SettlementEntity.toDomain(): Settlement {
    fun by() = MemberId(checkNotNull(resolvedBy))
    fun at() = Instant.ofEpochMilli(checkNotNull(resolvedAt))
    return Settlement(
        id = id,
        from = MemberId(from),
        to = MemberId(to),
        amount = Cents(amountCents),
        date = LocalDate.parse(date),
        registeredBy = MemberId(registeredBy),
        status = when (status) {
            SettlementStatus.PENDING -> Settlement.Status.Pending
            SettlementStatus.CONFIRMED -> Settlement.Status.Confirmed(by(), at())
            SettlementStatus.REJECTED -> Settlement.Status.Rejected(by(), at(), rejectionReason)
        },
    )
}

fun ExpenseChange.toEntity(groupId: String) = ExpenseChangeEntity(
    id = id,
    groupId = groupId,
    expenseId = expenseId,
    memberId = by.value,
    at = at.toEpochMilli(),
    action = action.name,
    fields = JSONArray(fields.map { JSONArray(listOf(it.field.name, it.before, it.after)) }).toString(),
)

fun ExpenseChangeEntity.toDomain() = ExpenseChange(
    id = id,
    expenseId = expenseId,
    by = MemberId(memberId),
    at = Instant.ofEpochMilli(at),
    action = ExpenseChange.Action.valueOf(action),
    fields = JSONArray(fields).let { list ->
        (0 until list.length()).map(list::getJSONArray).map {
            FieldChange(ExpenseField.valueOf(it.getString(0)), it.getString(1), it.getString(2))
        }
    },
)

// La plantilla guarda el importe y el reparto igual que un gasto, y se reutiliza ese código.
private fun RecurringExpense.asExpense() = occurrence(firstDate)

fun RecurringExpense.toEntity(groupId: String): RecurringEntity {
    val expense = asExpense().toEntity(groupId)
    return RecurringEntity(
        id, groupId, description, note, category.name, repeat.name, firstDate.toString(),
        expense.totalCents, expense.splitType, createdBy.value,
    )
}

fun RecurringExpense.partEntities() = asExpense().partEntities().map {
    RecurringPartEntity(id, it.memberId, it.paidCents, it.shareCents, it.ruleValue)
}

fun RecurringWithParts.toDomain(): RecurringExpense {
    val expense = ExpenseWithParts(
        ExpenseEntity(
            recurring.id, recurring.groupId, recurring.description, recurring.note, recurring.category,
            recurring.firstDate, recurring.totalCents, recurring.splitType, recurring.createdBy,
            createdAt = 0, deletedAt = null,
        ),
        parts.map { ExpensePartEntity(recurring.id, it.memberId, it.paidCents, it.shareCents, it.ruleValue) },
    ).toDomain()
    return RecurringExpense(
        id = recurring.id,
        description = expense.description,
        category = expense.category,
        note = expense.note,
        money = expense.money,
        repeat = Repeat.entries.find { it.name == recurring.repeat } ?: Repeat.MONTHLY,
        firstDate = expense.date,
        createdBy = expense.createdBy,
    )
}
