package com.tripsplit.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.tripsplit.app.domain.TripStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface TripDao {

    @Query("SELECT * FROM trips ORDER BY createdAt DESC")
    fun observeAllTrips(): Flow<List<TripEntity>>

    @Query("SELECT * FROM trips WHERE id = :tripId")
    fun observeTrip(tripId: Long): Flow<TripEntity?>

    @Query("SELECT * FROM members WHERE tripId = :tripId ORDER BY isPrimaryUser DESC, id ASC")
    fun observeMembers(tripId: Long): Flow<List<MemberEntity>>

    @Query("SELECT * FROM pools WHERE tripId = :tripId ORDER BY id ASC")
    fun observePools(tripId: Long): Flow<List<PoolEntity>>

    @Query("SELECT * FROM pool_topups WHERE tripId = :tripId ORDER BY createdAt DESC")
    fun observeTopUps(tripId: Long): Flow<List<PoolTopUpEntity>>

    @Query("SELECT * FROM expenses WHERE tripId = :tripId ORDER BY occurredAt DESC, id DESC")
    fun observeExpenses(tripId: Long): Flow<List<ExpenseEntity>>

    @Query(
        """
        SELECT es.* FROM expense_splits es
        INNER JOIN expenses e ON es.expenseId = e.id
        WHERE e.tripId = :tripId
        """
    )
    fun observeSplitsForTrip(tripId: Long): Flow<List<ExpenseSplitEntity>>

    @Query("SELECT * FROM settlement_records WHERE tripId = :tripId")
    fun observeSettlementRecords(tripId: Long): Flow<List<SettlementRecordEntity>>

    @Query("SELECT * FROM personal_adjustments WHERE tripId = :tripId ORDER BY createdAt DESC")
    fun observePersonalAdjustments(tripId: Long): Flow<List<PersonalAdjustmentEntity>>

    @Insert
    suspend fun insertTrip(trip: TripEntity): Long

    @Insert
    suspend fun insertMember(member: MemberEntity): Long

    @Insert
    suspend fun insertPool(pool: PoolEntity): Long

    @Insert
    suspend fun insertTopUp(topUp: PoolTopUpEntity): Long

    @Insert
    suspend fun insertPersonalAdjustment(adjustment: PersonalAdjustmentEntity): Long

    @Query("DELETE FROM personal_adjustments WHERE id = :adjustmentId")
    suspend fun deletePersonalAdjustment(adjustmentId: Long)

    @Insert
    suspend fun insertExpense(expense: ExpenseEntity): Long

    @Insert
    suspend fun insertSplits(splits: List<ExpenseSplitEntity>)

    @Update
    suspend fun updateExpense(expense: ExpenseEntity)

    @Query("DELETE FROM expense_splits WHERE expenseId = :expenseId")
    suspend fun deleteSplitsForExpense(expenseId: Long)

    @Query("DELETE FROM expenses WHERE id = :expenseId")
    suspend fun deleteExpense(expenseId: Long)

    @Query("DELETE FROM pool_topups WHERE id = :topUpId")
    suspend fun deleteTopUp(topUpId: Long)

    @Query("DELETE FROM trips WHERE id = :tripId")
    suspend fun deleteTrip(tripId: Long)

    @Query("UPDATE members SET upiId = :upiId WHERE id = :memberId")
    suspend fun updateMemberUpi(memberId: Long, upiId: String)

    @Query("UPDATE trips SET status = :status, endedAt = :endedAt WHERE id = :tripId")
    suspend fun updateTripStatus(tripId: Long, status: TripStatus, endedAt: Long?)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettlementRecord(record: SettlementRecordEntity)

    @Query("DELETE FROM settlement_records WHERE tripId = :tripId AND transferKey = :transferKey")
    suspend fun deleteSettlementRecord(tripId: Long, transferKey: String)

    @Transaction
    suspend fun insertExpenseWithSplits(
        expense: ExpenseEntity,
        splits: List<ExpenseSplitEntity>
    ): Long {
        val expenseId = insertExpense(expense)
        val boundSplits = splits.map { it.copy(expenseId = expenseId) }
        insertSplits(boundSplits)
        return expenseId
    }

    @Transaction
    suspend fun updateExpenseWithSplits(
        expense: ExpenseEntity,
        splits: List<ExpenseSplitEntity>
    ) {
        updateExpense(expense)
        deleteSplitsForExpense(expense.id)
        insertSplits(splits.map { it.copy(expenseId = expense.id) })
    }
}
