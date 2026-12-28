package com.xantygc.gastos.ui.expense

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xantygc.gastos.domain.Expense
import com.xantygc.gastos.domain.LedgerRepository
import com.xantygc.gastos.ui.CurrentGroup
import com.xantygc.gastos.ui.CurrentGroupSource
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
data class ExpenseUiState(val form: ExpenseForm? = null, val saving: Boolean = false, val done: Boolean = false)

/** Alta de un gasto, o edición si hay [expenseId]. */
class ExpenseViewModel(
    private val expenseId: String?,
    source: CurrentGroupSource,
    private val ledgers: LedgerRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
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
            mutableState.update { it.copy(form = form, done = form == null) }
        }
    }

    fun edit(change: ExpenseForm.() -> ExpenseForm) = mutableState.update { it.copy(form = it.form?.change()) }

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
        )
    }

    fun delete() {
        original?.let { store(it.copy(deletedAt = clock.instant())) }
    }

    private fun store(expense: Expense) {
        if (state.value.saving) return
        mutableState.update { it.copy(saving = true) }
        viewModelScope.launch {
            ledgers.save(current.group.id, expense)
            mutableState.update { it.copy(done = true) }
        }
    }
}
