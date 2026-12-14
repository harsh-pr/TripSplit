package com.tripsplit.app.domain

import org.junit.Assert.*
import org.junit.Test

class TripAccountingEngineTest {

    private val trip = TripModel(
        id = 1L,
        name = "Rishikesh & Varanasi",
        budgetPerPersonPaise = 1_500_000L, // ₹15,000
        onlinePerPersonPaise = 250_000L,  // ₹2,500
        cashPerPersonPaise = 250_000L,    // ₹2,500
        status = TripStatus.ACTIVE,
        createdAt = 1000L
    )

    private val members = listOf(
        MemberModel(1L, 1L, "You", "you@okicici", MemberRole.ONLINE_CUSTODIAN, isPrimaryUser = true),
        MemberModel(2L, 1L, "Aman", "aman@okaxis", MemberRole.CASH_CUSTODIAN, isPrimaryUser = false),
        MemberModel(3L, 1L, "Riya", "riya@ybl", MemberRole.MEMBER, isPrimaryUser = false),
        MemberModel(4L, 1L, "Kabir", "kabir@paytm", MemberRole.MEMBER, isPrimaryUser = false)
    )

    private val pools = listOf(
        PoolModel(10L, 1L, PoolType.ONLINE, custodianMemberId = 1L, initialTotalPaise = 1_000_000L), // ₹10,000
        PoolModel(20L, 1L, PoolType.CASH, custodianMemberId = 2L, initialTotalPaise = 1_000_000L)    // ₹10,000
    )

    @Test
    fun `subset split 3 of 4 excludes fourth member completely`() {
        val expense = ExpenseModel(
            id = 100L, tripId = 1L, expenseType = ExpenseType.COMMON, splitMode = SplitMode.EQUAL,
            amountPaise = 90_000L, title = "Boat Ride", merchant = "", upiRefId = "", paymentApp = "GPay",
            category = ExpenseCategory.ACTIVITIES, paymentSource = PaymentSource.ONLINE_POOL,
            paidFromPoolId = 10L, paidByMemberId = null, imagePath = null, occurredAt = 2000L,
            source = ExpenseSource.SHARE
        )
        val splitMap = SplitCalculator.calculateEqualSplits(90_000L, listOf(1L, 2L, 3L))
        val splitEntities = splitMap.map { (mId, share) ->
            ExpenseSplitModel(mId, 100L, mId, share, false)
        }

        val summary = TripAccountingEngine.computeTripSummary(
            trip, members, pools, emptyList(), listOf(expense), splitEntities
        )

        val byId = summary.memberSummaries.associateBy { it.member.id }
        assertEquals(30_000L, byId[1L]?.totalCommonSharePaise)
        assertEquals(30_000L, byId[2L]?.totalCommonSharePaise)
        assertEquals(30_000L, byId[3L]?.totalCommonSharePaise)
        assertEquals(0L, byId[4L]?.totalCommonSharePaise)
        assertEquals(500_000L, byId[4L]?.netSettlementBalancePaise)
        assertEquals(910_000L, summary.onlinePool?.remainingPaise)
    }

    @Test
    fun `pin one person at 200 out of 1000 auto splits remaining 800 among 3`() {
        val result = SplitCalculator.calculateCustomSplits(
            totalPaise = 100_000L,
            entries = listOf(
                CustomSplitEntry(1L, included = true, lockedAmountPaise = null),
                CustomSplitEntry(2L, included = true, lockedAmountPaise = null),
                CustomSplitEntry(3L, included = true, lockedAmountPaise = null),
                CustomSplitEntry(4L, included = true, lockedAmountPaise = 20_000L)
            )
        )
        assertTrue(result is SplitCalculationResult.Success)
        val splits = (result as SplitCalculationResult.Success).splits
        assertEquals(20_000L, splits[4L])
        assertEquals(26_667L, splits[1L])
        assertEquals(26_667L, splits[2L])
        assertEquals(26_666L, splits[3L])
        assertEquals(100_000L, splits.values.sum())
    }

    @Test
    fun `personal direct vs personal from pool and 15k budget summary`() {
        val commonOnline = ExpenseModel(
            id = 1L, tripId = 1L, expenseType = ExpenseType.COMMON, splitMode = SplitMode.EQUAL,
            amountPaise = 400_000L, title = "Train Tickets", merchant = "IRCTC", upiRefId = "", paymentApp = "GPay",
            category = ExpenseCategory.TRAVEL, paymentSource = PaymentSource.ONLINE_POOL,
            paidFromPoolId = 10L, paidByMemberId = null, imagePath = null, occurredAt = 2000L,
            source = ExpenseSource.SHARE
        )
        val personalDirect = ExpenseModel(
            id = 2L, tripId = 1L, expenseType = ExpenseType.PERSONAL, splitMode = SplitMode.PERSONAL,
            amountPaise = 150_000L, title = "Jacket", merchant = "", upiRefId = "", paymentApp = "",
            category = ExpenseCategory.SHOPPING, paymentSource = PaymentSource.DIRECT,
            paidFromPoolId = null, paidByMemberId = 1L, imagePath = null, occurredAt = 3000L,
            source = ExpenseSource.MANUAL
        )
        val personalFromPool = ExpenseModel(
            id = 3L, tripId = 1L, expenseType = ExpenseType.PERSONAL, splitMode = SplitMode.PERSONAL,
            amountPaise = 30_000L, title = "Solo Coffee", merchant = "", upiRefId = "", paymentApp = "Paytm",
            category = ExpenseCategory.FOOD, paymentSource = PaymentSource.ONLINE_POOL,
            paidFromPoolId = 10L, paidByMemberId = null, imagePath = null, occurredAt = 4000L,
            source = ExpenseSource.SHARE
        )

        val splits = listOf(
            ExpenseSplitModel(1L, 1L, 1L, 100_000L, false),
            ExpenseSplitModel(2L, 1L, 2L, 100_000L, false),
            ExpenseSplitModel(3L, 1L, 3L, 100_000L, false),
            ExpenseSplitModel(4L, 1L, 4L, 100_000L, false),
            ExpenseSplitModel(5L, 2L, 1L, 150_000L, true),
            ExpenseSplitModel(6L, 3L, 1L, 30_000L, true)
        )

        val summary = TripAccountingEngine.computeTripSummary(
            trip, members, pools, emptyList(),
            listOf(commonOnline, personalDirect, personalFromPool),
            splits
        )

        // Online pool spent 4000 + 300 = 4300 => 5700 left
        assertEquals(570_000L, summary.onlinePool?.remainingPaise)

        val my = summary.mySummary!!
        assertFalse(my.hasCashExpenseData)
        assertEquals(1_000_000L, my.myPersonalBudgetCapPaise) // ₹10,000
        assertEquals(180_000L, my.myPersonalSpendPaise)       // ₹1,500 + ₹300
        assertEquals(820_000L, my.myPersonalBudgetRemainingPaise) // ₹8,200 left of ₹10k
        assertEquals(100_000L, my.myCommonOnlineSharePaise)
        assertEquals(120_000L, my.myOnlineLeftInPoolPaise)    // ₹2,500 - ₹1,000 common - ₹300 solo coffee
        assertEquals(250_000L, my.myCashLeftInPoolPaise)      // ₹2,500 - ₹0
        assertEquals(370_000L, my.myTotalLeftInPoolPaise)     // ₹3,700 total left in pools
        assertEquals(280_000L, my.myTotalLoggedSpendPaise)     // ₹1,000 + ₹1,800
        assertEquals(530_000L, my.myTotalWithUnloggedCashPaise) // + ₹2,500 unlogged cash

        // Check settlement math sums cleanly: friends each owed ₹4,000, You owed ₹3,700 (₹4,000 - ₹300 solo coffee from pool)
        val byId = summary.memberSummaries.associateBy { it.member.id }
        assertEquals(370_000L, byId[1L]?.netSettlementBalancePaise)
        assertEquals(400_000L, byId[2L]?.netSettlementBalancePaise)
        assertEquals(400_000L, byId[3L]?.netSettlementBalancePaise)
        assertEquals(400_000L, byId[4L]?.netSettlementBalancePaise)
        assertEquals(0L, summary.memberSummaries.sumOf { it.finalAdjustmentPaise })
    }

    @Test
    fun `mid trip single custodian top up and cash expenses settle accurately`() {
        val topUp = PoolTopUpModel(
            id = 1L, tripId = 1L, poolId = 10L, amountPaise = 400_000L, // You added ₹4,000 extra
            fundedByMemberId = 1L, note = "Extra online", createdAt = 1500L
        )
        val onlineExp = ExpenseModel(
            id = 1L, tripId = 1L, expenseType = ExpenseType.COMMON, splitMode = SplitMode.EQUAL,
            amountPaise = 1_400_000L, title = "Hotel Stay", merchant = "Zostel", upiRefId = "", paymentApp = "GPay",
            category = ExpenseCategory.STAY, paymentSource = PaymentSource.ONLINE_POOL,
            paidFromPoolId = 10L, paidByMemberId = null, imagePath = null, occurredAt = 2000L,
            source = ExpenseSource.SHARE
        )
        val cashExp = ExpenseModel(
            id = 2L, tripId = 1L, expenseType = ExpenseType.COMMON, splitMode = SplitMode.EQUAL,
            amountPaise = 1_000_000L, title = "Local Cabs & Food", merchant = "", upiRefId = "", paymentApp = "",
            category = ExpenseCategory.LOCAL_TRANSPORT, paymentSource = PaymentSource.CASH_POOL,
            paidFromPoolId = 20L, paidByMemberId = null, imagePath = null, occurredAt = 3000L,
            source = ExpenseSource.MANUAL
        )
        val splits = listOf(
            ExpenseSplitModel(1L, 1L, 1L, 350_000L, false),
            ExpenseSplitModel(2L, 1L, 2L, 350_000L, false),
            ExpenseSplitModel(3L, 1L, 3L, 350_000L, false),
            ExpenseSplitModel(4L, 1L, 4L, 350_000L, false),
            ExpenseSplitModel(5L, 2L, 1L, 250_000L, false),
            ExpenseSplitModel(6L, 2L, 2L, 250_000L, false),
            ExpenseSplitModel(7L, 2L, 3L, 250_000L, false),
            ExpenseSplitModel(8L, 2L, 4L, 250_000L, false)
        )

        val summary = TripAccountingEngine.computeTripSummary(
            trip, members, pools, listOf(topUp), listOf(onlineExp, cashExp), splits
        )

        assertEquals(0L, summary.onlinePool?.remainingPaise)
        assertEquals(0L, summary.cashPool?.remainingPaise)
        assertTrue(summary.mySummary!!.hasCashExpenseData)
        assertEquals(600_000L, summary.mySummary!!.myTotalLoggedSpendPaise) // ₹3,500 + ₹2,500 = ₹6,000

        // Friends 2,3,4 each owe ₹1,000 to You (who funded ₹4,000 extra)
        assertEquals(3, summary.transfers.size)
        assertTrue(summary.transfers.all { it.toMember.id == 1L && it.amountPaise == 100_000L })
    }

    @Test
    fun `pool removal, unequal member initial contributions, and personal pool adjustments calculate accurately`() {
        val customMembers = listOf(
            MemberModel(
                id = 1L, tripId = 1L, name = "You", upiId = "", role = MemberRole.ONLINE_CUSTODIAN,
                isPrimaryUser = true, initialOnlineContributionPaise = 250_000L, initialCashContributionPaise = 250_000L
            ),
            MemberModel(
                id = 2L, tripId = 1L, name = "Aman", upiId = "", role = MemberRole.CASH_CUSTODIAN,
                isPrimaryUser = false, initialOnlineContributionPaise = 300_000L, initialCashContributionPaise = 200_000L
            )
        )
        val customPools = listOf(
            PoolModel(10L, 1L, PoolType.ONLINE, 1L, initialTotalPaise = 550_000L),
            PoolModel(20L, 1L, PoolType.CASH, 2L, initialTotalPaise = 450_000L)
        )
        // Remove ₹1,000 equally from Online pool (-₹500 each) + Add ₹2,000 to Personal wallet
        val removal = PoolTopUpModel(
            id = 1L, tripId = 1L, poolId = 10L, amountPaise = -100_000L,
            fundedByMemberId = null, note = "Returned extra", createdAt = 1500L
        )
        val personalAdjustments = listOf(
            PersonalAdjustmentModel(1L, 1L, 200_000L, "Added shopping cash", 1600L),
            PersonalAdjustmentModel(2L, 1L, -50_000L, "Kept aside", 1700L)
        )

        val summary = TripAccountingEngine.computeTripSummary(
            trip = trip,
            members = customMembers,
            pools = customPools,
            topUps = listOf(removal),
            expenses = emptyList(),
            splits = emptyList(),
            personalAdjustments = personalAdjustments
        )

        assertEquals(450_000L, summary.onlinePool?.remainingPaise)
        assertEquals(450_000L, summary.cashPool?.remainingPaise)
        val byId = summary.memberSummaries.associateBy { it.member.id }
        assertEquals(450_000L, byId[1L]?.totalContributedPaise) // 5000 - 500
        assertEquals(450_000L, byId[2L]?.totalContributedPaise) // 5000 - 500
        assertEquals(0L, summary.memberSummaries.sumOf { it.finalAdjustmentPaise })

        val my = summary.mySummary!!
        // Base 10,000 + 2,000 - 500 = 11,500 personal cap; Base 15,000 + 1,500 = 16,500 total budget
        assertEquals(1_150_000L, my.myPersonalBudgetCapPaise)
        assertEquals(1_650_000L, my.totalBudgetPaise)
        assertEquals(200_000L, my.myOnlineLeftInPoolPaise) // 2500 - 500
    }

    @Test
    fun `multi member subset top up splits only among selected participants`() {
        val subsetTopUp = PoolTopUpModel(
            id = 2L, tripId = 1L, poolId = 10L, amountPaise = 300_000L, // ₹3,000 funded by 3 of 4
            fundedByMemberId = null, fundedByMemberIds = listOf(1L, 2L, 3L),
            note = "3 friends added", createdAt = 1500L
        )
        val summary = TripAccountingEngine.computeTripSummary(
            trip = trip, members = members, pools = pools,
            topUps = listOf(subsetTopUp), expenses = emptyList(), splits = emptyList()
        )
        val byId = summary.memberSummaries.associateBy { it.member.id }
        assertEquals(600_000L, byId[1L]?.totalContributedPaise) // 5000 + 1000
        assertEquals(600_000L, byId[2L]?.totalContributedPaise)
        assertEquals(600_000L, byId[3L]?.totalContributedPaise)
        assertEquals(500_000L, byId[4L]?.totalContributedPaise) // untouched
        assertEquals(1_300_000L, summary.onlinePool?.remainingPaise)
    }

    @Test
    fun `online and cash pools settle independently without cross-netting`() {
        val onlineExp = ExpenseModel(
            id = 10L, tripId = 1L, expenseType = ExpenseType.COMMON, splitMode = SplitMode.CUSTOM,
            amountPaise = 737_500L, title = "Online bookings", merchant = "", upiRefId = "", paymentApp = "GPay",
            category = ExpenseCategory.STAY, paymentSource = PaymentSource.ONLINE_POOL,
            paidFromPoolId = 10L, paidByMemberId = null, imagePath = null, occurredAt = 2000L,
            source = ExpenseSource.MANUAL
        )
        val cashExp = ExpenseModel(
            id = 11L, tripId = 1L, expenseType = ExpenseType.COMMON, splitMode = SplitMode.CUSTOM,
            amountPaise = 812_500L, title = "Cash expenses", merchant = "", upiRefId = "", paymentApp = "",
            category = ExpenseCategory.FOOD, paymentSource = PaymentSource.CASH_POOL,
            paidFromPoolId = 20L, paidByMemberId = null, imagePath = null, occurredAt = 3000L,
            source = ExpenseSource.MANUAL
        )
        val splits = listOf(
            // Online pool (₹2,500 each initial): You=₹2,500, Aman=₹1,875, Riya=₹1,250, Kabir=₹1,750
            ExpenseSplitModel(1L, 10L, 1L, 250_000L, true),
            ExpenseSplitModel(2L, 10L, 2L, 187_500L, true),
            ExpenseSplitModel(3L, 10L, 3L, 125_000L, true),
            ExpenseSplitModel(4L, 10L, 4L, 175_000L, true),
            // Cash pool (₹2,500 each initial): You=₹1,250, Aman=₹2,500, Riya=₹2,500, Kabir=₹1,875
            ExpenseSplitModel(5L, 11L, 1L, 125_000L, true),
            ExpenseSplitModel(6L, 11L, 2L, 250_000L, true),
            ExpenseSplitModel(7L, 11L, 3L, 250_000L, true),
            ExpenseSplitModel(8L, 11L, 4L, 187_500L, true)
        )

        val summary = TripAccountingEngine.computeTripSummary(
            trip = trip,
            members = members,
            pools = pools,
            topUps = emptyList(),
            expenses = listOf(onlineExp, cashExp),
            splits = splits
        )

        // Online Pool: ₹2,625 left held by You -> sent to Riya ₹1,250, Kabir ₹750, Aman ₹625
        assertEquals(262_500L, summary.onlinePool?.remainingPaise)
        assertEquals(3, summary.onlineTransfers.size)
        assertTrue(summary.onlineTransfers.all { it.channel == SettlementChannel.ONLINE_POOL && it.fromMember.id == 1L })
        assertEquals(125_000L, summary.onlineTransfers.first { it.toMember.id == 3L }.amountPaise)
        assertEquals(75_000L, summary.onlineTransfers.first { it.toMember.id == 4L }.amountPaise)
        assertEquals(62_500L, summary.onlineTransfers.first { it.toMember.id == 2L }.amountPaise)

        // Check breakdown attached to a transfer
        val toRiya = summary.onlineTransfers.first { it.toMember.id == 3L }
        assertEquals(125_000L, toRiya.toBreakdown?.personalNetPaise)
        assertEquals(0L, toRiya.fromBreakdown?.personalNetPaise)
        assertEquals(262_500L, toRiya.fromBreakdown?.poolHeldPaise)
        assertEquals(-262_500L, toRiya.fromBreakdown?.finalAdjustmentPaise)

        // Cash Pool: ₹1,875 left held by Aman -> sent to You ₹1,250 and Kabir ₹625 (Riya used 100%, so 0)
        assertEquals(187_500L, summary.cashPool?.remainingPaise)
        assertEquals(2, summary.cashTransfers.size)
        assertTrue(summary.cashTransfers.all { it.channel == SettlementChannel.CASH_POOL && it.fromMember.id == 2L })
        assertEquals(125_000L, summary.cashTransfers.first { it.toMember.id == 1L }.amountPaise)
        assertEquals(62_500L, summary.cashTransfers.first { it.toMember.id == 4L }.amountPaise)
        assertEquals(0L, summary.cashMemberBreakdowns.first { it.member.id == 3L }.finalAdjustmentPaise)
    }

    @Test
    fun `member overspending their own online pool share owes extra back alongside custodian refund`() {
        val onlineExp = ExpenseModel(
            id = 20L, tripId = 1L, expenseType = ExpenseType.COMMON, splitMode = SplitMode.CUSTOM,
            amountPaise = 700_000L, title = "Rafting & zip", merchant = "", upiRefId = "", paymentApp = "GPay",
            category = ExpenseCategory.ACTIVITIES, paymentSource = PaymentSource.ONLINE_POOL,
            paidFromPoolId = 10L, paidByMemberId = null, imagePath = null, occurredAt = 4000L,
            source = ExpenseSource.MANUAL
        )
        // Initial ₹2,500 each: You used ₹2,500, Aman used ₹1,000 (+₹1,500), Riya used ₹3,500 (-₹1,000), Kabir used ₹0 (+₹2,500)
        val splits = listOf(
            ExpenseSplitModel(1L, 20L, 1L, 250_000L, true),
            ExpenseSplitModel(2L, 20L, 2L, 100_000L, true),
            ExpenseSplitModel(3L, 20L, 3L, 350_000L, true)
        )

        val summary = TripAccountingEngine.computeTripSummary(
            trip = trip, members = members, pools = pools,
            topUps = emptyList(), expenses = listOf(onlineExp), splits = splits
        )

        val onlineBreakdowns = summary.onlineMemberBreakdowns.associateBy { it.member.id }
        assertEquals(-300_000L, onlineBreakdowns[1L]?.finalAdjustmentPaise) // pays ₹3,000 left in Online Pool
        assertEquals(150_000L, onlineBreakdowns[2L]?.finalAdjustmentPaise)  // receives ₹1,500
        assertEquals(-100_000L, onlineBreakdowns[3L]?.finalAdjustmentPaise) // owes ₹1,000 extra spent from pool
        assertEquals(250_000L, onlineBreakdowns[4L]?.finalAdjustmentPaise)  // receives ₹2,500 back
        assertEquals(0L, summary.onlineMemberBreakdowns.sumOf { it.finalAdjustmentPaise })
        assertEquals(400_000L, summary.onlineTransfers.sumOf { it.amountPaise })
    }

    @Test
    fun `marking settlement payments paid settles balances live until all reach zero`() {
        val onlineExp = ExpenseModel(
            id = 30L, tripId = 1L, expenseType = ExpenseType.COMMON, splitMode = SplitMode.EQUAL,
            amountPaise = 400_000L, title = "Hotel", merchant = "", upiRefId = "", paymentApp = "GPay",
            category = ExpenseCategory.STAY, paymentSource = PaymentSource.ONLINE_POOL,
            paidFromPoolId = 10L, paidByMemberId = null, imagePath = null, occurredAt = 2000L,
            source = ExpenseSource.MANUAL
        )
        val cashExp = ExpenseModel(
            id = 31L, tripId = 1L, expenseType = ExpenseType.COMMON, splitMode = SplitMode.EQUAL,
            amountPaise = 400_000L, title = "Auto", merchant = "", upiRefId = "", paymentApp = "",
            category = ExpenseCategory.LOCAL_TRANSPORT, paymentSource = PaymentSource.CASH_POOL,
            paidFromPoolId = 20L, paidByMemberId = null, imagePath = null, occurredAt = 3000L,
            source = ExpenseSource.MANUAL
        )
        val splits = listOf(
            ExpenseSplitModel(1L, 30L, 1L, 100_000L, false),
            ExpenseSplitModel(2L, 30L, 2L, 100_000L, false),
            ExpenseSplitModel(3L, 30L, 3L, 100_000L, false),
            ExpenseSplitModel(4L, 30L, 4L, 100_000L, false),
            ExpenseSplitModel(5L, 31L, 1L, 100_000L, false),
            ExpenseSplitModel(6L, 31L, 2L, 100_000L, false),
            ExpenseSplitModel(7L, 31L, 3L, 100_000L, false),
            ExpenseSplitModel(8L, 31L, 4L, 100_000L, false)
        )

        // Initial: You refund ₹1,500 x3 Online; Aman refunds ₹1,500 x3 Cash
        val initial = TripAccountingEngine.computeTripSummary(
            trip, members, pools, emptyList(), listOf(onlineExp, cashExp), splits
        )
        assertEquals(6, initial.transfers.size)
        assertEquals(900_000L, initial.totalPendingSettlementPaise)

        // Step 1: Mark 1 Online refund (You -> Aman ₹1,500) as Paid
        val p1 = SettlementPaymentModel(
            recordKey = "ONLINE_POOL_1_2_150000_1",
            tripId = 1L,
            channel = SettlementChannel.ONLINE_POOL,
            fromMemberId = 1L,
            toMemberId = 2L,
            amountPaise = 150_000L,
            settledAt = 5000L
        )
        val afterPartial = TripAccountingEngine.computeTripSummary(
            trip, members, pools, emptyList(), listOf(onlineExp, cashExp), splits,
            settlementPayments = listOf(p1)
        )
        assertEquals(5, afterPartial.transfers.size)
        assertEquals(750_000L, afterPartial.totalPendingSettlementPaise)
        assertEquals(0L, afterPartial.onlineMemberBreakdowns.first { it.member.id == 2L }.finalAdjustmentPaise)
        assertEquals(-300_000L, afterPartial.onlineMemberBreakdowns.first { it.member.id == 1L }.finalAdjustmentPaise)

        // Step 2: Mark all remaining transfers Paid
        val remainingPayments = afterPartial.transfers.mapIndexed { idx, t ->
            SettlementPaymentModel(
                recordKey = "${t.id}_${6000 + idx}",
                tripId = 1L,
                channel = t.channel,
                fromMemberId = t.fromMember.id,
                toMemberId = t.toMember.id,
                amountPaise = t.amountPaise,
                settledAt = 6000L + idx
            )
        }
        val allSettled = TripAccountingEngine.computeTripSummary(
            trip, members, pools, emptyList(), listOf(onlineExp, cashExp), splits,
            settlementPayments = listOf(p1) + remainingPayments
        )
        assertTrue(allSettled.transfers.isEmpty())
        assertEquals(0L, allSettled.totalPendingSettlementPaise)
        assertEquals(900_000L, allSettled.totalSettledPaise)
        assertTrue(allSettled.onlineMemberBreakdowns.all { it.finalAdjustmentPaise == 0L })
        assertTrue(allSettled.cashMemberBreakdowns.all { it.finalAdjustmentPaise == 0L })
        assertTrue(allSettled.memberSummaries.all { it.finalAdjustmentPaise == 0L })
    }

    @Test
    fun `parseTransferKey handles both legacy and timestamped settlement keys`() {
        val legacy = TripAccountingEngine.parseTransferKey("CASH_POOL_2_4_62500")
        assertNotNull(legacy)
        assertEquals(SettlementChannel.CASH_POOL, legacy!!.channel)
        assertEquals(2L, legacy.fromMemberId)
        assertEquals(4L, legacy.toMemberId)
        assertEquals(62_500L, legacy.amountPaise)

        val timestamped = TripAccountingEngine.parseTransferKey("ONLINE_POOL_1_3_125000_1765000000000")
        assertNotNull(timestamped)
        assertEquals(SettlementChannel.ONLINE_POOL, timestamped!!.channel)
        assertEquals(1L, timestamped.fromMemberId)
        assertEquals(3L, timestamped.toMemberId)
        assertEquals(125_000L, timestamped.amountPaise)
    }
}
