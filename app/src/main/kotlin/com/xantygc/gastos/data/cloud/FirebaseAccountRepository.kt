package com.xantygc.gastos.data.cloud

import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.xantygc.gastos.data.local.SyncDao
import com.xantygc.gastos.data.receipt.Receipts
import com.xantygc.gastos.domain.Account
import com.xantygc.gastos.domain.AccountRepository
import com.xantygc.gastos.domain.CloudError
import com.xantygc.gastos.domain.CloudException
import com.xantygc.gastos.domain.Reauthentication
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

class FirebaseAccountRepository(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val dao: SyncDao,
    private val receipts: Receipts,
) : AccountRepository {
    private val mutableAccount = MutableStateFlow(auth.currentUser?.toAccount())
    override val account: StateFlow<Account?> = mutableAccount.asStateFlow()

    init {
        auth.addAuthStateListener { mutableAccount.value = it.currentUser?.toAccount() }
    }

    override suspend fun signIn(email: String, password: String) = cloudCall {
        auth.signInWithEmailAndPassword(email, password).await()
        update()
    }

    override suspend fun signUp(email: String, password: String) = cloudCall {
        auth.setLanguageCode("es")
        auth.createUserWithEmailAndPassword(email, password).await()
        update()
        sendVerification()
    }

    override suspend fun signInWithGoogle(idToken: String) = cloudCall {
        auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
        update()
    }

    override suspend fun sendVerification() = cloudCall {
        auth.setLanguageCode("es")
        auth.currentUser?.sendEmailVerification()?.await()
        Unit
    }

    override suspend fun sendPasswordReset(email: String) = cloudCall {
        auth.setLanguageCode("es")
        auth.sendPasswordResetEmail(email).await()
        Unit
    }

    override suspend fun refresh() = cloudCall {
        auth.currentUser?.reload()?.await()
        // Las reglas miran el token, que no se entera de la verificación hasta que se renueva.
        auth.currentUser?.takeIf { it.isEmailVerified }?.getIdToken(true)?.await()
        update()
    }

    override suspend fun delete(proof: Reauthentication, formerMemberName: String) {
        val user = auth.currentUser ?: throw CloudException(CloudError.NOT_ALLOWED)
        cloudCall {
            // Primero se comprueba que es quien dice ser; después, grupo a grupo y, por último, la cuenta.
            user.reauthenticate(proof.toCredential(user)).await()
            dao.sharedGroups().filter { it.uid == user.uid }.forEach { leaveForGood(it.groupId, user.uid, formerMemberName) }
            user.delete().await()
        }
        // Lo que se queda en este móvil son datos de grupos que la cuenta ya no puede ver.
        dao.sharedExpenseIds().forEach { receipts.attach(it, null) }
        dao.deleteSharedGroupsExcept(uid = null)
        update()
    }

    /** Ya está fuera (por ejemplo, de un intento anterior que se cortó): no hay nada más que hacer. */
    private suspend fun leaveForGood(groupId: String, uid: String, formerName: String) {
        // Lo que aún no se ha enviado se da unos segundos para llegar; si no llega, no impide borrar la cuenta.
        withTimeoutOrNull(OUTBOX_WAIT) { dao.outboxSize(groupId).first { it == 0 } }
        val group = firestore.collection(GROUPS).document(groupId)
        try {
            val others = firestore.runTransaction { transaction ->
                val document = transaction.get(group)
                val me = document.accounts().getValue(uid)
                val accounts = document.accounts().keys - uid
                if (accounts.isNotEmpty()) {
                    val members = document.get("members") as Map<*, *>
                    val changes = mutableMapOf<FieldPath, Any?>(
                        FieldPath.of("accounts", uid) to FieldValue.delete(),
                        FieldPath.of("accountIds") to FieldValue.arrayRemove(uid),
                        FieldPath.of("members", me, "active") to false,
                        FieldPath.of("members", me, "name") to formerName,
                    )
                    // Un reparto por porcentajes sin quien se va ya no sumaría 100 %.
                    members.keys.forEach { changes[FieldPath.of("members", it as String, "basisPoints")] = null }
                    transaction.update(group, changes)
                }
                accounts.isNotEmpty()
            }.await()
            if (!others) deleteGroup(group)
        } catch (e: FirebaseFirestoreException) {
            if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
        } catch (_: NoSuchElementException) {
            // Su cuenta ya no figura en el grupo.
        }
    }

    /** Sin Cloud Functions, borrar un grupo es borrar uno a uno sus documentos desde la app. */
    private suspend fun deleteGroup(group: DocumentReference) {
        listOf(EXPENSES, SETTLEMENTS, CHANGES).forEach { name ->
            group.collection(name).get().await().documents.chunked(BATCH).forEach { chunk ->
                firestore.batch().apply { chunk.forEach { delete(it.reference) } }.commit().await()
            }
        }
        group.delete().await()
    }

    override suspend fun signOut() {
        auth.signOut()
        update()
        dao.deleteSharedGroupsExcept(uid = null)
    }

    private fun update() {
        mutableAccount.value = auth.currentUser?.toAccount()
    }

    private fun Reauthentication.toCredential(user: FirebaseUser): AuthCredential = when (this) {
        is Reauthentication.Password -> EmailAuthProvider.getCredential(user.email.orEmpty(), password)
        is Reauthentication.Google -> GoogleAuthProvider.getCredential(idToken, null)
    }

    private fun FirebaseUser.toAccount() = Account(
        uid, email.orEmpty(), isEmailVerified,
        usesGoogle = providerData.none { it.providerId == EmailAuthProvider.PROVIDER_ID },
    )

    private companion object {
        val OUTBOX_WAIT = 8.seconds
        const val BATCH = 400
    }
}
