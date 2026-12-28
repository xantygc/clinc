package com.xantygc.gastos.data.cloud

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.memoryCacheSettings
import com.xantygc.gastos.data.local.SyncDao
import com.xantygc.gastos.data.receipt.Receipts
import com.xantygc.gastos.domain.AccountRepository
import com.xantygc.gastos.domain.GroupRepository

/** Todo lo que depende de Firebase. [googleClientId] es `null` si no se puede entrar con Google. */
class Cloud(
    auth: FirebaseAuth,
    firestore: FirebaseFirestore,
    localGroups: GroupRepository,
    dao: SyncDao,
    val googleClientId: String?,
    receipts: Receipts,
) {
    init {
        // Room ya guarda los datos y lo pendiente de enviar: una segunda copia en disco sobra.
        firestore.firestoreSettings = FirebaseFirestoreSettings.Builder(firestore.firestoreSettings)
            .setLocalCacheSettings(memoryCacheSettings {})
            .build()
    }

    val accounts: AccountRepository = FirebaseAccountRepository(auth, firestore, dao, receipts)
    val groups = CloudGroups(firestore, accounts, localGroups, dao)
    val sync = CloudSync(firestore, accounts, dao)
}
