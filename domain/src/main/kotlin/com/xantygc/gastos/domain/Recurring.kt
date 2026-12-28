package com.xantygc.gastos.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/** Cada cuánto se repite un gasto. El nombre de cada constante se guarda en la base de datos: no renombrar. */
enum class Repeat { WEEKLY, MONTHLY, YEARLY }

/**
 * Gasto que se repite: la plantilla de la que salen los gastos de cada fecha. El primer gasto es el que
 * se apuntó al crearla, con el mismo identificador que la plantilla; los siguientes se generan solos.
 */
data class RecurringExpense(
    val id: String,
    val description: String,
    val category: Category,
    val note: String,
    val money: ExpenseMoney,
    val repeat: Repeat,
    val firstDate: LocalDate,
    val createdBy: MemberId,
) {
    /**
     * Fecha de la repetición número [index], contando desde 0 en [firstDate]. Se calcula siempre desde la
     * primera fecha, así que un gasto del 31 cae el 28 en febrero y vuelve al 31 en marzo.
     */
    fun dateOf(index: Int): LocalDate = when (repeat) {
        Repeat.WEEKLY -> firstDate.plusWeeks(index.toLong())
        Repeat.MONTHLY -> firstDate.plusMonths(index.toLong())
        Repeat.YEARLY -> firstDate.plusYears(index.toLong())
    }

    /** Fechas ya vencidas hasta [today] incluida, como mucho [limit] para no generar años de golpe. */
    fun dueDates(today: LocalDate, limit: Int = MAX_CATCH_UP): List<LocalDate> =
        generateSequence(0) { it + 1 }.map(::dateOf).takeWhile { it <= today }.take(limit).toList()

    /** Primera fecha posterior a [today]. */
    fun nextDateAfter(today: LocalDate): LocalDate =
        generateSequence(0) { it + 1 }.map(::dateOf).first { it > today }

    /**
     * El gasto de una fecha. Su identificador y su fecha de creación salen solo de la plantilla y de la
     * fecha, así que dos móviles que lo generen a la vez escriben exactamente lo mismo.
     */
    fun occurrence(date: LocalDate) = Expense(
        id = occurrenceId(date),
        description = description,
        date = date,
        money = money,
        createdBy = createdBy,
        createdAt = date.atStartOfDay().toInstant(ZoneOffset.UTC),
        category = category,
        note = note,
    )

    fun occurrenceId(date: LocalDate): String = if (date == firstDate) id else "$id@$date"

    companion object {
        const val MAX_CATCH_UP = 120
    }
}

interface RecurringRepository {
    fun recurring(groupId: String): Flow<List<RecurringExpense>>

    suspend fun save(groupId: String, recurring: RecurringExpense)

    /** Deja de repetirlo. Los gastos que ya se generaron se quedan. */
    suspend fun stop(recurringId: String)
}

/** Apunta los gastos que se repiten y ya han vencido. Se puede llamar las veces que haga falta. */
class RecurringGenerator(private val recurring: RecurringRepository, private val ledgers: LedgerRepository) {
    /**
     * Crea los gastos vencidos hasta [today] que todavía no existen. Un gasto que ya existe, aunque esté
     * borrado, no se vuelve a crear: borrar uno de ellos lo deja borrado. Devuelve cuántos ha creado.
     */
    suspend fun run(groupId: String, today: LocalDate): Int {
        val templates = recurring.recurring(groupId).first()
        if (templates.isEmpty()) return 0
        val existing = ledgers.ledger(groupId).first().expenses.mapTo(mutableSetOf()) { it.id }
        var created = 0
        for (template in templates) {
            for (date in template.dueDates(today)) {
                val expense = template.occurrence(date)
                if (!existing.add(expense.id)) continue
                val change = ExpenseChange.between(null, expense, "${expense.id}:creado", template.createdBy, expense.createdAt)
                ledgers.save(groupId, expense, change)
                created++
            }
        }
        return created
    }
}
