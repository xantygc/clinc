package com.xantygc.gastos.ui.expense

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xantygc.gastos.data.receipt.Receipts
import com.xantygc.gastos.domain.Expense
import com.xantygc.gastos.domain.ExpenseChange
import com.xantygc.gastos.domain.LedgerRepository
import com.xantygc.gastos.domain.RecurringExpense
import com.xantygc.gastos.domain.RecurringRepository
import com.xantygc.gastos.domain.Ticket
import com.xantygc.gastos.domain.readTicket
import com.xantygc.gastos.ui.CurrentGroup
import com.xantygc.gastos.ui.CurrentGroupSource
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** [form] es `null` mientras se carga; [done] indica que hay que cerrar la pantalla. */
data class ExpenseUiState(
    val form: ExpenseForm? = null,
    val receipt: ReceiptState = ReceiptState(),
    val history: List<ExpenseChange> = emptyList(),
    val current: CurrentGroup? = null,
    val saving: Boolean = false,
    val done: Boolean = false,
)

/** Foto del ticket. [ticket] es lo que se ha leído de ella en esta edición. */
data class ReceiptState(
    val photo: File? = null,
    val reading: Boolean = false,
    val ticket: Ticket? = null,
    val failed: Boolean = false,
)

/** Alta de un gasto, o edición si hay [expenseId]. */
class ExpenseViewModel(
    private val expenseId: String?,
    source: CurrentGroupSource,
    private val ledgers: LedgerRepository,
    private val receipts: Receipts,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val recurring: RecurringRepository? = null,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ExpenseUiState())
    val state: StateFlow<ExpenseUiState> = mutableState.asStateFlow()

    private lateinit var current: CurrentGroup

    /** Gasto que se está editando. */
    private var original: Expense? = null

    /** Se fija al abrir la pantalla: pulsar dos veces Guardar no puede crear dos gastos. */
    private val id = expenseId ?: UUID.randomUUID().toString()

    init {
        viewModelScope.launch {
            current = source.current.filterNotNull().first()
            original = current.ledger.expenses.find { it.id == expenseId && it.deletedAt == null }
            val form = original?.let { ExpenseForm.edit(current, it) }
                ?: ExpenseForm.new(current, LocalDate.now(clock)).takeIf { expenseId == null }
            // Si el gasto ya no existe no hay nada que editar.
            val receipt = ReceiptState(photo = receipts.find(id))
            mutableState.update { it.copy(form = form, receipt = receipt, current = current, done = form == null) }
            if (original != null) {
                ledgers.history(current.group.id).collect { changes ->
                    mutableState.update { it.copy(history = changes.filter { change -> change.expenseId == id }) }
                }
            }
        }
    }

    fun edit(change: ExpenseForm.() -> ExpenseForm) = mutableState.update { it.copy(form = it.form?.change()) }

    /** Guarda la foto y propone los datos que se lean. Lo que no se reconozca se queda como estaba. */
    fun scan(photo: Uri) {
        if (state.value.receipt.reading) return
        mutableState.update { it.copy(receipt = it.receipt.copy(reading = true, ticket = null, failed = false)) }
        viewModelScope.launch {
            val file = receipts.import(photo)
            if (file == null) {
                mutableState.update { it.copy(receipt = it.receipt.copy(reading = false, failed = true)) }
                return@launch
            }
            val ticket = readTicket(receipts.read(file), LocalDate.now(clock))
            mutableState.update { it.copy(form = it.form?.withTicket(ticket), receipt = ReceiptState(file, ticket = ticket)) }
        }
    }

    fun removeReceipt() = mutableState.update { it.copy(receipt = ReceiptState()) }

    fun save() {
        val form = state.value.form ?: return
        val money = form.money ?: return
        store(
            Expense(
                id = id,
                description = form.description.trim(),
                date = form.date,
                money = money,
                createdBy = original?.createdBy ?: current.me,
                createdAt = original?.createdAt ?: clock.instant(),
                category = form.category,
                note = form.note.trim(),
            ),
            template = form.repeat?.takeIf { original == null }?.let { repeat ->
                RecurringExpense(
                    id = id,
                    description = form.description.trim(),
                    category = form.category,
                    note = form.note.trim(),
                    money = money,
                    repeat = repeat,
                    firstDate = form.date,
                    createdBy = current.me,
                )
            },
        )
    }

    fun delete() {
        removeReceipt()
        original?.let { store(it.copy(deletedAt = clock.instant())) }
    }

    private fun store(expense: Expense, template: RecurringExpense? = null) {
        if (state.value.saving) return
        mutableState.update { it.copy(saving = true) }
        viewModelScope.launch {
            val change = ExpenseChange.between(original, expense, UUID.randomUUID().toString(), current.me, clock.instant())
            if (change != null) ledgers.save(current.group.id, expense, change)
            // Después del primer gasto: así el generador nunca lo crea antes de que exista.
            if (template != null) recurring?.save(current.group.id, template)
            receipts.attach(id, state.value.receipt.photo)
            mutableState.update { it.copy(done = true) }
        }
    }
}
