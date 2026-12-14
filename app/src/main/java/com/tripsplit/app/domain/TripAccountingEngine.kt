package com.tripsplit.app.domain

import kotlin.math.abs
import kotlin.math.min

object TripAccountingEngine {

    private val TRANSFER_KEY_REGEX =
        Regex("^(ONLINE_POOL|CASH_POOL|DIRECT)_(\\d+)_(\\d+)_(\\d+)(?:_\\d+)?$")

    data class ParsedTransferKey(
        val channel: SettlementChannel,
        val fromMemberId: Long,
        val toMemberId: Long,
        val amountPaise: Long
    )

    fun parseTransferKey(transferKey: String): ParsedTransferKey? {
        val match = TRANSFER_KEY_REGEX.matchEntire(transferKey.trim()) ?: return null
        val channel = runCatching { SettlementChannel.valueOf(match.groupValues[1]) }.getOrNull() ?: return null
        val fromId = match.groupValues[2].toLongOrNull() ?: return null
        val toId = match.groupValues[3].toLongOrNull() ?: return null
        val amount = match.groupValues[4].toLongOrNull() ?: return null
        if (amount <= 0L) return null
        return ParsedTransferKey(channel, fromId, toId, amount)
    }

    fun computeTripSummary(
        trip: TripModel,
        members: List<MemberModel>,
        pools: List<PoolModel>,
        topUps: List<PoolTopUpModel>,
        expenses: List<ExpenseModel>,
        splits: List<ExpenseSplitModel>,
        personalAdjustments: List<PersonalAdjustmentModel> = emptyList(),
        settlementPayments: List<SettlementPaymentModel> = emptyList()
    ): TripAccountingSummary {
        if (members.isEmpty()) {
            return TripAccountingSummary(
                trip = trip,
                members = emptyList(),
                onlinePool = null,
                cashPool = null,
                memberSummaries = emptyList(),
                mySummary = null,
                totalCommonSpentPaise = 0L,
                totalPersonalSpentPaise = 0L,
                transfers = emptyList()
            )
        }

        val memberById = members.associateBy { it.id }
        val poolById = pools.associateBy { it.id }
        val splitsByExpenseId = splits.groupBy { it.expenseId }

        val onlinePoolModel = pools.firstOrNull { it.type == PoolType.ONLINE }
        val cashPoolModel = pools.firstOrNull { it.type == PoolType.CASH }

        val onlinePoolSummary = onlinePoolModel?.let { pool ->
            buildPoolSummary(pool, memberById, topUps, expenses)
        }
        val cashPoolSummary = cashPoolModel?.let { pool ->
            buildPoolSummary(pool, memberById, topUps, expenses)
        }

        val memberCount = members.size
        val memberInitialContrib = mutableMapOf<Long, Long>().withDefault { 0L }
        val memberTopUpContrib = mutableMapOf<Long, Long>().withDefault { 0L }
        val memberOnlineTopUp = mutableMapOf<Long, Long>().withDefault { 0L }
        val memberCashTopUp = mutableMapOf<Long, Long>().withDefault { 0L }
        val memberDirectCommonPaid = mutableMapOf<Long, Long>().withDefault { 0L }
        val memberCommonOnlineShare = mutableMapOf<Long, Long>().withDefault { 0L }
        val memberCommonCashShare = mutableMapOf<Long, Long>().withDefault { 0L }
        val memberCommonDirectShare = mutableMapOf<Long, Long>().withDefault { 0L }
        val memberPersonalDirect = mutableMapOf<Long, Long>().withDefault { 0L }
        val memberPersonalFromPool = mutableMapOf<Long, Long>().withDefault { 0L }
        val memberPersonalFromOnlinePool = mutableMapOf<Long, Long>().withDefault { 0L }
        val memberPersonalFromCashPool = mutableMapOf<Long, Long>().withDefault { 0L }

        // 1. Initial pool contributions (per-member custom contributions per pool, or equal split fallback)
        val memberInitialOnline = mutableMapOf<Long, Long>().withDefault { 0L }
        val memberInitialCash = mutableMapOf<Long, Long>().withDefault { 0L }

        val hasExplicitOnline = members.any { it.initialOnlineContributionPaise > 0L }
        val hasExplicitCash = members.any { it.initialCashContributionPaise > 0L }

        if (hasExplicitOnline) {
            members.forEach { m -> memberInitialOnline[m.id] = m.initialOnlineContributionPaise }
        } else if ((onlinePoolModel?.initialTotalPaise ?: 0L) > 0L) {
            SplitCalculator.calculateEqualSplits(
                onlinePoolModel!!.initialTotalPaise,
                members.map { it.id }
            ).forEach { (memberId, share) -> memberInitialOnline[memberId] = share }
        }

        if (hasExplicitCash) {
            members.forEach { m -> memberInitialCash[m.id] = m.initialCashContributionPaise }
        } else if ((cashPoolModel?.initialTotalPaise ?: 0L) > 0L) {
            SplitCalculator.calculateEqualSplits(
                cashPoolModel!!.initialTotalPaise,
                members.map { it.id }
            ).forEach { (memberId, share) -> memberInitialCash[memberId] = share }
        }

        members.forEach { m ->
            memberInitialContrib[m.id] = memberInitialOnline.getValue(m.id) + memberInitialCash.getValue(m.id)
        }

        // 2. Pool Top-Ups & Removals (signed amountPaise; supports single, multi-member subset, or all members)
        topUps.forEach { topUp ->
            val poolType = poolById[topUp.poolId]?.type
            val targetIds = when {
                topUp.fundedByMemberId != null -> listOf(topUp.fundedByMemberId)
                topUp.fundedByMemberIds.isNotEmpty() -> topUp.fundedByMemberIds.distinct()
                else -> members.map { it.id }
            }
            if (topUp.amountPaise != 0L && targetIds.isNotEmpty()) {
                val sign = if (topUp.amountPaise < 0L) -1L else 1L
                val shares = SplitCalculator.calculateEqualSplits(
                    abs(topUp.amountPaise),
                    targetIds
                )
                shares.forEach { (id, share) ->
                    val signedShare = share * sign
                    memberTopUpContrib[id] = memberTopUpContrib.getValue(id) + signedShare
                    if (poolType == PoolType.ONLINE) {
                        memberOnlineTopUp[id] = memberOnlineTopUp.getValue(id) + signedShare
                    } else if (poolType == PoolType.CASH) {
                        memberCashTopUp[id] = memberCashTopUp.getValue(id) + signedShare
                    }
                }
            }
        }

        // 3. Expenses and their splits
        var totalCommonSpent = 0L
        var totalPersonalSpent = 0L

        expenses.forEach { expense ->
            val expSplits = splitsByExpenseId[expense.id].orEmpty()
            if (expense.expenseType == ExpenseType.COMMON) {
                totalCommonSpent += expense.amountPaise
                if (expense.paymentSource == PaymentSource.DIRECT && expense.paidByMemberId != null) {
                    val payerId = expense.paidByMemberId
                    memberDirectCommonPaid[payerId] = memberDirectCommonPaid.getValue(payerId) + expense.amountPaise
                }
                expSplits.forEach { split ->
                    when (expense.paymentSource) {
                        PaymentSource.ONLINE_POOL -> {
                            memberCommonOnlineShare[split.memberId] =
                                memberCommonOnlineShare.getValue(split.memberId) + split.shareAmountPaise
                        }
                        PaymentSource.CASH_POOL -> {
                            memberCommonCashShare[split.memberId] =
                                memberCommonCashShare.getValue(split.memberId) + split.shareAmountPaise
                        }
                        PaymentSource.DIRECT -> {
                            memberCommonDirectShare[split.memberId] =
                                memberCommonDirectShare.getValue(split.memberId) + split.shareAmountPaise
                        }
                    }
                }
            } else {
                // PERSONAL expense
                totalPersonalSpent += expense.amountPaise
                val ownerIds = if (expSplits.isNotEmpty()) {
                    expSplits
                } else if (expense.paidByMemberId != null) {
                    listOf(ExpenseSplitModel(0L, expense.id, expense.paidByMemberId, expense.amountPaise, true))
                } else {
                    emptyList()
                }
                ownerIds.forEach { split ->
                    if (expense.paymentSource == PaymentSource.DIRECT) {
                        memberPersonalDirect[split.memberId] =
                            memberPersonalDirect.getValue(split.memberId) + split.shareAmountPaise
                    } else {
                        // Paid from Online/Cash Pool: deducts from pool, so it counts against this member's pool settlement
                        memberPersonalFromPool[split.memberId] =
                            memberPersonalFromPool.getValue(split.memberId) + split.shareAmountPaise
                        if (expense.paymentSource == PaymentSource.ONLINE_POOL) {
                            memberPersonalFromOnlinePool[split.memberId] =
                                memberPersonalFromOnlinePool.getValue(split.memberId) + split.shareAmountPaise
                        } else if (expense.paymentSource == PaymentSource.CASH_POOL) {
                            memberPersonalFromCashPool[split.memberId] =
                                memberPersonalFromCashPool.getValue(split.memberId) + split.shareAmountPaise
                        }
                    }
                }
            }
        }

        // 4. Valid Settlement Payments recorded so far & Member Summaries
        val validSettlementPayments = settlementPayments.filter { payment ->
            payment.amountPaise > 0L &&
                payment.fromMemberId in memberById &&
                payment.toMemberId in memberById &&
                payment.fromMemberId != payment.toMemberId
        }.sortedByDescending { it.settledAt }

        val memberSettledPaid = mutableMapOf<Long, Long>().withDefault { 0L }
        val memberSettledReceived = mutableMapOf<Long, Long>().withDefault { 0L }
        validSettlementPayments.forEach { payment ->
            memberSettledPaid[payment.fromMemberId] =
                memberSettledPaid.getValue(payment.fromMemberId) + payment.amountPaise
            memberSettledReceived[payment.toMemberId] =
                memberSettledReceived.getValue(payment.toMemberId) + payment.amountPaise
        }

        // Member Summaries & Physical Pool Custody + Live Settlement Adjustment
        val memberSummaries = members.map { member ->
            val id = member.id
            val initContrib = memberInitialContrib.getValue(id)
            val topUpContrib = memberTopUpContrib.getValue(id)
            val directCommon = memberDirectCommonPaid.getValue(id)

            val commonOnline = memberCommonOnlineShare.getValue(id)
            val commonCash = memberCommonCashShare.getValue(id)
            val commonDirect = memberCommonDirectShare.getValue(id)
            val totalCommon = commonOnline + commonCash + commonDirect

            val persDirect = memberPersonalDirect.getValue(id)
            val persPool = memberPersonalFromPool.getValue(id)

            val totalContributedToPoolsAndCommon = initContrib + topUpContrib + directCommon
            val netBalance = totalContributedToPoolsAndCommon - (totalCommon + persPool)

            var poolHeld = 0L
            if (onlinePoolSummary != null && onlinePoolSummary.pool.custodianMemberId == id) {
                poolHeld += onlinePoolSummary.remainingPaise
            }
            if (cashPoolSummary != null && cashPoolSummary.pool.custodianMemberId == id) {
                poolHeld += cashPoolSummary.remainingPaise
            }

            val settledPaid = memberSettledPaid.getValue(id)
            val settledReceived = memberSettledReceived.getValue(id)
            val settledNet = settledPaid - settledReceived

            // Positive finalAdjustment => member still should receive money; Negative => must still pay; 0 => Settled
            val finalAdjustment = netBalance - poolHeld + settledNet

            MemberSummary(
                member = member,
                initialContributionPaise = initContrib,
                topUpContributionPaise = topUpContrib,
                directCommonPaidPaise = directCommon,
                commonOnlineSharePaise = commonOnline,
                commonCashSharePaise = commonCash,
                commonDirectSharePaise = commonDirect,
                totalCommonSharePaise = totalCommon,
                personalDirectPaise = persDirect,
                personalFromPoolPaise = persPool,
                netSettlementBalancePaise = netBalance,
                leftoverPoolHeldPaise = poolHeld,
                finalAdjustmentPaise = finalAdjustment,
                settledPaidPaise = settledPaid,
                settledReceivedPaise = settledReceived
            )
        }

        // 5. Independent Per-Pool Settlements (Online Pool, Cash Pool, and Direct Paid)
        val onlineSettlement = buildChannelSettlement(
            channel = SettlementChannel.ONLINE_POOL,
            members = members,
            custodianMemberId = onlinePoolSummary?.pool?.custodianMemberId,
            poolRemainingPaise = onlinePoolSummary?.remainingPaise ?: 0L,
            initialContribByMember = memberInitialOnline,
            topUpNetByMember = memberOnlineTopUp,
            commonUsedByMember = memberCommonOnlineShare,
            personalUsedByMember = memberPersonalFromOnlinePool,
            channelPayments = validSettlementPayments.filter { it.channel == SettlementChannel.ONLINE_POOL }
        )
        val cashSettlement = buildChannelSettlement(
            channel = SettlementChannel.CASH_POOL,
            members = members,
            custodianMemberId = cashPoolSummary?.pool?.custodianMemberId,
            poolRemainingPaise = cashPoolSummary?.remainingPaise ?: 0L,
            initialContribByMember = memberInitialCash,
            topUpNetByMember = memberCashTopUp,
            commonUsedByMember = memberCommonCashShare,
            personalUsedByMember = memberPersonalFromCashPool,
            channelPayments = validSettlementPayments.filter { it.channel == SettlementChannel.CASH_POOL }
        )
        val emptyMap = emptyMap<Long, Long>().withDefault { 0L }
        val directSettlement = buildChannelSettlement(
            channel = SettlementChannel.DIRECT,
            members = members,
            custodianMemberId = null,
            poolRemainingPaise = 0L,
            initialContribByMember = memberDirectCommonPaid,
            topUpNetByMember = emptyMap,
            commonUsedByMember = memberCommonDirectShare,
            personalUsedByMember = emptyMap,
            channelPayments = validSettlementPayments.filter { it.channel == SettlementChannel.DIRECT }
        )
        val allTransfers = onlineSettlement.transfers + cashSettlement.transfers + directSettlement.transfers

        // 6. Primary User's ("My") Budget & End-of-Trip Summary
        val primarySummary = memberSummaries.firstOrNull { it.member.isPrimaryUser }
            ?: memberSummaries.firstOrNull()

        val mySummary = primarySummary?.let { ps ->
            val myId = ps.member.id
            val myInitialOnline = memberInitialOnline[myId] ?: trip.onlinePerPersonPaise
            val myInitialCash = memberInitialCash[myId] ?: trip.cashPerPersonPaise

            val myOnlineTopUp = memberOnlineTopUp.getValue(myId)
            val myCashTopUp = memberCashTopUp.getValue(myId)
            val personalAdjustmentSum = personalAdjustments.sumOf { it.amountPaise }
            val basePersonalCap = (trip.budgetPerPersonPaise - myInitialOnline - myInitialCash).coerceAtLeast(0L)
            val personalCap = basePersonalCap + personalAdjustmentSum
            val hasCashData = expenses.any {
                it.expenseType == ExpenseType.COMMON && it.paymentSource == PaymentSource.CASH_POOL
            }

            val myOnlineLeftInPool = (myInitialOnline + myOnlineTopUp) - ps.commonOnlineSharePaise - memberPersonalFromOnlinePool.getValue(myId)
            val myCashLeftInPool = (myInitialCash + myCashTopUp) - ps.commonCashSharePaise - memberPersonalFromCashPool.getValue(myId)

            MyTripSummary(
                primaryMember = ps.member,
                baseBudgetPaise = trip.budgetPerPersonPaise,
                personalPoolAdjustmentPaise = personalAdjustmentSum,
                myInitialOnlinePaise = myInitialOnline,
                myInitialCashPaise = myInitialCash,
                myOnlineTopUpsPaise = myOnlineTopUp,
                myCashTopUpsPaise = myCashTopUp,
                myPersonalBudgetCapPaise = personalCap,
                myCommonOnlineSharePaise = ps.commonOnlineSharePaise,
                myCommonCashSharePaise = ps.commonCashSharePaise,
                myCommonDirectSharePaise = ps.commonDirectSharePaise,
                myPersonalSpendPaise = ps.totalPersonalSpendPaise,
                myOnlineLeftInPoolPaise = myOnlineLeftInPool,
                myCashLeftInPoolPaise = myCashLeftInPool,
                hasCashExpenseData = hasCashData,
                unloggedCashContributionPaise = myInitialCash + myCashTopUp
            )
        }

        return TripAccountingSummary(
            trip = trip,
            members = members,
            onlinePool = onlinePoolSummary,
            cashPool = cashPoolSummary,
            memberSummaries = memberSummaries,
            mySummary = mySummary,
            totalCommonSpentPaise = totalCommonSpent,
            totalPersonalSpentPaise = totalPersonalSpent,
            onlineMemberBreakdowns = onlineSettlement.breakdowns,
            cashMemberBreakdowns = cashSettlement.breakdowns,
            directMemberBreakdowns = directSettlement.breakdowns,
            onlineTransfers = onlineSettlement.transfers,
            cashTransfers = cashSettlement.transfers,
            directTransfers = directSettlement.transfers,
            transfers = allTransfers,
            settledPayments = validSettlementPayments
        )
    }

    private fun buildPoolSummary(
        pool: PoolModel,
        memberById: Map<Long, MemberModel>,
        topUps: List<PoolTopUpModel>,
        expenses: List<ExpenseModel>
    ): PoolSummary {
        val topUpSum = topUps.filter { it.poolId == pool.id }.sumOf { it.amountPaise }
        val expectedSource = if (pool.type == PoolType.ONLINE) PaymentSource.ONLINE_POOL else PaymentSource.CASH_POOL
        val poolExpenses = expenses.filter {
            it.paidFromPoolId == pool.id || (it.paidFromPoolId == null && it.paymentSource == expectedSource)
        }
        val commonSpent = poolExpenses
            .filter { it.expenseType == ExpenseType.COMMON }
            .sumOf { it.amountPaise }
        val personalSpent = poolExpenses
            .filter { it.expenseType == ExpenseType.PERSONAL }
            .sumOf { it.amountPaise }
        val remaining = pool.initialTotalPaise + topUpSum - commonSpent - personalSpent

        return PoolSummary(
            pool = pool,
            custodianName = memberById[pool.custodianMemberId]?.name ?: "Custodian",
            initialPaise = pool.initialTotalPaise,
            topUpsPaise = topUpSum,
            commonSpentPaise = commonSpent,
            personalSpentPaise = personalSpent,
            remainingPaise = remaining
        )
    }

    private data class ChannelSettlement(
        val breakdowns: List<PoolMemberNetBreakdown>,
        val transfers: List<SettlementTransfer>
    )

    private fun buildChannelSettlement(
        channel: SettlementChannel,
        members: List<MemberModel>,
        custodianMemberId: Long?,
        poolRemainingPaise: Long,
        initialContribByMember: Map<Long, Long>,
        topUpNetByMember: Map<Long, Long>,
        commonUsedByMember: Map<Long, Long>,
        personalUsedByMember: Map<Long, Long>,
        channelPayments: List<SettlementPaymentModel>
    ): ChannelSettlement {
        val settledPaidByMember = mutableMapOf<Long, Long>().withDefault { 0L }
        val settledReceivedByMember = mutableMapOf<Long, Long>().withDefault { 0L }
        channelPayments.forEach { payment ->
            settledPaidByMember[payment.fromMemberId] =
                settledPaidByMember.getValue(payment.fromMemberId) + payment.amountPaise
            settledReceivedByMember[payment.toMemberId] =
                settledReceivedByMember.getValue(payment.toMemberId) + payment.amountPaise
        }

        val breakdowns = members.map { member ->
            val id = member.id
            val initial = initialContribByMember.getValue(id)
            val topUp = topUpNetByMember.getValue(id)
            val commonUsed = commonUsedByMember.getValue(id)
            val personalUsed = personalUsedByMember.getValue(id)
            val personalNet = (initial + topUp) - (commonUsed + personalUsed)
            val held = if (custodianMemberId != null && custodianMemberId == id) poolRemainingPaise else 0L
            val settledPaid = settledPaidByMember.getValue(id)
            val settledReceived = settledReceivedByMember.getValue(id)
            val settledNet = settledPaid - settledReceived
            val preSettlementAdjustment = personalNet - held
            val finalAdjustment = preSettlementAdjustment + settledNet

            PoolMemberNetBreakdown(
                member = member,
                channel = channel,
                initialContributedPaise = initial,
                topUpNetPaise = topUp,
                commonUsedPaise = commonUsed,
                personalUsedPaise = personalUsed,
                poolHeldPaise = held,
                personalNetPaise = personalNet,
                finalAdjustmentPaise = finalAdjustment,
                settledPaidPaise = settledPaid,
                settledReceivedPaise = settledReceived,
                preSettlementAdjustmentPaise = preSettlementAdjustment
            )
        }
        return ChannelSettlement(
            breakdowns = breakdowns,
            transfers = computeChannelTransfers(channel, breakdowns)
        )
    }

    private fun computeChannelTransfers(
        channel: SettlementChannel,
        breakdowns: List<PoolMemberNetBreakdown>
    ): List<SettlementTransfer> {
        data class BalanceNode(
            val breakdown: PoolMemberNetBreakdown,
            var remainingPaise: Long
        )

        val payers = breakdowns
            .filter { it.finalAdjustmentPaise < 0L }
            .map { BalanceNode(it, -it.finalAdjustmentPaise) }
            .sortedByDescending { it.remainingPaise }
            .toMutableList()

        val receivers = breakdowns
            .filter { it.finalAdjustmentPaise > 0L }
            .map { BalanceNode(it, it.finalAdjustmentPaise) }
            .sortedByDescending { it.remainingPaise }
            .toMutableList()

        val transfers = mutableListOf<SettlementTransfer>()
        var i = 0
        var j = 0
        while (i < payers.size && j < receivers.size) {
            val payer = payers[i]
            val receiver = receivers[j]
            val amount = min(payer.remainingPaise, receiver.remainingPaise)
            if (amount > 0L) {
                val isPoolRefund = payer.breakdown.poolHeldPaise > 0L
                val receiverCoveredShortfall = receiver.breakdown.poolHeldPaise < 0L
                val reason = when (channel) {
                    SettlementChannel.ONLINE_POOL -> when {
                        isPoolRefund -> "Unused Online Pool refund from ${payer.breakdown.member.name}"
                        receiverCoveredShortfall -> "Online share + pool shortfall covered by ${receiver.breakdown.member.name}"
                        else -> "Extra Online Pool share owed by ${payer.breakdown.member.name}"
                    }
                    SettlementChannel.CASH_POOL -> when {
                        isPoolRefund -> "Unused Cash Pool refund from ${payer.breakdown.member.name}"
                        receiverCoveredShortfall -> "Cash share + pool shortfall covered by ${receiver.breakdown.member.name}"
                        else -> "Extra Cash Pool share owed by ${payer.breakdown.member.name}"
                    }
                    SettlementChannel.DIRECT ->
                        "Share of Direct expenses paid by ${receiver.breakdown.member.name}"
                }
                transfers.add(
                    SettlementTransfer(
                        id = "${channel.name}_${payer.breakdown.member.id}_${receiver.breakdown.member.id}_$amount",
                        channel = channel,
                        fromMember = payer.breakdown.member,
                        toMember = receiver.breakdown.member,
                        amountPaise = amount,
                        reason = reason,
                        isFromPoolRefund = isPoolRefund,
                        fromBreakdown = payer.breakdown,
                        toBreakdown = receiver.breakdown
                    )
                )
            }
            payer.remainingPaise -= amount
            receiver.remainingPaise -= amount
            if (payer.remainingPaise == 0L) i++
            if (receiver.remainingPaise == 0L) j++
        }
        return transfers
    }
}
