package com.xantygc.gastos.data.cloud

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.xantygc.gastos.domain.Category
import com.xantygc.gastos.domain.Cents
import com.xantygc.gastos.domain.Expense
import com.xantygc.gastos.domain.ExpenseChange
import com.xantygc.gastos.domain.ExpenseField
import com.xantygc.gastos.domain.ExpenseMoney
import com.xantygc.gastos.domain.FieldChange
import com.xantygc.gastos.domain.Group
import com.xantygc.gastos.domain.Invitation
import com.xantygc.gastos.domain.Member
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.domain.Settlement
import com.xantygc.gastos.domain.Sharing
import com.xantygc.gastos.domain.SplitRule
import com.xantygc.gastos.domain.validate
import java.time.Instant
import java.time.LocalDate

// Forma de los documentos de Firestore. Las reglas de firebase/firestore.rules comprueban estos
// mismos campos: cualquier cambio tiene que hacerse en los dos sitios.

internal const val GROUPS = "groups"
internal const val EXPENSES = "expenses"
internal const val SETTLEMENTS = "settlements"
internal const val CHANGES = "changes"
internal const val INVITES = "invites"
internal const val UPDATED_AT = "updatedAt"

private const val EQUAL = "EQUAL"
private const val PERCENT = "PERCENT"
private const val EXACT = "EXACT"

internal fun Group.toDocument(uid: String, me: MemberId): Map<String, Any?> = mapOf(
    "name" to name,
    "maxMembers" to maxMembers,
    "members" to memberDocuments(),
    "accounts" to mapOf(uid to me.value),
    "accountIds" to listOf(uid),
    "createdBy" to uid,
    "joinedWith" to null,
)

internal fun Group.memberDocuments(): Map<String, Map<String, Any?>> =
    members.withIndex().associate { (index, member) ->
        member.id.value to mapOf(
            "name" to member.name,
            "active" to member.active,
            "position" to index,
            "basisPoints" to defaultPercent?.basisPoints?.get(member.id),
        )
    }

/** Falla si el documento no es un grupo válido o [uid] no es miembro. */
internal fun DocumentSnapshot.toGroup(uid: String): Group {
    val accounts = accounts()
    val members = map("members").mapValues { (_, value) -> value as Map<*, *> }
    val percents = members.mapNotNull { (id, member) ->
        (member["basisPoints"] as Number?)?.let { MemberId(id) to it.toInt() }
    }.toMap()
    val active = members.filterValues { it["active"] == true }.keys
    // Si alguien sale mientras otro cambia el reparto, puede quedar uno que ya no vale: se ignora.
    val defaultPercent = SplitRule.Percent(percents).takeIf { rule ->
        rule.validate(Cents.MAX_AMOUNT) == null && percents.keys.all { it.value in active }
    }
    return Group(
        id = id,
        name = getString("name").orEmpty(),
        maxMembers = checkNotNull(getLong("maxMembers")).toInt(),
        members = members.entries.sortedBy { (it.value["position"] as Number).toInt() }.map { (id, member) ->
            Member(MemberId(id), member["name"] as String, active = id in active, hasAccount = id in accounts.values)
        },
        defaultPercent = defaultPercent,
        sharing = Sharing(MemberId(accounts.getValue(uid)), canRemoveAccounts = getString("createdBy") == uid),
    )
}

/** Personas del grupo vinculadas a cada cuenta. */
internal fun DocumentSnapshot.accounts(): Map<String, String> = map("accounts").mapValues { it.value as String }

internal fun Expense.toDocument(updatedBy: MemberId): Map<String, Any?> = mapOf(
    "description" to description,
    "note" to note,
    "category" to category.name,
    "date" to date.toString(),
    "money" to mapOf(
        "totalCents" to money.total.value,
        "paidBy" to money.paidBy.toDocument { it.value },
        "splitMode" to when (money.rule) {
            is SplitRule.Equal -> EQUAL
            is SplitRule.Percent -> PERCENT
            is SplitRule.Exact -> EXACT
        },
        "splitInput" to when (val rule = money.rule) {
            is SplitRule.Equal -> rule.participants.associate { it.value to 1 }
            is SplitRule.Percent -> rule.basisPoints.toDocument { it }
            is SplitRule.Exact -> rule.amounts.toDocument { it.value }
        },
        "shares" to money.shares.toDocument { it.value },
    ),
    "createdBy" to createdBy.value,
    "createdAt" to createdAt.toTimestamp(),
    "deletedAt" to deletedAt?.toTimestamp(),
    "updatedBy" to updatedBy.value,
    UPDATED_AT to FieldValue.serverTimestamp(),
)

internal fun DocumentSnapshot.toExpense(): Expense {
    val money = map("money")
    fun amounts(field: String) = (money[field] as Map<*, *>).entries
        .associate { MemberId(it.key as String) to Cents((it.value as Number).toLong()) }

    val input = amounts("splitInput")
    return Expense(
        id = id,
        description = getString("description").orEmpty(),
        note = getString("note").orEmpty(),
        category = Category.entries.find { it.name == getString("category") } ?: Category.OTHER,
        date = LocalDate.parse(getString("date")),
        money = ExpenseMoney(
            total = Cents((money["totalCents"] as Number).toLong()),
            paidBy = amounts("paidBy"),
            rule = when (money["splitMode"]) {
                EQUAL -> SplitRule.Equal(input.keys)
                PERCENT -> SplitRule.Percent(input.mapValues { it.value.value.toInt() })
                else -> SplitRule.Exact(input)
            },
            shares = amounts("shares"),
        ),
        createdBy = MemberId(checkNotNull(getString("createdBy"))),
        createdAt = checkNotNull(getTimestamp("createdAt")).toInstant(),
        deletedAt = getTimestamp("deletedAt")?.toInstant(),
    )
}

internal fun Settlement.toDocument(): Map<String, Any?> {
    val (resolvedBy, resolvedAt) = when (val status = status) {
        Settlement.Status.Pending -> null to null
        is Settlement.Status.Confirmed -> status.by to status.at
        is Settlement.Status.Rejected -> status.by to status.at
    }
    return mapOf(
        "from" to from.value,
        "to" to to.value,
        "amountCents" to amount.value,
        "date" to date.toString(),
        "registeredBy" to registeredBy.value,
        "status" to when (status) {
            Settlement.Status.Pending -> "PENDING"
            is Settlement.Status.Confirmed -> "CONFIRMED"
            is Settlement.Status.Rejected -> "REJECTED"
        },
        "resolvedBy" to resolvedBy?.value,
        "resolvedAt" to resolvedAt?.toTimestamp(),
        "rejectionReason" to (status as? Settlement.Status.Rejected)?.reason,
        UPDATED_AT to FieldValue.serverTimestamp(),
    )
}

internal fun DocumentSnapshot.toSettlement(): Settlement {
    fun text(field: String) = checkNotNull(getString(field)) { "Falta $field" }
    fun by() = MemberId(text("resolvedBy"))
    fun at() = checkNotNull(getTimestamp("resolvedAt")).toInstant()
    return Settlement(
        id = id,
        from = MemberId(text("from")),
        to = MemberId(text("to")),
        amount = Cents(checkNotNull(getLong("amountCents"))),
        date = LocalDate.parse(text("date")),
        registeredBy = MemberId(text("registeredBy")),
        status = when (val status = text("status")) {
            "PENDING" -> Settlement.Status.Pending
            "CONFIRMED" -> Settlement.Status.Confirmed(by(), at())
            "REJECTED" -> Settlement.Status.Rejected(by(), at(), getString("rejectionReason"))
            else -> error("Estado desconocido: $status")
        },
    )
}

internal fun ExpenseChange.toDocument(): Map<String, Any?> = mapOf(
    "expenseId" to expenseId,
    "by" to by.value,
    "at" to at.toTimestamp(),
    "action" to action.name,
    "fields" to fields.map { mapOf("field" to it.field.name, "before" to it.before, "after" to it.after) },
    UPDATED_AT to FieldValue.serverTimestamp(),
)

internal fun DocumentSnapshot.toExpenseChange() = ExpenseChange(
    id = id,
    expenseId = checkNotNull(getString("expenseId")),
    by = MemberId(checkNotNull(getString("by"))),
    at = checkNotNull(getTimestamp("at")).toInstant(),
    action = ExpenseChange.Action.valueOf(checkNotNull(getString("action"))),
    fields = (get("fields") as List<*>).map { it as Map<*, *> }.map {
        FieldChange(ExpenseField.valueOf(it["field"] as String), it["before"] as String, it["after"] as String)
    },
)

internal fun Invitation.toDocument(): Map<String, Any?> = mapOf(
    "groupId" to groupId,
    "groupName" to groupName,
    "memberId" to memberId.value,
    "memberName" to memberName,
    "inviterName" to inviterName,
    "expiresAt" to expiresAt.toTimestamp(),
)

internal fun DocumentSnapshot.toInvitation() = Invitation(
    code = id,
    groupId = checkNotNull(getString("groupId")),
    groupName = getString("groupName").orEmpty(),
    memberId = MemberId(checkNotNull(getString("memberId"))),
    memberName = getString("memberName").orEmpty(),
    inviterName = getString("inviterName").orEmpty(),
    expiresAt = checkNotNull(getTimestamp("expiresAt")).toInstant(),
)

private fun <T> Map<MemberId, T>.toDocument(value: (T) -> Any) = entries.associate { it.key.value to value(it.value) }

@Suppress("UNCHECKED_CAST")
private fun DocumentSnapshot.map(field: String) = checkNotNull(get(field) as? Map<String, Any?>) { "Falta $field" }

private fun Instant.toTimestamp() = Timestamp(epochSecond, nano)
private fun Timestamp.toInstant(): Instant = Instant.ofEpochSecond(seconds, nanoseconds.toLong())
