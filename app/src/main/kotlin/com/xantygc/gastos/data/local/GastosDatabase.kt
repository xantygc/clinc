package com.xantygc.gastos.data.local

import androidx.room3.AutoMigration
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.Transaction
import androidx.room3.Upsert
import java.util.UUID
import kotlinx.coroutines.flow.Flow

@Database(
    entities = [
        GroupEntity::class,
        MemberEntity::class,
        ExpenseEntity::class,
        ExpensePartEntity::class,
        SettlementEntity::class,
        SelectionEntity::class,
        IdentityEntity::class,
        SharedGroupEntity::class,
        OutboxEntity::class,
        ExpenseChangeEntity::class,
        RecurringEntity::class,
        RecurringPartEntity::class,
    ],
    version = 4,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
)
abstract class GastosDatabase : RoomDatabase() {
    abstract fun groupDao(): GroupDao
    abstract fun ledgerDao(): LedgerDao
    abstract fun sessionDao(): SessionDao
    abstract fun syncDao(): SyncDao
    abstract fun recurringDao(): RecurringDao
}

@Dao
interface GroupDao {
    @Transaction
    @Query("SELECT * FROM groups ORDER BY name COLLATE NOCASE, id")
    fun groups(): Flow<List<GroupWithMembers>>

    @Upsert
    suspend fun upsert(group: GroupEntity)

    @Query("DELETE FROM members WHERE groupId = :groupId")
    suspend fun deleteMembers(groupId: String)

    @Upsert
    suspend fun upsertMembers(members: List<MemberEntity>)

    @Transaction
    suspend fun save(group: GroupEntity, members: List<MemberEntity>) {
        upsert(group)
        deleteMembers(group.id)
        upsertMembers(members)
    }
}

@Dao
interface LedgerDao {
    @Transaction
    @Query("SELECT * FROM expenses WHERE groupId = :groupId ORDER BY date DESC, createdAt DESC, id")
    fun expenses(groupId: String): Flow<List<ExpenseWithParts>>

    @Query("SELECT * FROM settlements WHERE groupId = :groupId ORDER BY date DESC, id")
    fun settlements(groupId: String): Flow<List<SettlementEntity>>

    @Upsert
    suspend fun upsert(expense: ExpenseEntity)

    @Query("DELETE FROM expense_parts WHERE expenseId = :expenseId")
    suspend fun deleteParts(expenseId: String)

    @Upsert
    suspend fun upsertParts(parts: List<ExpensePartEntity>)

    /** El importe y el reparto se guardan juntos: nunca se ve uno sin el otro. */
    @Transaction
    suspend fun save(expense: ExpenseEntity, parts: List<ExpensePartEntity>) {
        upsert(expense)
        deleteParts(expense.id)
        upsertParts(parts)
    }

    @Upsert
    suspend fun upsert(settlement: SettlementEntity)

    @Query("SELECT * FROM expense_changes WHERE groupId = :groupId ORDER BY at DESC, id")
    fun changes(groupId: String): Flow<List<ExpenseChangeEntity>>

    @Upsert
    suspend fun upsert(change: ExpenseChangeEntity)

    /** Gastos y pagos sin enviar. Las anotaciones del historial no se cuentan: van con su gasto. */
    @Query("SELECT movementId FROM outbox WHERE groupId = :groupId AND kind != 'CHANGE'")
    fun unsent(groupId: String): Flow<List<String>>

    /** Apunta el movimiento como pendiente de enviar, solo si el grupo es compartido. */
    @Query(
        "INSERT OR REPLACE INTO outbox (kind, movementId, groupId, token) " +
            "SELECT :kind, :movementId, groupId, :token FROM shared_groups WHERE groupId = :groupId",
    )
    suspend fun enqueue(kind: MovementKind, movementId: String, groupId: String, token: String)

    @Transaction
    suspend fun saveAndEnqueue(expense: ExpenseEntity, parts: List<ExpensePartEntity>, change: ExpenseChangeEntity?) {
        save(expense, parts)
        enqueue(MovementKind.EXPENSE, expense.id, expense.groupId, newToken())
        if (change != null) {
            upsert(change)
            enqueue(MovementKind.CHANGE, change.id, expense.groupId, newToken())
        }
    }

    @Transaction
    suspend fun saveAndEnqueue(settlement: SettlementEntity) {
        upsert(settlement)
        enqueue(MovementKind.SETTLEMENT, settlement.id, settlement.groupId, newToken())
    }
}

private fun newToken() = UUID.randomUUID().toString()

@Dao
interface SessionDao {
    @Query("SELECT * FROM selection LIMIT 1")
    fun selection(): Flow<SelectionEntity?>

    @Query("SELECT * FROM identities")
    fun identities(): Flow<List<IdentityEntity>>

    @Upsert
    suspend fun upsert(selection: SelectionEntity)

    @Upsert
    suspend fun upsert(identity: IdentityEntity)
}

@Dao
interface RecurringDao {
    @Transaction
    @Query("SELECT * FROM recurring_expenses WHERE groupId = :groupId ORDER BY firstDate, id")
    fun recurring(groupId: String): Flow<List<RecurringWithParts>>

    @Upsert
    suspend fun upsert(recurring: RecurringEntity)

    @Query("DELETE FROM recurring_parts WHERE recurringId = :recurringId")
    suspend fun deleteParts(recurringId: String)

    @Upsert
    suspend fun upsertParts(parts: List<RecurringPartEntity>)

    @Transaction
    suspend fun save(recurring: RecurringEntity, parts: List<RecurringPartEntity>) {
        upsert(recurring)
        deleteParts(recurring.id)
        upsertParts(parts)
    }

    @Query("DELETE FROM recurring_expenses WHERE id = :recurringId")
    suspend fun delete(recurringId: String)
}
