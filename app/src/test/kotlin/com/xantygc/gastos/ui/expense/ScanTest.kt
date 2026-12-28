package com.xantygc.gastos.ui.expense

import android.net.Uri
import android.os.Looper
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.xantygc.gastos.couple
import com.xantygc.gastos.data.local.GastosDatabase
import com.xantygc.gastos.data.local.RoomGroupRepository
import com.xantygc.gastos.data.local.RoomLedgerRepository
import com.xantygc.gastos.data.local.RoomSessionRepository
import com.xantygc.gastos.data.receipt.Receipts
import com.xantygc.gastos.ana
import com.xantygc.gastos.domain.Cents
import com.xantygc.gastos.luis
import com.xantygc.gastos.domain.TextLine
import com.xantygc.gastos.ui.CurrentGroupSource
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** Lo que pasa entre la foto y el gasto guardado, con un reconocedor de texto falso. */
@RunWith(RobolectricTestRunner::class)
class ScanTest {
    private class FakeReceipts(var text: List<TextLine>, val photo: File) : Receipts {
        val attached = mutableMapOf<String, File?>()
        override suspend fun import(photo: Uri) = this.photo.takeIf { it.exists() }
        override suspend fun read(photo: File) = text
        override fun find(expenseId: String) = attached[expenseId]
        override suspend fun attach(expenseId: String, photo: File?) {
            attached[expenseId] = photo
        }
    }

    private fun lines(vararg rows: String) = rows.mapIndexed { i, text -> TextLine(text, 0, i * 40, 300, i * 40 + 30) }

    private val database = Room.inMemoryDatabaseBuilder<GastosDatabase>(RuntimeEnvironment.getApplication())
        .setDriver(AndroidSQLiteDriver()).build()
    private val groups = RoomGroupRepository(database.groupDao())
    private val ledgers = RoomLedgerRepository(groups, database.ledgerDao())
    private val sessions = RoomSessionRepository(database.sessionDao())
    private val clock = Clock.fixed(Instant.parse("2026-12-28T12:00:00Z"), ZoneOffset.UTC)

    private fun viewModel(receipts: Receipts, expenseId: String? = null): ExpenseViewModel {
        runBlocking { groups.save(couple) }
        return ExpenseViewModel(expenseId, CurrentGroupSource(groups, ledgers, sessions), ledgers, receipts, clock)
    }

    /** El ViewModel trabaja en el hilo principal, que aquí hay que ir vaciando a mano. */
    private fun <T> wait(check: () -> T?): T {
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            check()?.let { return it }
            Thread.sleep(10)
        }
        error("No llega lo esperado")
    }

    @Test
    fun `la foto rellena importe, fecha y comercio, que siguen siendo editables, y se guarda con el gasto`() {
        val photo = File.createTempFile("ticket", ".jpg").apply { writeText("jpg") }
        val receipts = FakeReceipts(lines("MERCADONA, S.A.", "27/12/2026", "TOTAL", "43,21"), photo)
        val viewModel = viewModel(receipts)
        wait { viewModel.state.value.form }

        viewModel.scan(Uri.parse("content://foto"))
        val state = wait { viewModel.state.value.takeIf { it.receipt.photo != null } }
        val form = assertNotNull(state.form)
        assertEquals(Cents(4321), form.total)
        assertEquals("Mercadona", form.description)
        assertEquals("2026-12-27", form.date.toString())
        assertEquals(true, state.receipt.ticket?.amountIsSure)

        viewModel.edit { copy(amount = "43,12") }
        viewModel.save()
        wait { viewModel.state.value.takeIf { it.done } }
        assertEquals(photo, receipts.attached.values.single())
        val saved = runBlocking { ledgers.ledger(couple.id).first().expenses.single() }
        assertEquals(Cents(4312), saved.money.total)
        assertEquals(1, runBlocking { ledgers.history(couple.id).first() }.size)
    }

    @Test
    fun `las lineas del ticket permiten repartir lo que ha tomado cada uno`() {
        val photo = File.createTempFile("ticket", ".jpg").apply { writeText("jpg") }
        val receipts = FakeReceipts(
            lines("BAR PEPE", "27/12/2026", "PIZZA 12,00", "CERVEZA 4,00", "POSTRE 3,00", "TOTAL 19,00"),
            photo,
        )
        val viewModel = viewModel(receipts)
        wait { viewModel.state.value.form }

        viewModel.scan(Uri.parse("content://foto"))
        val form = assertNotNull(wait { viewModel.state.value.takeIf { it.receipt.photo != null } }.form)
        assertEquals(listOf("Pizza", "Cerveza", "Postre"), form.items.map { it.description })
        assertEquals(form.total, form.itemsTotal)

        // La pizza es de Ana, la cerveza de Luis y el postre se comparte.
        viewModel.edit { toggleItemOwner(0, luis) }
        viewModel.edit { toggleItemOwner(1, ana) }
        val split = assertNotNull(viewModel.state.value.form)
        assertEquals(SplitMode.EXACT, split.mode)
        assertEquals(mapOf(ana to Cents(1350), luis to Cents(550)), split.money?.shares)

        // Una línea no se queda nunca sin nadie.
        assertEquals(split, split.toggleItemOwner(0, ana))

        viewModel.save()
        wait { viewModel.state.value.takeIf { it.done } }
        val saved = runBlocking { ledgers.ledger(couple.id).first().expenses.single() }
        assertEquals(mapOf(ana to Cents(1350), luis to Cents(550)), saved.money.shares)
        assertEquals(Cents(1900), saved.money.total)
    }

    @Test
    fun `si no se lee nada se avisa y no se cambia lo escrito`() {
        val photo = File.createTempFile("ticket", ".jpg").apply { writeText("jpg") }
        val viewModel = viewModel(FakeReceipts(emptyList(), photo))
        wait { viewModel.state.value.form }
        viewModel.edit { copy(amount = "5", description = "Pan") }

        viewModel.scan(Uri.parse("content://foto"))
        val state = wait { viewModel.state.value.takeIf { it.receipt.photo != null } }
        assertEquals(Cents(500) to "Pan", state.form?.total to state.form?.description)
        assertEquals(com.xantygc.gastos.domain.Ticket(), state.receipt.ticket)
    }

    @Test
    fun `una foto que no se puede abrir no deja nada a medias`() {
        val viewModel = viewModel(FakeReceipts(emptyList(), File("no-existe.jpg")))
        wait { viewModel.state.value.form }

        viewModel.scan(Uri.parse("content://foto"))
        val state = wait { viewModel.state.value.takeIf { it.receipt.failed } }
        assertNull(state.receipt.photo)
        assertEquals(false, state.receipt.reading)
    }
}
