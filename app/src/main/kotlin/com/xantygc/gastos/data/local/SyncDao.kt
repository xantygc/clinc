package com.xantygc.gastos.data.local

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow

/** Lo que necesita la sincronización: qué hay que enviar y cómo se guarda lo que llega. */
@Dao
interface SyncDao : GroupDao, LedgerDao {
    @Query("SELECT * FROM shared_groups")
    suspend fun sharedGroups(): List<SharedGroupEntity>

    @Query("SELECT groupId FROM shared_groups WHERE uid = :uid ORDER BY groupId")
    fun sharedGroupIds(uid: String): Flow<List<String>>

    @Query("SELECT * FROM shared_groups WHERE groupId = :groupId")
    suspend fun sharedGroup(groupId: String): SharedGroupEntity?

    @Upsert
    suspend fun upsert(shared: SharedGroupEntity)

    @Query("SELECT * FROM outbox")
    fun outbox(): Flow<List<OutboxEntity>>

    @Query("SELECT COUNT(*) FROM outbox WHERE groupId = :groupId")
    fun outboxSize(groupId: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM outbox WHERE kind != 'CHANGE'")
    fun unsentCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM outbox WHERE kind = :kind AND movementId = :movementId")
    suspend fun countUnsent(kind: MovementKind, movementId: String): Int

    @Query("DELETE FROM outbox WHERE kind = :kind AND movementId = :movementId AND token = :token")
    suspend fun markSent(kind: MovementKind, movementId: String, token: String): Int

    @Transaction
    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun expense(id: String): ExpenseWithParts?

    @Query("SELECT * FROM settlements WHERE id = :id")
    suspend fun settlement(id: String): SettlementEntity?

    @Query("SELECT * FROM expense_changes WHERE id = :id")
    suspend fun change(id: String): ExpenseChangeEntity?

    @Query(
        "INSERT OR REPLACE INTO outbox (kind, movementId, groupId, token) " +
            "SELECT 'EXPENSE', id, groupId, lower(hex(randomblob(16))) FROM expenses WHERE groupId = :groupId",
    )
    suspend fun enqueueExpenses(groupId: String)

    @Query(
        "INSERT OR REPLACE INTO outbox (kind, movementId, groupId, token) " +
            "SELECT 'SETTLEMENT', id, groupId, lower(hex(randomblob(16))) FROM settlements WHERE groupId = :groupId",
    )
    suspend fun enqueueSettlements(groupId: String)

    @Query(
        "INSERT OR REPLACE INTO outbox (kind, movementId, groupId, token) " +
            "SELECT 'CHANGE', id, groupId, lower(hex(randomblob(16))) FROM expense_changes WHERE groupId = :groupId",
    )
    suspend fun enqueueChanges(groupId: String)

    @Query("UPDATE shared_groups SET expensesCursor = MAX(expensesCursor, :cursor) WHERE groupId = :groupId")
    suspend fun advanceExpenses(groupId: String, cursor: Long)

    @Query("UPDATE shared_groups SET settlementsCursor = MAX(settlementsCursor, :cursor) WHERE groupId = :groupId")
    suspend fun advanceSettlements(groupId: String, cursor: Long)

    @Query("UPDATE shared_groups SET changesCursor = MAX(changesCursor, :cursor) WHERE groupId = :groupId")
    suspend fun advanceChanges(groupId: String, cursor: Long)

    @Query("SELECT id FROM expenses WHERE groupId IN (SELECT groupId FROM shared_groups)")
    suspend fun sharedExpenseIds(): List<String>

    @Query("DELETE FROM groups WHERE id = :groupId")
    suspend fun deleteGroup(groupId: String)

    /** Quita de este móvil los grupos compartidos de cualquier cuenta que no sea [uid]. */
    @Query("DELETE FROM groups WHERE id IN (SELECT groupId FROM shared_groups WHERE :uid IS NULL OR uid != :uid)")
    suspend fun deleteSharedGroupsExcept(uid: String?)

    /**
     * Guarda el grupo tal como está en la nube. La primera vez, los movimientos que ya hubiera en
     * este móvil quedan pendientes de enviar; si se corta a medias, se retoma con la siguiente lectura.
     */
    @Transaction
    suspend fun applyGroup(group: GroupEntity, members: List<MemberEntity>, shared: SharedGroupEntity) {
        val previous = sharedGroup(group.id)
        save(group, members)
        if (previous == null) {
            upsert(shared)
            enqueueExpenses(group.id)
            enqueueSettlements(group.id)
            enqueueChanges(group.id)
        } else {
            upsert(
                shared.copy(
                    expensesCursor = previous.expensesCursor,
                    settlementsCursor = previous.settlementsCursor,
                    changesCursor = previous.changesCursor,
                ),
            )
        }
    }

    /** Un cambio propio sin enviar gana al que llega: se enviará después y será la última versión. */
    @Transaction
    suspend fun applyExpense(expense: ExpenseEntity, parts: List<ExpensePartEntity>, cursor: Long) {
        if (sharedGroup(expense.groupId) == null) return
        if (countUnsent(MovementKind.EXPENSE, expense.id) == 0) save(expense, parts)
        advanceExpenses(expense.groupId, cursor)
    }

    @Transaction
    suspend fun applySettlement(settlement: SettlementEntity, cursor: Long) {
        if (sharedGroup(settlement.groupId) == null) return
        if (countUnsent(MovementKind.SETTLEMENT, settlement.id) == 0) upsert(settlement)
        advanceSettlements(settlement.groupId, cursor)
    }

    @Transaction
    suspend fun applyChange(change: ExpenseChangeEntity, cursor: Long) {
        if (sharedGroup(change.groupId) == null) return
        upsert(change)
        advanceChanges(change.groupId, cursor)
    }
}
