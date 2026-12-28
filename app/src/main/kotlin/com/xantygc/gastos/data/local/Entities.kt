package com.xantygc.gastos.data.local

import androidx.room3.ColumnInfo
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import androidx.room3.Relation

// Las fechas se guardan en ISO-8601 (texto), los instantes en milisegundos y los importes en céntimos.

@Entity(tableName = "groups")
data class GroupEntity(@PrimaryKey val id: String, val name: String, val maxMembers: Int)

@Entity(
    tableName = "members",
    primaryKeys = ["groupId", "id"],
    foreignKeys = [
        ForeignKey(GroupEntity::class, parentColumns = ["id"], childColumns = ["groupId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class MemberEntity(
    val groupId: String,
    val id: String,
    val position: Int,
    val name: String,
    val active: Boolean,
    @ColumnInfo(defaultValue = "0") val hasAccount: Boolean,
    /** Parte del reparto por defecto, en centésimas de punto. Nulo en todos si es a partes iguales. */
    val defaultBasisPoints: Int?,
)

data class GroupWithMembers(
    @Embedded val group: GroupEntity,
    @Relation(parentColumns = ["id"], entityColumns = ["groupId"]) val members: List<MemberEntity>,
    @Relation(parentColumns = ["id"], entityColumns = ["groupId"]) val shared: SharedGroupEntity?,
)

enum class SplitType { EQUAL, PERCENT, EXACT }

@Entity(
    tableName = "expenses",
    foreignKeys = [
        ForeignKey(GroupEntity::class, parentColumns = ["id"], childColumns = ["groupId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("groupId")],
)
data class ExpenseEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    val description: String,
    val note: String,
    val category: String,
    val date: String,
    val totalCents: Long,
    val splitType: SplitType,
    val createdBy: String,
    val createdAt: Long,
    val deletedAt: Long?,
)

/** Lo que pone cada persona en un gasto. Un valor nulo significa que no aparece en esa parte. */
@Entity(
    tableName = "expense_parts",
    primaryKeys = ["expenseId", "memberId"],
    foreignKeys = [
        ForeignKey(ExpenseEntity::class, parentColumns = ["id"], childColumns = ["expenseId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class ExpensePartEntity(
    val expenseId: String,
    val memberId: String,
    val paidCents: Long?,
    val shareCents: Long?,
    /** Según [ExpenseEntity.splitType]: 1 si participa, centésimas de punto o céntimos. */
    val ruleValue: Long?,
)

data class ExpenseWithParts(
    @Embedded val expense: ExpenseEntity,
    @Relation(parentColumns = ["id"], entityColumns = ["expenseId"]) val parts: List<ExpensePartEntity>,
)

enum class SettlementStatus { PENDING, CONFIRMED, REJECTED }

@Entity(
    tableName = "settlements",
    foreignKeys = [
        ForeignKey(GroupEntity::class, parentColumns = ["id"], childColumns = ["groupId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("groupId")],
)
data class SettlementEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    @ColumnInfo(name = "fromMember") val from: String,
    @ColumnInfo(name = "toMember") val to: String,
    val amountCents: Long,
    val date: String,
    val registeredBy: String,
    val status: SettlementStatus,
    val resolvedBy: String?,
    val resolvedAt: Long?,
    val rejectionReason: String?,
)

/** Fila única con el grupo que se está viendo en este móvil. */
@Entity(tableName = "selection")
data class SelectionEntity(@PrimaryKey val id: Int = 0, val groupId: String)

/** Quién usa este móvil en cada grupo. */
@Entity(tableName = "identities")
data class IdentityEntity(@PrimaryKey val groupId: String, val memberId: String)

/**
 * Grupo que está también en la nube. Los cursores son la fecha de servidor (en milisegundos) del
 * último cambio recibido: al reconectar solo se pide lo posterior.
 */
@Entity(
    tableName = "shared_groups",
    foreignKeys = [
        ForeignKey(GroupEntity::class, parentColumns = ["id"], childColumns = ["groupId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class SharedGroupEntity(
    @PrimaryKey val groupId: String,
    /** Cuenta a través de la que se ve el grupo. */
    val uid: String,
    /** Persona del grupo vinculada a esa cuenta. */
    val memberId: String,
    val canRemoveAccounts: Boolean,
    val expensesCursor: Long = 0,
    val settlementsCursor: Long = 0,
    @ColumnInfo(defaultValue = "0") val changesCursor: Long = 0,
)

enum class MovementKind { EXPENSE, SETTLEMENT, CHANGE }

/** Movimiento o anotación del historial pendiente de enviar. [token] cambia en cada edición, para no dar por enviada una posterior. */
@Entity(
    tableName = "outbox",
    primaryKeys = ["kind", "movementId"],
    foreignKeys = [
        ForeignKey(GroupEntity::class, parentColumns = ["id"], childColumns = ["groupId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("groupId")],
)
data class OutboxEntity(val kind: MovementKind, val movementId: String, val groupId: String, val token: String)

/** Anotación del historial. [fields] es una lista JSON, porque solo se lee entera. */
@Entity(
    tableName = "expense_changes",
    foreignKeys = [
        ForeignKey(GroupEntity::class, parentColumns = ["id"], childColumns = ["groupId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("groupId")],
)
data class ExpenseChangeEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    val expenseId: String,
    val memberId: String,
    val at: Long,
    val action: String,
    val fields: String,
)

/** Gasto que se repite, solo en este móvil. Los gastos que genera son normales y sí viajan a los demás. */
@Entity(
    tableName = "recurring_expenses",
    foreignKeys = [
        ForeignKey(GroupEntity::class, parentColumns = ["id"], childColumns = ["groupId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("groupId")],
)
data class RecurringEntity(
    @PrimaryKey val id: String,
    val groupId: String,
    val description: String,
    val note: String,
    val category: String,
    val repeat: String,
    val firstDate: String,
    val totalCents: Long,
    val splitType: SplitType,
    val createdBy: String,
)

/** Igual que [ExpensePartEntity], para la plantilla. */
@Entity(
    tableName = "recurring_parts",
    primaryKeys = ["recurringId", "memberId"],
    foreignKeys = [
        ForeignKey(RecurringEntity::class, parentColumns = ["id"], childColumns = ["recurringId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class RecurringPartEntity(
    val recurringId: String,
    val memberId: String,
    val paidCents: Long?,
    val shareCents: Long?,
    val ruleValue: Long?,
)

data class RecurringWithParts(
    @Embedded val recurring: RecurringEntity,
    @Relation(parentColumns = ["id"], entityColumns = ["recurringId"]) val parts: List<RecurringPartEntity>,
)
