package com.xantygc.gastos.data.local

import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.Transaction
import androidx.room3.Upsert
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
    ],
    version = 1,
)
abstract class GastosDatabase : RoomDatabase() {
    abstract fun groupDao(): GroupDao
    abstract fun ledgerDao(): LedgerDao
    abstract fun sessionDao(): SessionDao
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
    suspend fun upsert(members: List<MemberEntity>)

    @Transaction
    suspend fun save(group: GroupEntity, members: List<MemberEntity>) {
        upsert(group)
        deleteMembers(group.id)
        upsert(members)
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
    suspend fun upsert(parts: List<ExpensePartEntity>)

    /** El importe y el reparto se guardan juntos: nunca se ve uno sin el otro. */
    @Transaction
    suspend fun save(expense: ExpenseEntity, parts: List<ExpensePartEntity>) {
        upsert(expense)
        deleteParts(expense.id)
        upsert(parts)
    }

    @Upsert
    suspend fun upsert(settlement: SettlementEntity)
}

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
