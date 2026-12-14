package com.tripsplit.app.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.tripsplit.app.domain.*

@Entity(tableName = "trips")
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val budgetPerPersonPaise: Long,
    val onlinePerPersonPaise: Long,
    val cashPerPersonPaise: Long,
    val status: TripStatus = TripStatus.ACTIVE,
    val createdAt: Long = System.currentTimeMillis(),
    val endedAt: Long? = null
)

@Entity(
    tableName = "members",
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["id"],
            childColumns = ["tripId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("tripId")]
)
data class MemberEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val tripId: Long,
    val name: String,
    val upiId: String = "",
    val role: MemberRole = MemberRole.MEMBER,
    val isPrimaryUser: Boolean = false,
    val initialOnlineContributionPaise: Long = 0L,
    val initialCashContributionPaise: Long = 0L
)

@Entity(
    tableName = "pools",
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["id"],
            childColumns = ["tripId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("tripId")]
)
data class PoolEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val tripId: Long,
    val type: PoolType,
    val custodianMemberId: Long,
    val initialTotalPaise: Long
)

@Entity(
    tableName = "pool_topups",
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["id"],
            childColumns = ["tripId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("tripId"), Index("poolId")]
)
data class PoolTopUpEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val tripId: Long,
    val poolId: Long,
    val amountPaise: Long,
    val fundedByMemberId: Long?,
    val fundedByMemberIds: String = "",
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "expenses",
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["id"],
            childColumns = ["tripId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("tripId"), Index("occurredAt")]
)
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val tripId: Long,
    val expenseType: ExpenseType,
    val splitMode: SplitMode,
    val amountPaise: Long,
    val title: String,
    val merchant: String = "",
    val upiRefId: String = "",
    val paymentApp: String = "",
    val category: ExpenseCategory = ExpenseCategory.MISC,
    val paymentSource: PaymentSource,
    val paidFromPoolId: Long? = null,
    val paidByMemberId: Long? = null,
    val imagePath: String? = null,
    val occurredAt: Long = System.currentTimeMillis(),
    val source: ExpenseSource = ExpenseSource.MANUAL
)

@Entity(
    tableName = "expense_splits",
    foreignKeys = [
        ForeignKey(
            entity = ExpenseEntity::class,
            parentColumns = ["id"],
            childColumns = ["expenseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("expenseId"), Index("memberId")]
)
data class ExpenseSplitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val expenseId: Long,
    val memberId: Long,
    val shareAmountPaise: Long,
    val isLocked: Boolean = false
)

@Entity(
    tableName = "settlement_records",
    primaryKeys = ["tripId", "transferKey"],
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["id"],
            childColumns = ["tripId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class SettlementRecordEntity(
    val tripId: Long,
    val transferKey: String,
    val isSettled: Boolean,
    val settledAt: Long? = null,
    val channel: String = "",
    val fromMemberId: Long = 0L,
    val toMemberId: Long = 0L,
    val amountPaise: Long = 0L
)

@Entity(
    tableName = "personal_adjustments",
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["id"],
            childColumns = ["tripId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("tripId")]
)
data class PersonalAdjustmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val tripId: Long,
    val amountPaise: Long,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

fun TripEntity.toModel() = TripModel(
    id = id,
    name = name,
    budgetPerPersonPaise = budgetPerPersonPaise,
    onlinePerPersonPaise = onlinePerPersonPaise,
    cashPerPersonPaise = cashPerPersonPaise,
    status = status,
    createdAt = createdAt,
    endedAt = endedAt
)

fun MemberEntity.toModel() = MemberModel(
    id = id,
    tripId = tripId,
    name = name,
    upiId = upiId,
    role = role,
    isPrimaryUser = isPrimaryUser,
    initialOnlineContributionPaise = initialOnlineContributionPaise,
    initialCashContributionPaise = initialCashContributionPaise
)

fun PoolEntity.toModel() = PoolModel(
    id = id,
    tripId = tripId,
    type = type,
    custodianMemberId = custodianMemberId,
    initialTotalPaise = initialTotalPaise
)

fun PoolTopUpEntity.toModel() = PoolTopUpModel(
    id = id,
    tripId = tripId,
    poolId = poolId,
    amountPaise = amountPaise,
    fundedByMemberId = fundedByMemberId,
    fundedByMemberIds = fundedByMemberIds
        .split(",")
        .mapNotNull { it.trim().toLongOrNull() },
    note = note,
    createdAt = createdAt
)

fun ExpenseEntity.toModel() = ExpenseModel(
    id = id,
    tripId = tripId,
    expenseType = expenseType,
    splitMode = splitMode,
    amountPaise = amountPaise,
    title = title,
    merchant = merchant,
    upiRefId = upiRefId,
    paymentApp = paymentApp,
    category = category,
    paymentSource = paymentSource,
    paidFromPoolId = paidFromPoolId,
    paidByMemberId = paidByMemberId,
    imagePath = imagePath,
    occurredAt = occurredAt,
    source = source
)

fun ExpenseSplitEntity.toModel() = ExpenseSplitModel(
    id = id,
    expenseId = expenseId,
    memberId = memberId,
    shareAmountPaise = shareAmountPaise,
    isLocked = isLocked
)

fun PersonalAdjustmentEntity.toModel() = PersonalAdjustmentModel(
    id = id,
    tripId = tripId,
    amountPaise = amountPaise,
    note = note,
    createdAt = createdAt
)

fun SettlementRecordEntity.toPaymentModel(): SettlementPaymentModel? {
    if (!isSettled) return null
    val parsed = if (channel.isNotBlank() && fromMemberId > 0L && toMemberId > 0L && amountPaise > 0L) {
        val ch = runCatching { SettlementChannel.valueOf(channel) }.getOrNull() ?: return null
        TripAccountingEngine.ParsedTransferKey(ch, fromMemberId, toMemberId, amountPaise)
    } else {
        TripAccountingEngine.parseTransferKey(transferKey) ?: return null
    }
    return SettlementPaymentModel(
        recordKey = transferKey,
        tripId = tripId,
        channel = parsed.channel,
        fromMemberId = parsed.fromMemberId,
        toMemberId = parsed.toMemberId,
        amountPaise = parsed.amountPaise,
        settledAt = settledAt ?: 0L
    )
}
