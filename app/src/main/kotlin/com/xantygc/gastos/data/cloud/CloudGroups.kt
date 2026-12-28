package com.xantygc.gastos.data.cloud

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.Transaction
import com.xantygc.gastos.data.local.SharedGroupEntity
import com.xantygc.gastos.data.local.SyncDao
import com.xantygc.gastos.data.local.memberEntities
import com.xantygc.gastos.data.local.toEntity
import com.xantygc.gastos.domain.AccountRepository
import com.xantygc.gastos.domain.CloudError
import com.xantygc.gastos.domain.CloudException
import com.xantygc.gastos.domain.Group
import com.xantygc.gastos.domain.GroupRepository
import com.xantygc.gastos.domain.Invitation
import com.xantygc.gastos.domain.MemberId
import com.xantygc.gastos.domain.SharingRepository
import java.security.SecureRandom
import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Grupos de este móvil y grupos compartidos. Los cambios en un grupo compartido necesitan conexión:
 * se hacen en una transacción, para que dos personas no se pisen la lista de miembros.
 */
class CloudGroups(
    private val firestore: FirebaseFirestore,
    private val accounts: AccountRepository,
    private val local: GroupRepository,
    private val dao: SyncDao,
    private val clock: Clock = Clock.systemUTC(),
) : GroupRepository, SharingRepository {
    override val groups: Flow<List<Group>> = local.groups

    override val unsentCount: Flow<Int> = dao.outbox().map { it.size }

    override suspend fun save(group: Group, original: Group?) {
        if (group.sharing == null) return local.save(group)
        requireNotNull(original) { "Un grupo compartido solo se puede editar" }
        cloudCall {
            firestore.runTransaction { it.update(original, group) }.await()
            download(group.id)
        }
    }

    override suspend fun invite(group: Group, me: MemberId, member: MemberId): Invitation {
        if (group.sharing == null) share(group, me)
        // Quien entra tiene que encontrar ya todos los movimientos, y las reglas no dejan subir los
        // que apuntaron otros cuando hay más de una cuenta.
        cloudCall { dao.unsent(group.id).first { it.isEmpty() } }
        // Mientras tanto el grupo ha podido cambiar en otro móvil.
        val current = groups.first().first { it.id == group.id }
        val invitation = Invitation(
            code = newCode(),
            groupId = group.id,
            groupName = current.name,
            memberId = member,
            memberName = current.nameOf(member),
            inviterName = current.nameOf(me),
            expiresAt = clock.instant() + VALIDITY,
        )
        cloudCall {
            val invite = firestore.collection(INVITES).document(invitation.code)
            // En una transacción, para que sin conexión falle en vez de quedarse esperando.
            firestore.runTransaction { it.set(invite, invitation.toDocument()) }.await()
        }
        return invitation
    }

    private suspend fun share(group: Group, me: MemberId) = cloudCall {
        val document = group.toDocument(uid(), me)
        firestore.runTransaction { it.set(groupDocument(group.id), document) }.await()
        download(group.id)
    }

    override suspend fun findInvitation(code: String): Invitation {
        if (!code.matches(codeFormat)) throw CloudException(CloudError.INVITATION_NOT_FOUND)
        val document = cloudCall { firestore.collection(INVITES).document(code).get(Source.SERVER).await() }
        if (!document.exists()) throw CloudException(CloudError.INVITATION_NOT_FOUND)
        val invitation = document.toInvitation()
        when {
            dao.sharedGroup(invitation.groupId) != null -> throw CloudException(CloudError.ALREADY_MEMBER)
            invitation.expiresAt <= clock.instant() -> throw CloudException(CloudError.INVITATION_EXPIRED)
        }
        return invitation
    }

    override suspend fun join(invitation: Invitation) {
        val uid = uid()
        try {
            cloudCall {
                // Quien se une aún no puede leer el grupo, así que escribe sin leer antes.
                firestore.runTransaction {
                    it.update(
                        groupDocument(invitation.groupId),
                        FieldPath.of("accounts", uid), invitation.memberId.value,
                        "accountIds", FieldValue.arrayUnion(uid),
                        "joinedWith", invitation.code,
                    )
                }.await()
            }
        } catch (e: CloudException) {
            // La invitación existía al buscarla: si ya no vale, ha caducado o la ha usado otra cuenta.
            throw if (e.error == CloudError.NOT_ALLOWED) CloudException(CloudError.INVITATION_EXPIRED, e) else e
        }
        cloudCall { download(invitation.groupId) }
        // Ya no sirve de nada. Si no se llega a borrar, las reglas tampoco dejan reutilizarla.
        firestore.collection(INVITES).document(invitation.code).delete()
    }

    override suspend fun leave(groupId: String) {
        val uid = uid()
        cloudCall {
            firestore.runTransaction { transaction ->
                val document = groupDocument(groupId)
                val group = transaction.get(document).toGroup(uid)
                val me = checkNotNull(group.sharing).me
                val changes = mutableMapOf<FieldPath, Any?>(
                    FieldPath.of("accounts", uid) to FieldValue.delete(),
                    FieldPath.of("accountIds") to FieldValue.arrayRemove(uid),
                    FieldPath.of("members", me.value, "active") to false,
                )
                // Un reparto por porcentajes sin quien se va ya no sumaría 100 %.
                group.members.forEach { changes[FieldPath.of("members", it.id.value, "basisPoints")] = null }
                transaction.update(document, changes)
            }.await()
        }
        dao.deleteGroup(groupId)
    }

    /** Escribe solo lo que ha cambiado respecto a [original], para conservar lo que hayan cambiado otros. */
    private fun Transaction.update(original: Group, group: Group) {
        val document = groupDocument(group.id)
        val accounts = get(document).accounts()
        val changes = mutableMapOf<FieldPath, Any?>()
        if (group.name != original.name) changes[FieldPath.of("name")] = group.name
        if (group.maxMembers != original.maxMembers) changes[FieldPath.of("maxMembers")] = group.maxMembers

        val before = original.memberDocuments()
        group.memberDocuments().forEach { (id, member) ->
            if (member != before[id]) changes[FieldPath.of("members", id)] = member
        }
        val gone = group.members.filterNot { it.active }.map { it.id.value }
        val removed = accounts.filterValues { it in gone }.keys
        removed.forEach { changes[FieldPath.of("accounts", it)] = FieldValue.delete() }
        if (removed.isNotEmpty()) changes[FieldPath.of("accountIds")] = FieldValue.arrayRemove(*removed.toTypedArray())

        if (changes.isNotEmpty()) update(document, changes)
    }

    private suspend fun download(groupId: String) {
        val uid = uid()
        dao.applyGroup(groupDocument(groupId).get(Source.SERVER).await(), uid)
    }

    private fun groupDocument(id: String) = firestore.collection(GROUPS).document(id)

    private fun uid() = accounts.account.value?.uid ?: throw CloudException(CloudError.NOT_ALLOWED)

    private fun Group.nameOf(id: MemberId) = members.first { it.id == id }.name

    private fun newCode() = (1..CODE_LENGTH).map { CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)] }.joinToString("")

    private companion object {
        val VALIDITY: Duration = Duration.ofDays(7)

        /** Sin I, O, 0 ni 1, que se confunden al dictarlos. Con 8 letras hay un billón de códigos. */
        const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        const val CODE_LENGTH = 8
        val codeFormat = Regex("[$CODE_ALPHABET]{$CODE_LENGTH}")
        val random = SecureRandom()
    }
}

/** Varios campos a la vez, con rutas que pueden llevar identificadores con guiones. */
private fun Transaction.update(document: DocumentReference, changes: Map<FieldPath, Any?>) {
    val (first, rest) = changes.entries.toList().let { it.first() to it.drop(1) }
    update(document, first.key, first.value, *rest.flatMap { listOf(it.key, it.value) }.toTypedArray())
}

internal suspend fun SyncDao.applyGroup(document: DocumentSnapshot, uid: String) {
    val group = document.toGroup(uid)
    val sharing = checkNotNull(group.sharing)
    applyGroup(
        group.toEntity(),
        group.memberEntities(),
        SharedGroupEntity(group.id, uid, sharing.me.value, sharing.canRemoveAccounts),
    )
}
