package com.xantygc.gastos

import android.app.Application
import com.xantygc.gastos.data.InMemoryLedgerRepository
import com.xantygc.gastos.domain.LedgerRepository

/** Punto único donde se decide qué implementación usa cada repositorio. */
class GastosApplication : Application() {
    val ledgerRepository: LedgerRepository by lazy { InMemoryLedgerRepository() }
}
