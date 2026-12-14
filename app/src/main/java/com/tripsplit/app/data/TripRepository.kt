package com.tripsplit.app.data

import androidx.room.withTransaction
import com.tripsplit.app.domain.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

data class MemberDraft(
    val name: String,
    val upiId: String = "",
    val isPrimaryUser: Boolean = false,
    val initialOnlineContributionPaise: Long = 0L,
    val initialCashContributionPaise: Long = 0L
)

@OptIn(ExperimentalCoroutinesApi::class)
class TripRepository(
    private val db: AppDatabase,
    private val dao: TripDao,
    private val receiptStorage: ReceiptStorage
) {

    fun observeAllTrips(): Flow<List<TripModel>> =
        dao.observeAllTrips().map { list -> list.map { it.toModel() } }

    fun observeAllTripOverviews(): Flow<List<TripAccountingSummary>> =
        dao.observeAllTrips().flatMapLatest { trips ->
            if (trips.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(trips.map { observeTripSummary(it.id) }) { summaries ->
                    summaries.filterNotNull()
                }
            }
        }

    fun observeTopUps(tripId: Long): Flow<List<PoolTopUpModel>> =
        dao.observeTopUps(tripId).map { list -> list.map { it.toModel() } }

    fun observeExpenses(tripId: Long): Flow<List<ExpenseModel>> =
        dao.observeExpenses(tripId).map { list -> list.map { it.toModel() } }

    fun observeSplits(tripId: Long): Flow<List<ExpenseSplitModel>> =
        dao.observeSplitsForTrip(tripId).map { list -> list.map { it.toModel() } }

    fun observeSettledMap(tripId: Long): Flow<Map<String, Boolean>> =
        dao.observeSettlementRecords(tripId).map { records ->
            records.associate { it.transferKey to it.isSettled }
        }

    fun observePersonalAdjustments(tripId: Long): Flow<List<PersonalAdjustmentModel>> =
        dao.observePersonalAdjustments(tripId).map { list -> list.map { it.toModel() } }

    fun observeTripSummary(tripId: Long): Flow<TripAccountingSummary?> {
        val baseFlow = combine(
            dao.observeTrip(tripId),
            dao.observeMembers(tripId),
            dao.observePools(tripId),
            dao.observeTopUps(tripId),
            dao.observeExpenses(tripId)
        ) { trip, members, pools, topUps, expenses ->
            BaseTripSnapshot(trip, members, pools, topUps, expenses)
        }

        return combine(
            baseFlow,
            dao.observeSplitsForTrip(tripId),
            dao.observePersonalAdjustments(tripId),
            dao.observeSettlementRecords(tripId)
        ) { base, splits, personalAdjustments, settlementRecords ->
            val tripEntity = base.trip ?: return@combine null
            TripAccountingEngine.computeTripSummary(
                trip = tripEntity.toModel(),
                members = base.members.map { it.toModel() },
                pools = base.pools.map { it.toModel() },
                topUps = base.topUps.map { it.toModel() },
                expenses = base.expenses.map { it.toModel() },
                splits = splits.map { it.toModel() },
                personalAdjustments = personalAdjustments.map { it.toModel() },
                settlementPayments = settlementRecords.mapNotNull { it.toPaymentModel() }
            )
        }
    }

    suspend fun createTrip(
        name: String,
        budgetPerPersonPaise: Long,
        onlinePerPersonPaise: Long,
        cashPerPersonPaise: Long,
        memberDrafts: List<MemberDraft>,
        onlineCustodianIndex: Int,
        cashCustodianIndex: Int
    ): Long = db.withTransaction {
        val tripId = dao.insertTrip(
            TripEntity(
                name = name.trim().ifEmpty { "My Trip" },
                budgetPerPersonPaise = budgetPerPersonPaise,
                onlinePerPersonPaise = onlinePerPersonPaise,
                cashPerPersonPaise = cashPerPersonPaise
            )
        )

        val insertedIds = memberDrafts.mapIndexed { index, draft ->
            val role = when {
                index == onlineCustodianIndex -> MemberRole.ONLINE_CUSTODIAN
                index == cashCustodianIndex -> MemberRole.CASH_CUSTODIAN
                else -> MemberRole.MEMBER
            }
            dao.insertMember(
                MemberEntity(
                    tripId = tripId,
                    name = draft.name.trim().ifEmpty { "Friend ${index + 1}" },
                    upiId = draft.upiId.trim(),
                    role = role,
                    isPrimaryUser = draft.isPrimaryUser,
                    initialOnlineContributionPaise = draft.initialOnlineContributionPaise,
                    initialCashContributionPaise = draft.initialCashContributionPaise
                )
            )
        }

        val count = insertedIds.size.toLong().coerceAtLeast(1L)
        val totalOnlineInitial = memberDrafts.sumOf { it.initialOnlineContributionPaise }
            .takeIf { it > 0L } ?: (onlinePerPersonPaise * count)
        val totalCashInitial = memberDrafts.sumOf { it.initialCashContributionPaise }
            .takeIf { it > 0L } ?: (cashPerPersonPaise * count)

        val onlineCustodianId = insertedIds.getOrElse(onlineCustodianIndex) { insertedIds.first() }
        val cashCustodianId = insertedIds.getOrElse(cashCustodianIndex) { insertedIds.first() }

        dao.insertPool(
            PoolEntity(
                tripId = tripId,
                type = PoolType.ONLINE,
                custodianMemberId = onlineCustodianId,
                initialTotalPaise = totalOnlineInitial
            )
        )
        dao.insertPool(
            PoolEntity(
                tripId = tripId,
                type = PoolType.CASH,
                custodianMemberId = cashCustodianId,
                initialTotalPaise = totalCashInitial
            )
        )

        tripId
    }

    suspend fun addPersonalAdjustment(tripId: Long, amountPaise: Long, note: String) {
        dao.insertPersonalAdjustment(
            PersonalAdjustmentEntity(
                tripId = tripId,
                amountPaise = amountPaise,
                note = note.trim()
            )
        )
    }

    suspend fun deletePersonalAdjustment(adjustmentId: Long) {
        dao.deletePersonalAdjustment(adjustmentId)
    }

    suspend fun addPoolTopUp(
        tripId: Long,
        poolId: Long,
        amountPaise: Long,
        fundedByMemberIds: List<Long>,
        note: String
    ) {
        val uniqueIds = fundedByMemberIds.distinct()
        val singleId = if (uniqueIds.size == 1) uniqueIds.first() else null
        val idsCsv = if (uniqueIds.size > 1) uniqueIds.joinToString(",") else ""
        dao.insertTopUp(
            PoolTopUpEntity(
                tripId = tripId,
                poolId = poolId,
                amountPaise = amountPaise,
                fundedByMemberId = singleId,
                fundedByMemberIds = idsCsv,
                note = note.trim()
            )
        )
    }

    suspend fun saveExpense(
        existingExpenseId: Long?,
        tripId: Long,
        expenseType: ExpenseType,
        splitMode: SplitMode,
        amountPaise: Long,
        title: String,
        merchant: String,
        upiRefId: String,
        paymentApp: String,
        category: ExpenseCategory,
        paymentSource: PaymentSource,
        paidFromPoolId: Long?,
        paidByMemberId: Long?,
        imagePath: String?,
        occurredAt: Long,
        source: ExpenseSource,
        splits: Map<Long, Long>,
        lockedIds: Set<Long>,
        extraPoolAmountPaise: Long = 0L,
        extraPoolPayerIds: List<Long> = emptyList()
    ): Long = db.withTransaction {
        val resolvedTitle = title.trim().ifEmpty { merchant.ifEmpty { category.label } }
        val uniqueExtraIds = extraPoolPayerIds.distinct()
        if (paidFromPoolId != null && extraPoolAmountPaise > 0L && uniqueExtraIds.isNotEmpty()) {
            val singleExtraId = if (uniqueExtraIds.size == 1) uniqueExtraIds.first() else null
            val extraCsv = if (uniqueExtraIds.size > 1) uniqueExtraIds.joinToString(",") else ""
            dao.insertTopUp(
                PoolTopUpEntity(
                    tripId = tripId,
                    poolId = paidFromPoolId,
                    amountPaise = extraPoolAmountPaise,
                    fundedByMemberId = singleExtraId,
                    fundedByMemberIds = extraCsv,
                    note = "Extra paid for $resolvedTitle"
                )
            )
        }

        val entity = ExpenseEntity(
            id = existingExpenseId ?: 0L,
            tripId = tripId,
            expenseType = expenseType,
            splitMode = splitMode,
            amountPaise = amountPaise,
            title = resolvedTitle,
            merchant = merchant.trim(),
            upiRefId = upiRefId.trim(),
            paymentApp = paymentApp.trim(),
            category = category,
            paymentSource = paymentSource,
            paidFromPoolId = paidFromPoolId,
            paidByMemberId = paidByMemberId,
            imagePath = imagePath,
            occurredAt = occurredAt,
            source = source
        )
        val splitEntities = splits.map { (memberId, share) ->
            ExpenseSplitEntity(
                expenseId = existingExpenseId ?: 0L,
                memberId = memberId,
                shareAmountPaise = share,
                isLocked = memberId in lockedIds
            )
        }
        if (existingExpenseId == null) {
            dao.insertExpenseWithSplits(entity, splitEntities)
        } else {
            dao.updateExpenseWithSplits(entity, splitEntities)
            existingExpenseId
        }
    }

    suspend fun deleteExpense(expense: ExpenseModel) {
        dao.deleteExpense(expense.id)
        receiptStorage.deleteImage(expense.imagePath)
    }

    suspend fun deleteTopUp(topUpId: Long) {
        dao.deleteTopUp(topUpId)
    }

    suspend fun updateMemberUpi(memberId: Long, upiId: String) {
        dao.updateMemberUpi(memberId, upiId.trim())
    }

    suspend fun setTripStatus(tripId: Long, status: TripStatus) {
        val endedAt = if (status == TripStatus.SETTLED) System.currentTimeMillis() else null
        dao.updateTripStatus(tripId, status, endedAt)
    }

    suspend fun markTransferSettled(tripId: Long, transfer: SettlementTransfer) {
        val now = System.currentTimeMillis()
        dao.upsertSettlementRecord(
            SettlementRecordEntity(
                tripId = tripId,
                transferKey = "${transfer.id}_$now",
                isSettled = true,
                settledAt = now,
                channel = transfer.channel.name,
                fromMemberId = transfer.fromMember.id,
                toMemberId = transfer.toMember.id,
                amountPaise = transfer.amountPaise
            )
        )
    }

    suspend fun undoSettledPayment(tripId: Long, recordKey: String) {
        dao.deleteSettlementRecord(tripId, recordKey)
    }

    suspend fun setTransferSettled(tripId: Long, transferKey: String, settled: Boolean) {
        if (!settled) {
            dao.deleteSettlementRecord(tripId, transferKey)
            return
        }
        val parsed = TripAccountingEngine.parseTransferKey(transferKey)
        dao.upsertSettlementRecord(
            SettlementRecordEntity(
                tripId = tripId,
                transferKey = transferKey,
                isSettled = true,
                settledAt = System.currentTimeMillis(),
                channel = parsed?.channel?.name.orEmpty(),
                fromMemberId = parsed?.fromMemberId ?: 0L,
                toMemberId = parsed?.toMemberId ?: 0L,
                amountPaise = parsed?.amountPaise ?: 0L
            )
        )
    }

    suspend fun deleteTrip(tripId: Long) {
        dao.deleteTrip(tripId)
    }

    private data class BaseTripSnapshot(
        val trip: TripEntity?,
        val members: List<MemberEntity>,
        val pools: List<PoolEntity>,
        val topUps: List<PoolTopUpEntity>,
        val expenses: List<ExpenseEntity>
    )
}
