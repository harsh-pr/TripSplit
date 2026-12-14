package com.tripsplit.app.domain

enum class TripStatus { ACTIVE, SETTLED }

enum class MemberRole { ONLINE_CUSTODIAN, CASH_CUSTODIAN, MEMBER }

enum class PoolType { ONLINE, CASH }

enum class ExpenseType { COMMON, PERSONAL }

enum class SplitMode { EQUAL, CUSTOM, PERSONAL }

enum class PaymentSource { ONLINE_POOL, CASH_POOL, DIRECT }

enum class ExpenseSource { SHARE, MANUAL }

enum class ExpenseCategory(val label: String) {
    FOOD("Food"),
    TRAVEL("Travel"),
    STAY("Stay"),
    LOCAL_TRANSPORT("Auto / Cab"),
    ACTIVITIES("Activities"),
    SHOPPING("Shopping"),
    MISC("Misc")
}

data class TripModel(
    val id: Long,
    val name: String,
    val budgetPerPersonPaise: Long,
    val onlinePerPersonPaise: Long,
    val cashPerPersonPaise: Long,
    val status: TripStatus,
    val createdAt: Long,
    val endedAt: Long? = null
)

data class MemberModel(
    val id: Long,
    val tripId: Long,
    val name: String,
    val upiId: String,
    val role: MemberRole,
    val isPrimaryUser: Boolean,
    val initialOnlineContributionPaise: Long = 0L,
    val initialCashContributionPaise: Long = 0L
)

data class PoolModel(
    val id: Long,
    val tripId: Long,
    val type: PoolType,
    val custodianMemberId: Long,
    val initialTotalPaise: Long
)

data class PoolTopUpModel(
    val id: Long,
    val tripId: Long,
    val poolId: Long,
    val amountPaise: Long,
    val fundedByMemberId: Long?, // single-person funding (legacy/convenience)
    val fundedByMemberIds: List<Long> = emptyList(), // non-empty => split equally across these specific members; empty + null => all members
    val note: String,
    val createdAt: Long
)

data class PersonalAdjustmentModel(
    val id: Long,
    val tripId: Long,
    val amountPaise: Long, // positive = added, negative = removed
    val note: String,
    val createdAt: Long
)

data class ExpenseModel(
    val id: Long,
    val tripId: Long,
    val expenseType: ExpenseType,
    val splitMode: SplitMode,
    val amountPaise: Long,
    val title: String,
    val merchant: String,
    val upiRefId: String,
    val paymentApp: String,
    val category: ExpenseCategory,
    val paymentSource: PaymentSource,
    val paidFromPoolId: Long?,
    val paidByMemberId: Long?,
    val imagePath: String?,
    val occurredAt: Long,
    val source: ExpenseSource
)

data class ExpenseSplitModel(
    val id: Long,
    val expenseId: Long,
    val memberId: Long,
    val shareAmountPaise: Long,
    val isLocked: Boolean
)

data class CustomSplitEntry(
    val memberId: Long,
    val included: Boolean,
    val lockedAmountPaise: Long? = null
)

data class PoolSummary(
    val pool: PoolModel,
    val custodianName: String,
    val initialPaise: Long,
    val topUpsPaise: Long,
    val commonSpentPaise: Long,
    val personalSpentPaise: Long,
    val remainingPaise: Long
) {
    val totalFundedPaise: Long get() = initialPaise + topUpsPaise
    val totalSpentPaise: Long get() = commonSpentPaise + personalSpentPaise
}

data class MemberSummary(
    val member: MemberModel,
    val initialContributionPaise: Long,
    val topUpContributionPaise: Long,
    val directCommonPaidPaise: Long,
    val commonOnlineSharePaise: Long,
    val commonCashSharePaise: Long,
    val commonDirectSharePaise: Long,
    val totalCommonSharePaise: Long,
    val personalDirectPaise: Long,
    val personalFromPoolPaise: Long,
    val netSettlementBalancePaise: Long,
    val leftoverPoolHeldPaise: Long,
    val finalAdjustmentPaise: Long,
    val settledPaidPaise: Long = 0L,
    val settledReceivedPaise: Long = 0L
) {
    val totalContributedPaise: Long
        get() = initialContributionPaise + topUpContributionPaise + directCommonPaidPaise
    val totalPersonalSpendPaise: Long
        get() = personalDirectPaise + personalFromPoolPaise
    val settledNetPaise: Long
        get() = settledPaidPaise - settledReceivedPaise
    val preSettlementAdjustmentPaise: Long
        get() = netSettlementBalancePaise - leftoverPoolHeldPaise
}

data class MyTripSummary(
    val primaryMember: MemberModel,
    val baseBudgetPaise: Long,
    val personalPoolAdjustmentPaise: Long,
    val myInitialOnlinePaise: Long,
    val myInitialCashPaise: Long,
    val myOnlineTopUpsPaise: Long,
    val myCashTopUpsPaise: Long,
    val myPersonalBudgetCapPaise: Long,
    val myCommonOnlineSharePaise: Long,
    val myCommonCashSharePaise: Long,
    val myCommonDirectSharePaise: Long,
    val myPersonalSpendPaise: Long,
    val myOnlineLeftInPoolPaise: Long,
    val myCashLeftInPoolPaise: Long,
    val hasCashExpenseData: Boolean,
    val unloggedCashContributionPaise: Long
) {
    val totalBudgetPaise: Long
        get() = baseBudgetPaise + personalPoolAdjustmentPaise
    val myCommonTotalSharePaise: Long
        get() = myCommonOnlineSharePaise + myCommonCashSharePaise + myCommonDirectSharePaise
    val myTotalLeftInPoolPaise: Long
        get() = myOnlineLeftInPoolPaise + myCashLeftInPoolPaise
    val myTotalPoolFundedPaise: Long
        get() = myInitialOnlinePaise + myInitialCashPaise + myOnlineTopUpsPaise + myCashTopUpsPaise
    val myPersonalBudgetRemainingPaise: Long
        get() = myPersonalBudgetCapPaise - myPersonalSpendPaise
    val myTotalLoggedSpendPaise: Long
        get() = myCommonOnlineSharePaise + myCommonCashSharePaise + myCommonDirectSharePaise + myPersonalSpendPaise
    val myTotalWithUnloggedCashPaise: Long
        get() = if (hasCashExpenseData) myTotalLoggedSpendPaise else myTotalLoggedSpendPaise + unloggedCashContributionPaise
    val myRemainingOverallLoggedPaise: Long
        get() = totalBudgetPaise - myTotalLoggedSpendPaise
    val myRemainingOverallWithCashPaise: Long
        get() = totalBudgetPaise - myTotalWithUnloggedCashPaise
}

enum class SettlementChannel(val label: String) {
    ONLINE_POOL("Online Pool"),
    CASH_POOL("Cash Pool"),
    DIRECT("Direct Paid")
}

data class SettlementPaymentModel(
    val recordKey: String,
    val tripId: Long,
    val channel: SettlementChannel,
    val fromMemberId: Long,
    val toMemberId: Long,
    val amountPaise: Long,
    val settledAt: Long
)

data class PoolMemberNetBreakdown(
    val member: MemberModel,
    val channel: SettlementChannel,
    val initialContributedPaise: Long,
    val topUpNetPaise: Long,
    val commonUsedPaise: Long,
    val personalUsedPaise: Long,
    val poolHeldPaise: Long,
    val personalNetPaise: Long,
    val finalAdjustmentPaise: Long,
    val settledPaidPaise: Long = 0L,
    val settledReceivedPaise: Long = 0L,
    val preSettlementAdjustmentPaise: Long = finalAdjustmentPaise
) {
    val totalContributedPaise: Long get() = initialContributedPaise + topUpNetPaise
    val totalUsedPaise: Long get() = commonUsedPaise + personalUsedPaise
    val settledNetPaise: Long get() = settledPaidPaise - settledReceivedPaise
}

data class SettlementTransfer(
    val id: String,
    val channel: SettlementChannel = SettlementChannel.ONLINE_POOL,
    val fromMember: MemberModel,
    val toMember: MemberModel,
    val amountPaise: Long,
    val reason: String,
    val isFromPoolRefund: Boolean,
    val fromBreakdown: PoolMemberNetBreakdown? = null,
    val toBreakdown: PoolMemberNetBreakdown? = null
)

data class TripAccountingSummary(
    val trip: TripModel,
    val members: List<MemberModel>,
    val onlinePool: PoolSummary?,
    val cashPool: PoolSummary?,
    val memberSummaries: List<MemberSummary>,
    val mySummary: MyTripSummary?,
    val totalCommonSpentPaise: Long,
    val totalPersonalSpentPaise: Long,
    val onlineMemberBreakdowns: List<PoolMemberNetBreakdown> = emptyList(),
    val cashMemberBreakdowns: List<PoolMemberNetBreakdown> = emptyList(),
    val directMemberBreakdowns: List<PoolMemberNetBreakdown> = emptyList(),
    val onlineTransfers: List<SettlementTransfer> = emptyList(),
    val cashTransfers: List<SettlementTransfer> = emptyList(),
    val directTransfers: List<SettlementTransfer> = emptyList(),
    val transfers: List<SettlementTransfer> = emptyList(),
    val settledPayments: List<SettlementPaymentModel> = emptyList()
) {
    val totalPendingSettlementPaise: Long get() = transfers.sumOf { it.amountPaise }
    val totalSettledPaise: Long get() = settledPayments.sumOf { it.amountPaise }
}
