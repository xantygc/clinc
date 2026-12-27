package com.xantygc.gastos.ui.home

import com.xantygc.gastos.data.InMemoryLedgerRepository
import com.xantygc.gastos.domain.Cents
import com.xantygc.gastos.domain.Expense
import com.xantygc.gastos.domain.ExpenseMoney
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.domain.Settlement
import com.xantygc.gastos.domain.SplitRule
import java.time.Instant
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val ana = MemberId("ana")
    private val luis = MemberId("luis")
    private val today = LocalDate.of(2026, 12, 27)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `el estado sigue el ciclo gasto, pago pendiente y pago confirmado`() = runTest {
        val repository = InMemoryLedgerRepository()
        val viewModel = HomeViewModel(repository)
        viewModel.state.launchIn(backgroundScope + UnconfinedTestDispatcher(testScheduler))
        assertEquals(HomeUiState.Settled, viewModel.state.value)

        val money = ExpenseMoney.split(Cents(1000), paidBy = ana, rule = SplitRule.Equal(setOf(ana, luis)))
        repository.save(Expense("gasto", "Compra", today, money))
        assertEquals(HomeUiState.Unsettled, viewModel.state.value)

        val payment = Settlement("pago", luis, ana, Cents(500), today, registeredBy = luis)
        repository.save(payment)
        assertEquals(HomeUiState.Unsettled, viewModel.state.value)

        repository.save(payment.confirm(by = ana, at = Instant.EPOCH))
        assertEquals(HomeUiState.Settled, viewModel.state.value)
    }
}
