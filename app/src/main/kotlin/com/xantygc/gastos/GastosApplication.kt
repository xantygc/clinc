package com.xantygc.gastos

import android.annotation.SuppressLint
import android.app.Application
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.xantygc.gastos.data.cloud.Cloud
import com.xantygc.gastos.data.local.GastosDatabase
import com.xantygc.gastos.data.local.RoomGroupRepository
import com.xantygc.gastos.data.local.RoomLedgerRepository
import com.xantygc.gastos.data.local.RoomRecurringRepository
import com.xantygc.gastos.data.local.RoomSessionRepository
import com.xantygc.gastos.data.receipt.LocalReceipts
import com.xantygc.gastos.data.receipt.Receipts
import com.xantygc.gastos.domain.GroupRepository
import com.xantygc.gastos.domain.LedgerRepository
import com.xantygc.gastos.domain.RecurringGenerator
import com.xantygc.gastos.domain.RecurringRepository
import com.xantygc.gastos.domain.SessionRepository
import com.xantygc.gastos.ui.account.LoginChoice

/** Punto único donde se decide qué implementación usa cada repositorio. */
open class GastosApplication : Application() {
    private val database by lazy {
        Room.databaseBuilder<GastosDatabase>(this, "gastos.db")
            .setDriver(AndroidSQLiteDriver())
            .build()
    }

    /** Cuentas y grupos compartidos, o `null` si la app se ha compilado sin los datos de Firebase. */
    val cloud: Cloud? by lazy {
        firebase()?.let { (auth, firestore) ->
            Cloud(auth, firestore, RoomGroupRepository(database.groupDao()), database.syncDao(), googleClientId(), receipts)
        }
    }

    val groupRepository: GroupRepository by lazy { cloud?.groups ?: RoomGroupRepository(database.groupDao()) }
    val ledgerRepository: LedgerRepository by lazy { RoomLedgerRepository(groupRepository, database.ledgerDao()) }
    val recurringRepository: RecurringRepository by lazy { RoomRecurringRepository(database.recurringDao()) }
    val recurringGenerator by lazy { RecurringGenerator(recurringRepository, ledgerRepository) }
    val loginChoice by lazy { LoginChoice(getSharedPreferences("login", MODE_PRIVATE)) }
    val sessionRepository: SessionRepository by lazy { RoomSessionRepository(database.sessionDao()) }

    open val receipts: Receipts by lazy { LocalReceipts(this) }

    /** Las pruebas lo sustituyen por el emulador. */
    protected open fun firebase(): Pair<FirebaseAuth, FirebaseFirestore>? =
        if (FirebaseApp.getApps(this).isEmpty()) null else FirebaseAuth.getInstance() to FirebaseFirestore.getInstance()

    /** El recurso solo existe si en Firebase está activado el acceso con Google. */
    @SuppressLint("DiscouragedApi")
    private fun googleClientId(): String? =
        resources.getIdentifier("default_web_client_id", "string", packageName).takeIf { it != 0 }?.let(::getString)
}
