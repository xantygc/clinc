package com.xantygc.gastos.ui.payment

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xantygc.gastos.domain.Cents
import com.xantygc.gastos.domain.LedgerRepository
import com.xantygc.gastos.domain.Member
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.domain.Settlement
import com.xantygc.gastos.domain.isValidAmount
import com.xantygc.gastos.domain.suggestPayments
import com.xantygc.gastos.ui.CurrentGroup
import com.xantygc.gastos.ui.CurrentGroupSource
import com.xantygc.gastos.ui.common.formatHundredths
import com.xantygc.gastos.ui.common.parseHundredths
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

/** Pago entre quien usa la app y [other]. Los pagos entre otras dos personas los registran ellas. */
data class PaymentForm(
    val others: List<Member>,
    val other: MemberId,
    val iPaid: Boolean,
    val date: LocalDate,
    val amount: String = "",
) {
    val cents: Cents? get() = parseHundredths(amount)?.let(::Cents)?.takeIf { it.isValidAmount }

    companion object {
        /** Propone el pago sugerido con [with], o con quien toque si es `null`. */
        fun new(current: CurrentGroup, with: MemberId?, today: LocalDate): PaymentForm {
            // Quien ya salió del grupo no podría confirmar el pago.
            val others = current.group.activeMembers.filter { it.id != current.me }
            val candidates = with?.let(::listOf) ?: others.map { it.id }
            val suggested = suggestPayments(current.ledger.balances).firstOrNull {
                (it.from == current.me && it.to in candidates) || (it.to == current.me && it.from in candidates)
            }
            val iPaid = suggested == null || suggested.from == current.me
            return PaymentForm(
                others = others,
                other = with ?: suggested?.let { if (iPaid) it.to else it.from } ?: others.first().id,
                iPaid = iPaid,
                date = today,
                amount = suggested?.let { formatHundredths(it.amount.value) }.orEmpty(),
            )
        }
    }
}

data class PaymentUiState(val form: PaymentForm? = null, val saving: Boolean = false, val done: Boolean = false)

class PaymentViewModel(
    with: MemberId?,
    source: CurrentGroupSource,
    private val ledgers: LedgerRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {
    private val mutableState = MutableStateFlow(PaymentUiState())
    val state: StateFlow<PaymentUiState> = mutableState.asStateFlow()

    private lateinit var current: CurrentGroup
    private val id = UUID.randomUUID().toString()

    init {
        viewModelScope.launch {
            current = source.current.filterNotNull().first()
            mutableState.update { it.copy(form = PaymentForm.new(current, with, LocalDate.now(clock))) }
        }
    }

    fun edit(change: PaymentForm.() -> PaymentForm) = mutableState.update { it.copy(form = it.form?.change()) }

    fun save() {
        val form = state.value.form ?: return
        val amount = form.cents ?: return
        if (state.value.saving) return
        mutableState.update { it.copy(saving = true) }
        val me = current.me
        val settlement = Settlement(
            id = id,
            from = if (form.iPaid) me else form.other,
            to = if (form.iPaid) form.other else me,
            amount = amount,
            date = form.date,
            registeredBy = me,
        )
        viewModelScope.launch {
            ledgers.save(current.group.id, settlement)
            mutableState.update { it.copy(done = true) }
        }
    }
}
