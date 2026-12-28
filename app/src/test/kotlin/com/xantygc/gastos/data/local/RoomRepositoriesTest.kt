package com.xantygc.gastos.data.local

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.xantygc.gastos.ana
import com.xantygc.gastos.couple
import com.xantygc.gastos.domain.Category
import com.xantygc.gastos.domain.Cents
import com.xantygc.gastos.domain.ExpenseMoney
import com.xantygc.gastos.domain.RecurringExpense
import com.xantygc.gastos.domain.RecurringGenerator
import com.xantygc.gastos.domain.Repeat
import com.xantygc.gastos.domain.Session
import com.xantygc.gastos.domain.Settlement
import com.xantygc.gastos.domain.SplitRule
import com.xantygc.gastos.expense
import com.xantygc.gastos.family
import com.xantygc.gastos.luis
import com.xantygc.gastos.marta
import com.xantygc.gastos.now
import com.xantygc.gastos.today
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class RoomRepositoriesTest {
    private val database = Room.inMemoryDatabaseBuilder<GastosDatabase>(RuntimeEnvironment.getApplication())
        .setDriver(AndroidSQLiteDriver())
        .build()
    private val groups = RoomGroupRepository(database.groupDao())
    private val ledgers = RoomLedgerRepository(groups, database.ledgerDao())
    private val sessions = RoomSessionRepository(database.sessionDao())

    @AfterTest
    fun tearDown() = database.close()

    @Test
    fun `un grupo se lee igual que se guardo, tambien tras cambiarlo`() = runTest {
        val percent = SplitRule.Percent(mapOf(ana to 6000, luis to 4000))
        val changed = family.copy(
            name = "Piso",
            members = family.members.map { if (it.id == marta) it.copy(active = false) else it },
            defaultPercent = percent,
        )

        groups.save(family)
        assertEquals(listOf(family), groups.groups.first())
        groups.save(changed)
        assertEquals(listOf(changed), groups.groups.first())
    }

    @Test
    fun `los tres repartos se leen igual que se guardaron`() = runTest {
        groups.save(family)
        val expenses = listOf(
            expense("1", 1000, ana, SplitRule.Equal(setOf(ana, luis, marta))),
            // Quien paga puede no participar, y alguien puede tener una cuota de cero.
            expense("2", 999, luis, SplitRule.Percent(mapOf(ana to 10_000, marta to 0))),
            expense("3", 500, marta, SplitRule.Exact(mapOf(ana to Cents(499), luis to Cents(1))))
                .copy(category = Category.HOME, note = "Con tique", deletedAt = now),
        )
        expenses.forEach { ledgers.save(family.id, it) }

        assertEquals(expenses, ledgers.ledger(family.id).first().expenses.sortedBy { it.id })
    }

    @Test
    fun `un gasto recurrente se lee igual que se guardo y se puede detener`() = runTest {
        groups.save(family)
        val recurring = RoomRecurringRepository(database.recurringDao())
        val rent = RecurringExpense(
            id = "alquiler",
            description = "Alquiler",
            category = Category.HOME,
            note = "Día 1",
            money = ExpenseMoney.split(Cents(80000), luis, SplitRule.Percent(mapOf(ana to 6000, luis to 4000))),
            repeat = Repeat.MONTHLY,
            firstDate = LocalDate.of(2026, 10, 1),
            createdBy = ana,
        )
        recurring.save(family.id, rent)
        assertEquals(listOf(rent), recurring.recurring(family.id).first())

        // Editar la plantilla la sustituye entera.
        val changed = rent.copy(money = ExpenseMoney.split(Cents(5000), ana, SplitRule.Equal(setOf(ana, luis))), repeat = Repeat.WEEKLY)
        recurring.save(family.id, changed)
        assertEquals(listOf(changed), recurring.recurring(family.id).first())

        recurring.stop("alquiler")
        assertEquals(emptyList(), recurring.recurring(family.id).first())
    }

    @Test
    fun `el generador apunta lo vencido con la base de datos real y no repite al volver a abrir`() = runTest {
        groups.save(family)
        val recurring = RoomRecurringRepository(database.recurringDao())
        val rent = RecurringExpense(
            "alquiler", "Alquiler", Category.HOME, "", ExpenseMoney.split(Cents(80000), ana, SplitRule.Equal(setOf(ana, luis))),
            Repeat.MONTHLY, LocalDate.of(2026, 10, 1), ana,
        )
        ledgers.save(family.id, rent.occurrence(rent.firstDate))
        recurring.save(family.id, rent)
        val generator = RecurringGenerator(recurring, ledgers)

        assertEquals(2, generator.run(family.id, LocalDate.of(2026, 12, 28)))
        assertEquals(0, generator.run(family.id, LocalDate.of(2026, 12, 28)))
        val expenses = ledgers.ledger(family.id).first().expenses
        assertEquals(listOf("alquiler", "alquiler@2026-11-01", "alquiler@2026-12-01"), expenses.map { it.id }.sorted())
        assertEquals(Cents(240000), ledgers.ledger(family.id).first().expenses.map { it.money.total }.fold(Cents.ZERO, Cents::plus))
        // Cada gasto generado deja su anotación en el historial.
        assertEquals(2, ledgers.history(family.id).first().size)
    }

    @Test
    fun `editar un gasto lo sustituye entero y no lo duplica`() = runTest {
        groups.save(family)
        ledgers.save(family.id, expense("1", 1000, ana, SplitRule.Equal(setOf(ana, luis, marta))))
        val edited = expense("1", 600, luis, SplitRule.Equal(setOf(ana, luis)))
        ledgers.save(family.id, edited)

        val ledger = ledgers.ledger(family.id).first()
        assertEquals(listOf(edited), ledger.expenses)
        assertEquals(mapOf(ana to Cents(-300), luis to Cents(300), marta to Cents.ZERO), ledger.balances)
    }

    @Test
    fun `guardar el grupo no borra sus movimientos y cada grupo ve solo los suyos`() = runTest {
        val other = couple.copy(id = "viaje", name = "Viaje")
        groups.save(couple)
        groups.save(other)
        val saved = expense("1", 1000, ana, SplitRule.Equal(setOf(ana, luis)))
        ledgers.save(couple.id, saved)
        groups.save(couple.copy(name = "Nueva casa"))

        assertEquals(listOf(saved), ledgers.ledger(couple.id).first().expenses)
        assertEquals(emptyList(), ledgers.ledger(other.id).first().expenses)
    }

    @Test
    fun `las liquidaciones conservan su estado`() = runTest {
        groups.save(couple)
        val pending = Settlement("1", luis, ana, Cents(500), today, registeredBy = luis)
        val settlements = listOf(
            pending,
            pending.copy(id = "2").confirm(ana, now),
            pending.copy(id = "3").reject(ana, now, "No me ha llegado"),
        )
        settlements.forEach { ledgers.save(couple.id, it) }

        val ledger = ledgers.ledger(couple.id).first()
        assertEquals(settlements, ledger.settlements)
        assertEquals(Cents(500), ledger.balances[luis])
    }

    @Test
    fun `recuerda el grupo abierto y quien usa la app en cada uno`() = runTest {
        assertEquals(Session(), sessions.session.first())

        sessions.selectGroup("casa")
        sessions.selectGroup("viaje")
        sessions.actAs("casa", ana)
        sessions.actAs("viaje", ana)
        sessions.actAs("viaje", luis)

        assertEquals(Session("viaje", mapOf("casa" to ana, "viaje" to luis)), sessions.session.first())
    }
}
