package com.xantygc.gastos.ui.expense

import com.xantygc.gastos.domain.Category
import com.xantygc.gastos.domain.Cents
import com.xantygc.gastos.domain.Expense
import com.xantygc.gastos.domain.ExpenseMoney
import com.xantygc.gastos.domain.Member
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.domain.Repeat
import com.xantygc.gastos.domain.SplitError
import com.xantygc.gastos.domain.SplitRule
import com.xantygc.gastos.domain.Ticket
import com.xantygc.gastos.domain.TicketItem
import com.xantygc.gastos.domain.splitByItems
import com.xantygc.gastos.domain.sum
import com.xantygc.gastos.domain.isValidAmount
import com.xantygc.gastos.domain.sharesOf
import com.xantygc.gastos.domain.validate
import com.xantygc.gastos.ui.CurrentGroup
import com.xantygc.gastos.ui.common.formatHundredths
import com.xantygc.gastos.ui.common.parseHundredths
import com.xantygc.gastos.ui.common.parseValues
import com.xantygc.gastos.ui.common.withValue
import java.time.LocalDate

enum class SplitMode { EQUAL, PERCENT, EXACT }

/** Lo que hay escrito en el formulario de un gasto, sea válido o no. */
data class ExpenseForm(
    val candidates: List<Member>,
    val payer: MemberId,
    val date: LocalDate,
    val amount: String = "",
    val description: String = "",
    val note: String = "",
    val category: Category = Category.OTHER,
    val mode: SplitMode = SplitMode.EQUAL,
    val participants: Set<MemberId> = emptySet(),
    val percents: Map<MemberId, String> = emptyMap(),
    val exacts: Map<MemberId, String> = emptyMap(),
    /** Solo se elige al crear un gasto: `null` es que no se repite. */
    val repeat: Repeat? = null,
    /** Líneas leídas del ticket y quién ha tomado cada una (por posición). Sin dueños es de todos. */
    val items: List<TicketItem> = emptyList(),
    val itemOwners: Map<Int, Set<MemberId>> = emptyMap(),
) {
    private val ids get() = candidates.map { it.id }

    val total: Cents? get() = parseHundredths(amount)?.let(::Cents)?.takeIf { it.isValidAmount }

    /** `null` si alguna cantidad del reparto no es un número. */
    private val rule: SplitRule?
        get() = when (mode) {
            SplitMode.EQUAL -> SplitRule.Equal(participants)
            SplitMode.PERCENT -> percents.parseValues(ids)
                ?.let { values -> SplitRule.Percent(values.mapValues { it.value.toInt() }) }
            SplitMode.EXACT -> exacts.parseValues(ids)
                ?.let { values -> SplitRule.Exact(values.mapValues { Cents(it.value) }) }
        }

    /** Solo se avisa del reparto cuando ya hay un importe con el que compararlo. */
    val splitError: SplitError?
        get() = total?.let { total -> rule.let { if (it == null) SplitError.ShareOutOfRange else it.validate(total) } }

    /** Importe y reparto listos para guardar, o `null` si falta algo. */
    val money: ExpenseMoney?
        get() {
            val total = total ?: return null
            val rule = rule?.takeIf { it.validate(total) == null } ?: return null
            return ExpenseMoney.split(total, payer, rule)
        }

    /** Rellena lo leído en el ticket. El concepto ya escrito se respeta. */
    fun withTicket(ticket: Ticket) = copy(
        amount = ticket.amount?.let { formatHundredths(it.value) } ?: amount,
        date = ticket.date ?: date,
        description = description.ifBlank { ticket.merchant.orEmpty() },
        items = ticket.items,
        itemOwners = emptyMap(),
    )

    fun ownersOf(index: Int): Set<MemberId> = itemOwners[index]?.takeIf { it.isNotEmpty() } ?: ids.toSet()

    /** Lo que suman las líneas leídas. */
    val itemsTotal: Cents get() = items.map { it.amount }.sum()

    /** Marca o desmarca a [member] en una línea y recalcula el reparto. Una línea nunca se queda sin nadie. */
    fun toggleItemOwner(index: Int, member: MemberId): ExpenseForm {
        val current = ownersOf(index)
        val next = if (member in current) current - member else current + member
        if (next.isEmpty()) return this
        return copy(itemOwners = itemOwners + (index to next)).applyItems()
    }

    /** Reparto exacto según las líneas; si no se puede calcular (falta el importe) no cambia nada. */
    fun applyItems(): ExpenseForm {
        val total = total ?: return this
        val rule = splitByItems(total, items.map { it.amount }, itemOwners, ids.toSet()) ?: return this
        return copy(mode = SplitMode.EXACT, exacts = rule.amounts.toText())
    }

    fun toggleParticipant(id: MemberId) =
        copy(participants = if (id in participants) participants - id else participants + id)

    fun withPercent(id: MemberId, text: String) =
        copy(percents = percents.withValue(id, text, ids, SplitRule.Percent.WHOLE.toLong()))

    fun withExact(id: MemberId, text: String) = copy(exacts = exacts.withValue(id, text, ids, total?.value))

    /** Al cambiar de tipo de reparto se parte de lo que ya había, para no empezar de cero. */
    fun withMode(newMode: SplitMode): ExpenseForm {
        val changed = copy(mode = newMode)
        return when {
            newMode == SplitMode.PERCENT && percents.values.all { it.isBlank() } && participants.isNotEmpty() -> {
                val whole = Cents(SplitRule.Percent.WHOLE.toLong())
                val shares = SplitRule.Equal(participants).sharesOf(whole, setOf(payer))
                changed.copy(percents = shares.toText())
            }
            newMode == SplitMode.EXACT && mode != SplitMode.EXACT ->
                money?.let { changed.copy(exacts = it.shares.toText()) } ?: changed
            else -> changed
        }
    }

    companion object {
        fun new(current: CurrentGroup, today: LocalDate) = ExpenseForm(
            candidates = current.group.activeMembers,
            payer = current.me,
            date = today,
            participants = current.group.activeMembers.mapTo(mutableSetOf()) { it.id },
        ).withRule(current.group.defaultRule())

        /** Incluye a quien ya no está en el grupo si aparece en el gasto. */
        fun edit(current: CurrentGroup, expense: Expense): ExpenseForm {
            val involved = expense.money.paidBy.keys + expense.money.shares.keys
            return ExpenseForm(
                candidates = current.group.members.filter { it.active || it.id in involved },
                payer = expense.money.paidBy.keys.firstOrNull() ?: current.me,
                date = expense.date,
                amount = formatHundredths(expense.money.total.value),
                description = expense.description,
                note = expense.note,
                category = expense.category,
                participants = expense.money.shares.keys,
            ).withRule(expense.money.rule)
        }

        private fun ExpenseForm.withRule(rule: SplitRule) = when (rule) {
            is SplitRule.Equal -> copy(mode = SplitMode.EQUAL, participants = rule.participants)
            is SplitRule.Percent -> copy(
                mode = SplitMode.PERCENT,
                percents = rule.basisPoints.mapValues { formatHundredths(it.value.toLong()) },
            )
            is SplitRule.Exact -> copy(mode = SplitMode.EXACT, exacts = rule.amounts.toText())
        }

        private fun Map<MemberId, Cents>.toText() = mapValues { formatHundredths(it.value.value) }
    }
}
