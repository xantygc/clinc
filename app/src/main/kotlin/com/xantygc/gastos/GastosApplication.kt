package com.xantygc.gastos

import android.app.Application
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.xantygc.gastos.data.local.GastosDatabase
import com.xantygc.gastos.data.local.RoomGroupRepository
import com.xantygc.gastos.data.local.RoomLedgerRepository
import com.xantygc.gastos.data.local.RoomSessionRepository
import com.xantygc.gastos.domain.GroupRepository
import com.xantygc.gastos.domain.LedgerRepository
import com.xantygc.gastos.domain.SessionRepository

/** Punto único donde se decide qué implementación usa cada repositorio. */
class GastosApplication : Application() {
    private val database by lazy {
        Room.databaseBuilder<GastosDatabase>(this, "gastos.db")
            .setDriver(AndroidSQLiteDriver())
            .build()
    }

    val groupRepository: GroupRepository by lazy { RoomGroupRepository(database.groupDao()) }
    val ledgerRepository: LedgerRepository by lazy { RoomLedgerRepository(groupRepository, database.ledgerDao()) }
    val sessionRepository: SessionRepository by lazy { RoomSessionRepository(database.sessionDao()) }
}
