package com.xantygc.gastos.data.cloud

import android.util.Log
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreException.Code
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import com.xantygc.gastos.data.local.MovementKind
import com.xantygc.gastos.data.local.OutboxEntity
import com.xantygc.gastos.data.local.SyncDao
import com.xantygc.gastos.data.local.partEntities
import com.xantygc.gastos.data.local.toDomain
import com.xantygc.gastos.data.local.toEntity
import com.xantygc.gastos.domain.AccountRepository
import com.xantygc.gastos.domain.MemberId
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Mantiene iguales la base de datos de este móvil y Firestore mientras la app está abierta.
 *
 * La app siempre lee y escribe en local, haya o no conexión. Lo que se apunta queda en una bandeja de
 * salida hasta que el servidor lo acepta, aunque se cierre la app; enviarlo dos veces no lo duplica,
 * porque cada movimiento conserva su identificador. De lo que cambian los demás solo se pide lo
 * posterior al último cambio recibido, para no gastar la cuota gratuita de lecturas.
 */
class CloudSync(
    private val firestore: FirebaseFirestore,
    private val accounts: AccountRepository,
    private val dao: SyncDao,
) {
    /** No termina hasta que se cancela. */
    suspend fun run(): Nothing = accounts.account.collectLatest { account ->
        if (account == null || !account.verified) return@collectLatest
        dao.deleteSharedGroupsExcept(account.uid)
        coroutineScope {
            launch { receiveGroups(account.uid) }
            launch { receiveMovements(account.uid) }
            launch { send() }
        }
    }

    private suspend fun receiveGroups(uid: String) {
        firestore.collection(GROUPS).whereArrayContains("accountIds", uid).snapshots().collect { snapshot ->
            snapshot.documents.filterNot { it.metadata.hasPendingWrites() }.forEach { document ->
                attempt("leer el grupo ${document.id}") { dao.applyGroup(document, uid) }
            }
            if (!snapshot.metadata.isFromCache) {
                val present = snapshot.documents.mapTo(mutableSetOf()) { it.id }
                dao.sharedGroups().filter { it.groupId !in present }.forEach { removeIfExpelled(it.groupId) }
            }
        }
    }

    /** Que falte en una consulta no basta para borrar datos: se comprueba que de verdad no hay acceso. */
    private suspend fun removeIfExpelled(groupId: String) = attempt("comprobar el acceso a $groupId") {
        try {
            firestore.collection(GROUPS).document(groupId).get(Source.SERVER).await()
        } catch (e: FirebaseFirestoreException) {
            if (e.code == Code.PERMISSION_DENIED) dao.deleteGroup(groupId)
        }
    }

    private suspend fun receiveMovements(uid: String) =
        dao.sharedGroupIds(uid).distinctUntilChanged().collectLatest { ids ->
            coroutineScope {
                ids.forEach { groupId ->
                    MovementKind.entries.forEach { launch { receive(groupId, it) } }
                }
            }
        }

    private suspend fun receive(groupId: String, kind: MovementKind) {
        val shared = dao.sharedGroup(groupId) ?: return
        val cursor = when (kind) {
            MovementKind.EXPENSE -> shared.expensesCursor
            MovementKind.SETTLEMENT -> shared.settlementsCursor
            MovementKind.CHANGE -> shared.changesCursor
        }
        // Dos cambios casi simultáneos pueden llegar en otro orden: se repite el último minuto.
        val since = Timestamp(Date(maxOf(0, cursor - 60_000)))
        val changes = firestore.collection(GROUPS).document(groupId).collection(kind.collection)
            .whereGreaterThan(UPDATED_AT, since)
            .orderBy(UPDATED_AT)
        changes.snapshots().collect { snapshot ->
            snapshot.documentChanges.map { it.document }.filterNot { it.metadata.hasPendingWrites() }.forEach {
                attempt("leer ${it.reference.path}") { apply(kind, groupId, it) }
            }
        }
    }

    private suspend fun apply(kind: MovementKind, groupId: String, document: DocumentSnapshot) {
        val updatedAt = checkNotNull(document.getTimestamp(UPDATED_AT)).toDate().time
        when (kind) {
            MovementKind.EXPENSE -> document.toExpense().let {
                dao.applyExpense(it.toEntity(groupId), it.partEntities(), updatedAt)
            }
            MovementKind.SETTLEMENT -> dao.applySettlement(document.toSettlement().toEntity(groupId), updatedAt)
            MovementKind.CHANGE -> dao.applyChange(document.toExpenseChange().toEntity(groupId), updatedAt)
        }
    }

    private suspend fun send() = coroutineScope {
        // Lo que rechaza el servidor se queda en la bandeja, a la vista, y no se reintenta sin parar.
        val attempted = mutableSetOf<String>()
        dao.outbox().collect { pending ->
            pending.filter { attempted.add(it.token) }.forEach { launch { send(it) } }
        }
    }

    private suspend fun send(item: OutboxEntity) = attempt("enviar ${item.kind} ${item.movementId}") {
        val document = firestore.collection(GROUPS).document(item.groupId)
            .collection(item.kind.collection).document(item.movementId)
        val content = content(item) ?: return@attempt
        try {
            document.set(content).await()
            dao.markSent(item.kind, item.movementId, item.token)
        } catch (e: FirebaseFirestoreException) {
            if (e.code != Code.PERMISSION_DENIED) throw e
            restore(item, document)
        }
    }

    private suspend fun content(item: OutboxEntity): Map<String, Any?>? = when (item.kind) {
        MovementKind.EXPENSE -> {
            val me = dao.sharedGroup(item.groupId)?.let { MemberId(it.memberId) }
            me?.let { dao.expense(item.movementId)?.toDomain()?.toDocument(updatedBy = it) }
        }
        MovementKind.SETTLEMENT -> dao.settlement(item.movementId)?.toDomain()?.toDocument()
        MovementKind.CHANGE -> dao.change(item.movementId)?.toDomain()?.toDocument()
    }

    /**
     * El servidor no admite el cambio. Lo normal es que ya lo tuviera, por ejemplo un pago confirmado
     * justo antes de cerrarse la app: vale lo que diga el servidor.
     */
    private suspend fun restore(item: OutboxEntity, document: DocumentReference) {
        val current = document.get(Source.SERVER).await()
        if (current.exists() && dao.markSent(item.kind, item.movementId, item.token) > 0) {
            apply(item.kind, item.groupId, current)
        }
    }

    private val MovementKind.collection: String
        get() = when (this) {
            MovementKind.EXPENSE -> EXPENSES
            MovementKind.SETTLEMENT -> SETTLEMENTS
            MovementKind.CHANGE -> CHANGES
        }
}

/** Un dato ilegible o un permiso perdido no pueden parar la sincronización de lo demás. */
private suspend fun attempt(what: String, action: suspend () -> Unit) {
    try {
        action()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("CloudSync", "No se ha podido $what", e)
    }
}

/** Termina, sin fallar, si se pierde el permiso de lectura. Sin conexión sigue esperando. */
private fun Query.snapshots(): Flow<QuerySnapshot> = callbackFlow {
    val registration = addSnapshotListener { snapshot, error ->
        if (error != null) close(error) else if (snapshot != null) trySend(snapshot)
    }
    awaitClose { registration.remove() }
}.buffer(Channel.UNLIMITED).catch { Log.w("CloudSync", "Escucha interrumpida", it) }
