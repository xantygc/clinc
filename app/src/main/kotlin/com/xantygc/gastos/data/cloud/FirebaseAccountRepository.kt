package com.xantygc.gastos.data.cloud

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.xantygc.gastos.data.local.SyncDao
import com.xantygc.gastos.domain.Account
import com.xantygc.gastos.domain.AccountRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

class FirebaseAccountRepository(private val auth: FirebaseAuth, private val dao: SyncDao) : AccountRepository {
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

    override suspend fun signOut() {
        auth.signOut()
        update()
        dao.deleteSharedGroupsExcept(uid = null)
    }

    private fun update() {
        mutableAccount.value = auth.currentUser?.toAccount()
    }

    private fun FirebaseUser.toAccount() = Account(uid, email.orEmpty(), isEmailVerified)
}
