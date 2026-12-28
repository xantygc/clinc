package com.xantygc.gastos.data.cloud

import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.google.firebase.firestore.FirebaseFirestore
import com.xantygc.gastos.ana
import com.xantygc.gastos.data.local.GastosDatabase
import com.xantygc.gastos.data.local.RoomGroupRepository
import com.xantygc.gastos.data.local.RoomLedgerRepository
import com.xantygc.gastos.domain.ExpenseChange
import com.xantygc.gastos.domain.Group
import com.xantygc.gastos.domain.Invitation
import com.xantygc.gastos.domain.Ledger
import com.xantygc.gastos.domain.MemberId
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.robolectric.RuntimeEnvironment

/** Un móvil sin pantalla: su propia base de datos, su cuenta y la sincronización de verdad. */
class Phone(private val groupId: String) {
    val email = "${UUID.randomUUID()}@example.com"
    private val context = RuntimeEnvironment.getApplication()
    private val database = Room.inMemoryDatabaseBuilder<GastosDatabase>(context)
        .setDriver(AndroidSQLiteDriver())
        .build()
    val groups = RoomGroupRepository(database.groupDao())
    val ledgers = RoomLedgerRepository(groups, database.ledgerDao())
    private val firebase = Emulator.firebase(context)
    private val firestore: FirebaseFirestore = firebase.second
    val cloud = Cloud(firebase.first, firestore, groups, database.syncDao(), googleClientId = null, receipts = NoReceipts)
    private val scope = CoroutineScope(Dispatchers.Default)
    private var sync: Job? = null

    suspend fun signUpAndStart() {
        cloud.accounts.signUp(email, PASSWORD)
        assertEquals(false, cloud.accounts.account.value?.verified)
        Emulator.verifyEmail(email)
        cloud.accounts.refresh()
        assertEquals(true, cloud.accounts.account.value?.verified)
        start()
    }

    fun start() {
        sync = scope.launch { cloud.sync.run() }
    }

    suspend fun deleteAccount(password: String = PASSWORD) =
        cloud.accounts.delete(com.xantygc.gastos.domain.Reauthentication.Password(password), "Antiguo miembro")

    suspend fun stop() = sync!!.cancelAndJoin()

    suspend fun invite(member: MemberId): Invitation = cloud.groups.invite(group()!!, ana, member)

    suspend fun join(invitation: Invitation) = cloud.groups.join(invitation)

    suspend fun group(): Group? = groups.groups.first().find { it.id == groupId }

    suspend fun awaitGroup(condition: (Group?) -> Boolean): Group? =
        groups.groups.await("grupo", { list -> list.find { it.id == groupId } }, condition)

    suspend fun ledger(): Ledger = ledgers.ledger(groupId).first()

    suspend fun awaitHistory(condition: (List<ExpenseChange>) -> Boolean): List<ExpenseChange> =
        ledgers.history(groupId).await("historial", { it }, condition)

    suspend fun awaitLedger(condition: (Ledger) -> Boolean): Ledger =
        ledgers.ledger(groupId).await("movimientos", { it }, condition)

    fun close() {
        runBlocking { sync?.cancelAndJoin() }
        firestore.terminate()
        database.close()
    }

    private suspend fun <T, R> Flow<T>.await(what: String, select: (T) -> R, condition: (R) -> Boolean): R {
        var last: R? = null
        return try {
            withTimeout(15.seconds) { select(first { value -> select(value).also { last = it }.let(condition) }) }
        } catch (e: Exception) {
            throw AssertionError("No llega lo esperado en $what. Último valor: $last", e)
        }
    }

    companion object {
        const val PASSWORD = "contraseña-larga"
    }
}

/** Móviles de prueba sin fotos. */
object NoReceipts : com.xantygc.gastos.data.receipt.Receipts {
    override suspend fun import(photo: android.net.Uri): java.io.File? = null
    override suspend fun read(photo: java.io.File) = emptyList<com.xantygc.gastos.domain.TextLine>()
    override fun find(expenseId: String): java.io.File? = null
    override suspend fun attach(expenseId: String, photo: java.io.File?) = Unit
}
