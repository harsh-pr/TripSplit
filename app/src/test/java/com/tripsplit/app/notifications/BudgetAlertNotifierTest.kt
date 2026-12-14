package com.tripsplit.app.notifications

import com.tripsplit.app.domain.MemberModel
import com.tripsplit.app.domain.MemberRole
import com.tripsplit.app.domain.MyTripSummary
import com.tripsplit.app.domain.PoolModel
import com.tripsplit.app.domain.PoolSummary
import com.tripsplit.app.domain.PoolType
import com.tripsplit.app.domain.TripAccountingSummary
import com.tripsplit.app.domain.TripModel
import com.tripsplit.app.domain.TripStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BudgetAlertNotifierTest {

    private fun sampleSummary(
        onlineFundedPaise: Long = 1_000_000L,
        onlineRemainingPaise: Long = 45_000L,
        cashFundedPaise: Long = 1_000_000L,
        cashRemainingPaise: Long = 80_000L,
        totalBudgetPaise: Long = 1_500_000L,
        remainingOverallPaise: Long = 120_000L
    ): TripAccountingSummary {
        val me = MemberModel(
            id = 1L,
            tripId = 1L,
            name = "Harsh",
            upiId = "",
            role = MemberRole.ONLINE_CUSTODIAN,
            isPrimaryUser = true,
            initialOnlineContributionPaise = 250_000L,
            initialCashContributionPaise = 250_000L
        )
        val trip = TripModel(
            id = 1L,
            name = "Rishikesh",
            budgetPerPersonPaise = totalBudgetPaise,
            onlinePerPersonPaise = 250_000L,
            cashPerPersonPaise = 250_000L,
            status = TripStatus.ACTIVE,
            createdAt = 1_700_000_000_000L
        )
        val onlinePool = PoolSummary(
            pool = PoolModel(
                id = 10L,
                tripId = 1L,
                type = PoolType.ONLINE,
                custodianMemberId = 1L,
                initialTotalPaise = onlineFundedPaise
            ),
            custodianName = "Harsh",
            initialPaise = onlineFundedPaise,
            topUpsPaise = 0L,
            commonSpentPaise = onlineFundedPaise - onlineRemainingPaise,
            personalSpentPaise = 0L,
            remainingPaise = onlineRemainingPaise
        )
        val cashPool = PoolSummary(
            pool = PoolModel(
                id = 11L,
                tripId = 1L,
                type = PoolType.CASH,
                custodianMemberId = 1L,
                initialTotalPaise = cashFundedPaise
            ),
            custodianName = "Harsh",
            initialPaise = cashFundedPaise,
            topUpsPaise = 0L,
            commonSpentPaise = cashFundedPaise - cashRemainingPaise,
            personalSpentPaise = 0L,
            remainingPaise = cashRemainingPaise
        )
        val loggedSpend = totalBudgetPaise - remainingOverallPaise
        val mySummary = MyTripSummary(
            primaryMember = me,
            baseBudgetPaise = totalBudgetPaise,
            personalPoolAdjustmentPaise = 0L,
            myInitialOnlinePaise = 250_000L,
            myInitialCashPaise = 250_000L,
            myOnlineTopUpsPaise = 0L,
            myCashTopUpsPaise = 0L,
            myPersonalBudgetCapPaise = totalBudgetPaise - 500_000L,
            myCommonOnlineSharePaise = loggedSpend,
            myCommonCashSharePaise = 0L,
            myCommonDirectSharePaise = 0L,
            myPersonalSpendPaise = 0L,
            myOnlineLeftInPoolPaise = 250_000L,
            myCashLeftInPoolPaise = 250_000L,
            hasCashExpenseData = true,
            unloggedCashContributionPaise = 0L
        )
        return TripAccountingSummary(
            trip = trip,
            members = listOf(me),
            onlinePool = onlinePool,
            cashPool = cashPool,
            memberSummaries = emptyList(),
            mySummary = mySummary,
            totalCommonSpentPaise = onlinePool.commonSpentPaise + cashPool.commonSpentPaise,
            totalPersonalSpentPaise = 0L
        )
    }

    @Test
    fun collectCandidates_tracksOnlineCashAndTotalBudget() {
        val candidates = BudgetAlertNotifier.collectCandidates(sampleSummary())
        assertEquals(3, candidates.size)
        assertTrue(candidates.all { it.shouldMonitor })
        assertEquals(45_000L, candidates[0].remainingPaise)
        assertEquals(80_000L, candidates[1].remainingPaise)
        assertEquals(120_000L, candidates[2].remainingPaise)
    }

    @Test
    fun collectCandidates_disablesMonitoringWhenFundedAmountIsZero() {
        val candidates = BudgetAlertNotifier.collectCandidates(
            sampleSummary(
                onlineFundedPaise = 0L,
                onlineRemainingPaise = 0L,
                cashFundedPaise = 500_000L,
                cashRemainingPaise = 20_000L,
                totalBudgetPaise = 0L,
                remainingOverallPaise = 0L
            )
        )
        assertFalse(candidates[0].shouldMonitor)
        assertTrue(candidates[1].shouldMonitor)
        assertFalse(candidates[2].shouldMonitor)
    }

    @Test
    fun evaluateLowBalanceAlerts_firesOnceThenResetsAboveThreshold() {
        val state = mutableMapOf<String, Boolean>()
        val underThreshold = listOf(
            LowBalanceCandidate("online", "Online Pool", 40_000L, true),
            LowBalanceCandidate("cash", "Cash Pool", 60_000L, true)
        )

        val firstPass = BudgetAlertNotifier.evaluateLowBalanceAlerts(
            candidates = underThreshold,
            wasAlreadyAlerted = { state[it] == true },
            setAlerted = { key, value -> state[key] = value }
        )
        assertEquals(listOf("online"), firstPass.map { it.key })
        assertTrue(state["online"] == true)

        val repeatPass = BudgetAlertNotifier.evaluateLowBalanceAlerts(
            candidates = underThreshold,
            wasAlreadyAlerted = { state[it] == true },
            setAlerted = { key, value -> state[key] = value }
        )
        assertTrue(repeatPass.isEmpty())

        val toppedUp = listOf(
            LowBalanceCandidate("online", "Online Pool", 150_000L, true),
            LowBalanceCandidate("cash", "Cash Pool", 60_000L, true)
        )
        val toppedUpPass = BudgetAlertNotifier.evaluateLowBalanceAlerts(
            candidates = toppedUp,
            wasAlreadyAlerted = { state[it] == true },
            setAlerted = { key, value -> state[key] = value }
        )
        assertTrue(toppedUpPass.isEmpty())
        assertFalse(state["online"] == true)

        val droppedAgain = listOf(
            LowBalanceCandidate("online", "Online Pool", 49_999L, true),
            LowBalanceCandidate("cash", "Cash Pool", 50_000L, true)
        )
        val reTriggered = BudgetAlertNotifier.evaluateLowBalanceAlerts(
            candidates = droppedAgain,
            wasAlreadyAlerted = { state[it] == true },
            setAlerted = { key, value -> state[key] = value }
        )
        assertEquals(listOf("online"), reTriggered.map { it.key })
    }

    @Test
    fun formatAlertNotification_mentionsBeCarefulAndTopUp() {
        val (title, body) = BudgetAlertNotifier.formatAlertNotification(
            tripName = "Rishikesh",
            triggered = listOf(
                LowBalanceCandidate("online", "Online Pool", 35_000L, true),
                LowBalanceCandidate("total", "Your Total Budget", 42_000L, true)
            )
        )
        assertTrue(title.contains("Rishikesh"))
        assertTrue(body.contains("Be careful", ignoreCase = true))
        assertTrue(body.contains("top up", ignoreCase = true))
        assertTrue(body.contains("Online Pool"))
        assertTrue(body.contains("Your Total Budget"))
    }
}
