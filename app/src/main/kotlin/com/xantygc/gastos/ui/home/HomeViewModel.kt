package com.xantygc.gastos.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xantygc.gastos.domain.Cents
import com.xantygc.gastos.domain.LedgerRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class HomeUiState { Loading, Settled, Unsettled }

class HomeViewModel(repository: LedgerRepository) : ViewModel() {
    val state: StateFlow<HomeUiState> = repository.ledger
        .map { ledger ->
            if (ledger.balances.values.all { it == Cents.ZERO }) HomeUiState.Settled else HomeUiState.Unsettled
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState.Loading)
}
