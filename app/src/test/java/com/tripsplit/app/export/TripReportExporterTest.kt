package com.tripsplit.app.export

import com.tripsplit.app.domain.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TripReportExporterTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    private val trip = TripModel(
        id = 1L,
        name = "Rishikesh",
        budgetPerPersonPaise = 1_500_000L,
        onlinePerPersonPaise = 250_000L,
        cashPerPersonPaise = 250_000L,
        status = TripStatus.ACTIVE,
        createdAt = 1_765_000_000_000L
    )

    private val members = listOf(
        MemberModel(1L, 1L, "Harsh", "harsh@okicici", MemberRole.ONLINE_CUSTODIAN, isPrimaryUser = true, 250_000L, 250_000L),
        MemberModel(2L, 1L, "Sanjeev", "sanjeev@ybl", MemberRole.CASH_CUSTODIAN, isPrimaryUser = false, 250_000L, 250_000L)
    )

    private val pools = listOf(
        PoolModel(10L, 1L, PoolType.ONLINE, 1L, 500_000L),
        PoolModel(20L, 1L, PoolType.CASH, 2L, 500_000L)
    )

    @Test
    fun `common share message includes adjustments and skips already-paid transfers`() {
        val topUps = listOf(
            PoolTopUpModel(1L, 1L, 10L, 100_000L, 1L, listOf(1L), "Extra online", 1_765_001_000_000L)
        )
        val onlineExp = ExpenseModel(
            id = 1L, tripId = 1L, expenseType = ExpenseType.COMMON, splitMode = SplitMode.CUSTOM,
            amountPaise = 300_000L, title = "Rafting", merchant = "River", upiRefId = "", paymentApp = "GPay",
            category = ExpenseCategory.ACTIVITIES, paymentSource = PaymentSource.ONLINE_POOL,
            paidFromPoolId = 10L, paidByMemberId = null, imagePath = null, occurredAt = 1_765_002_000_000L,
            source = ExpenseSource.MANUAL
        )
        val cashExp = ExpenseModel(
            id = 2L, tripId = 1L, expenseType = ExpenseType.COMMON, splitMode = SplitMode.CUSTOM,
            amountPaise = 200_000L, title = "Cafe", merchant = "Chotiwala", upiRefId = "", paymentApp = "",
            category = ExpenseCategory.FOOD, paymentSource = PaymentSource.CASH_POOL,
            paidFromPoolId = 20L, paidByMemberId = null, imagePath = null, occurredAt = 1_765_003_000_000L,
            source = ExpenseSource.MANUAL
        )
        val splits = listOf(
            ExpenseSplitModel(1L, 1L, 1L, 150_000L, true),
            ExpenseSplitModel(2L, 1L, 2L, 150_000L, true),
            ExpenseSplitModel(3L, 2L, 1L, 50_000L, true),
            ExpenseSplitModel(4L, 2L, 2L, 150_000L, true)
        )

        val summary = TripAccountingEngine.computeTripSummary(
            trip, members, pools, topUps, listOf(onlineExp, cashExp), splits
        )
        assertEquals(2, summary.transfers.size)

        // Mark online transfer paid so only cash unpaid transfer remains
        val onlineTransferId = summary.onlineTransfers.first().id
        val msg = TripReportExporter.buildCommonShareMessage(
            summary = summary,
            topUps = topUps,
            settledMap = mapOf(onlineTransferId to true)
        )

        assertTrue(msg.contains("Total Common Spent: ₹5,000"))
        assertTrue(msg.contains("Pool Added/Removed Later"))
        assertTrue(msg.contains("Unpaid Settlements (1 pending, 1 paid)"))
        assertTrue(msg.contains("Cash Pool:"))
        assertFalse(msg.contains("Online Pool:"))
    }

    @Test
    fun `personal share message reports separate personal budget and adjustments`() {
        val personalAdj = listOf(
            PersonalAdjustmentModel(1L, 1L, 100_000L, "Shopping extra", 1_765_001_000_000L)
        )
        val personalExpenses = listOf(
            ExpenseModel(
                id = 5L, tripId = 1L, expenseType = ExpenseType.PERSONAL, splitMode = SplitMode.PERSONAL,
                amountPaise = 120_000L, title = "Souvenirs", merchant = "Market", upiRefId = "",
                paymentApp = "GPay", category = ExpenseCategory.SHOPPING, paymentSource = PaymentSource.DIRECT,
                paidFromPoolId = null, paidByMemberId = 1L, imagePath = null, occurredAt = 1_765_004_000_000L,
                source = ExpenseSource.MANUAL
            ),
            ExpenseModel(
                id = 6L, tripId = 1L, expenseType = ExpenseType.PERSONAL, splitMode = SplitMode.PERSONAL,
                amountPaise = 30_000L, title = "Tea", merchant = "Stall", upiRefId = "",
                paymentApp = "Cash", category = ExpenseCategory.FOOD, paymentSource = PaymentSource.DIRECT,
                paidFromPoolId = null, paidByMemberId = 1L, imagePath = null, occurredAt = 1_765_005_000_000L,
                source = ExpenseSource.MANUAL
            )
        )

        val summary = TripAccountingEngine.computeTripSummary(
            trip, members, pools, emptyList(), personalExpenses, emptyList(), personalAdj
        )

        val msg = TripReportExporter.buildPersonalShareMessage(summary, personalExpenses, personalAdj)
        assertTrue(msg.contains("Personal Budget: ₹11,000"))
        assertTrue(msg.contains("Total Personal Spent: ₹1,500"))
        assertTrue(msg.contains("Online Personal: ₹1,200"))
        assertTrue(msg.contains("Cash Personal: ₹300"))
        assertTrue(msg.contains("Shopping extra"))
        assertTrue(msg.contains("Souvenirs: ₹1,200"))
    }

    @Test
    fun `compact receipt thumbnail preserves exact natural aspect ratio without stretching`() {
        val (shortW, shortH) = TripReportExporter.resolveReceiptPlacementDimensions(1080, 900)
        assertEquals(48f, shortW, 0.1f)
        assertEquals(40f, shortH, 0.1f)
        assertEquals(900f / 1080f, shortH / shortW, 0.01f)

        val (longW, longH) = TripReportExporter.resolveReceiptPlacementDimensions(1080, 2400)
        assertEquals(66f, longH, 0.1f)
        assertEquals(29.7f, longW, 0.2f)
        assertEquals(2400f / 1080f, longH / longW, 0.01f)
    }

    @Test
    fun `single pdf cache reuses unchanged file, deletes old duplicates, and replaces on update`() {
        val dir = tempFolder.newFolder("exports")
        val staleOld = File(dir, "Trip_1_OldName_Common.pdf").apply { writeText("old-name-pdf") }
        val legacy = File(dir, "Rishikesh_Common_Report.pdf").apply { writeText("legacy-pdf") }

        val plan1 = TripReportExporter.prepareSinglePdfCache(dir, 1L, "Rishikesh", TripReportExporter.PdfReportKind.COMMON, "hash_v1")
        assertTrue(plan1 is TripReportExporter.PdfCachePlan.Regenerate)
        val regen1 = plan1 as TripReportExporter.PdfCachePlan.Regenerate
        assertFalse(staleOld.exists())
        assertFalse(legacy.exists())

        regen1.tempFile.writeText("pdf-bytes-v1")
        val saved1 = TripReportExporter.commitGeneratedPdf(regen1)
        assertTrue(saved1.exists())
        assertEquals(1, dir.listFiles()?.count { it.extension == "pdf" })

        // Unchanged hash + rogue duplicate PDF for same trip => deletes rogue & reuses single current PDF
        val rogueDup = File(dir, "Trip_1_Duplicate_Common.pdf").apply { writeText("dup") }
        val plan2 = TripReportExporter.prepareSinglePdfCache(dir, 1L, "Rishikesh", TripReportExporter.PdfReportKind.COMMON, "hash_v1")
        assertTrue(plan2 is TripReportExporter.PdfCachePlan.Reuse)
        assertFalse(rogueDup.exists())
        assertEquals(saved1.absolutePath, (plan2 as TripReportExporter.PdfCachePlan.Reuse).file.absolutePath)
        assertEquals(1, dir.listFiles()?.count { it.extension == "pdf" })

        // Updated fingerprint => deletes old PDF and prepares fresh replacement so only 1 stays
        val plan3 = TripReportExporter.prepareSinglePdfCache(dir, 1L, "Rishikesh", TripReportExporter.PdfReportKind.COMMON, "hash_v2")
        assertTrue(plan3 is TripReportExporter.PdfCachePlan.Regenerate)
        assertFalse(saved1.exists())
        val regen3 = plan3 as TripReportExporter.PdfCachePlan.Regenerate
        regen3.tempFile.writeText("pdf-bytes-v2")
        TripReportExporter.commitGeneratedPdf(regen3)
        assertEquals(1, dir.listFiles()?.count { it.extension == "pdf" })
        assertEquals("pdf-bytes-v2", File(dir, "Trip_1_Rishikesh_Common.pdf").readText())
    }

    @Test
    fun `common fingerprint changes only when common inputs change`() {
        val summary = TripAccountingEngine.computeTripSummary(
            trip, members, pools, emptyList(), emptyList(), emptyList()
        )
        val baseHash = TripReportExporter.computeCommonPdfFingerprint(summary, emptyList(), emptyList(), emptyList(), emptyMap())
        val sameHash = TripReportExporter.computeCommonPdfFingerprint(summary, emptyList(), emptyList(), emptyList(), emptyMap())
        assertEquals(baseHash, sameHash)

        val paidHash = TripReportExporter.computeCommonPdfFingerprint(
            summary, emptyList(), emptyList(), emptyList(), mapOf("ONLINE_1_2_50000" to true)
        )
        assertNotEquals(baseHash, paidHash)

        val livePaidSummary = summary.copy(
            settledPayments = listOf(
                SettlementPaymentModel(
                    recordKey = "ONLINE_POOL_1_2_50000_100",
                    tripId = 1L,
                    channel = SettlementChannel.ONLINE_POOL,
                    fromMemberId = 1L,
                    toMemberId = 2L,
                    amountPaise = 50_000L,
                    settledAt = 100L
                )
            )
        )
        val livePaidHash = TripReportExporter.computeCommonPdfFingerprint(
            livePaidSummary, emptyList(), emptyList(), emptyList(), emptyMap()
        )
        assertNotEquals(baseHash, livePaidHash)
    }

    @Test
    fun `common share message reflects live settled payments bringing pending to zero`() {
        val onlineExp = ExpenseModel(
            id = 10L, tripId = 1L, expenseType = ExpenseType.COMMON, splitMode = SplitMode.CUSTOM,
            amountPaise = 300_000L, title = "Hotel", merchant = "", upiRefId = "", paymentApp = "GPay",
            category = ExpenseCategory.STAY, paymentSource = PaymentSource.ONLINE_POOL,
            paidFromPoolId = 10L, paidByMemberId = null, imagePath = null, occurredAt = 1_765_002_000_000L,
            source = ExpenseSource.MANUAL
        )
        val splits = listOf(
            ExpenseSplitModel(1L, 10L, 1L, 150_000L, true),
            ExpenseSplitModel(2L, 10L, 2L, 150_000L, true)
        )
        val unsettled = TripAccountingEngine.computeTripSummary(
            trip, members, pools, emptyList(), listOf(onlineExp), splits
        )
        val settled = TripAccountingEngine.computeTripSummary(
            trip, members, pools, emptyList(), listOf(onlineExp), splits,
            settlementPayments = unsettled.transfers.mapIndexed { idx, t ->
                SettlementPaymentModel(
                    recordKey = "${t.id}_${idx + 1}",
                    tripId = 1L,
                    channel = t.channel,
                    fromMemberId = t.fromMember.id,
                    toMemberId = t.toMember.id,
                    amountPaise = t.amountPaise,
                    settledAt = 1_765_003_000_000L
                )
            }
        )
        assertTrue(settled.transfers.isEmpty())
        val msg = TripReportExporter.buildCommonShareMessage(settled, emptyList(), emptyMap())
        assertTrue(msg.contains("Final ₹0 (Settled)"))
        assertTrue(msg.contains("*Settled Payments"))
        assertTrue(msg.contains("Final ₹0 pending"))
    }

    @Test
    fun `common credit debit ledger tracks credits debits and exact closing pool balance`() {
        val topUps = listOf(
            PoolTopUpModel(1L, 1L, 10L, 100_000L, 1L, listOf(1L), "Top up online", 1_765_001_000_000L),
            PoolTopUpModel(2L, 1L, 20L, -50_000L, 2L, listOf(2L), "Cash returned", 1_765_001_500_000L)
        )
        val onlineExp = ExpenseModel(
            id = 1L, tripId = 1L, expenseType = ExpenseType.COMMON, splitMode = SplitMode.EQUAL,
            amountPaise = 250_000L, title = "Hotel", merchant = "Zostel", upiRefId = "", paymentApp = "GPay",
            category = ExpenseCategory.STAY, paymentSource = PaymentSource.ONLINE_POOL,
            paidFromPoolId = 10L, paidByMemberId = null, imagePath = null, occurredAt = 1_765_002_000_000L,
            source = ExpenseSource.MANUAL
        )
        val directExp = ExpenseModel(
            id = 2L, tripId = 1L, expenseType = ExpenseType.COMMON, splitMode = SplitMode.EQUAL,
            amountPaise = 80_000L, title = "Snacks", merchant = "Shop", upiRefId = "", paymentApp = "",
            category = ExpenseCategory.FOOD, paymentSource = PaymentSource.DIRECT,
            paidFromPoolId = null, paidByMemberId = 2L, imagePath = null, occurredAt = 1_765_003_000_000L,
            source = ExpenseSource.MANUAL
        )
        val splits = listOf(
            ExpenseSplitModel(1L, 1L, 1L, 125_000L, false),
            ExpenseSplitModel(2L, 1L, 2L, 125_000L, false),
            ExpenseSplitModel(3L, 2L, 1L, 40_000L, false),
            ExpenseSplitModel(4L, 2L, 2L, 40_000L, false)
        )
        val summary = TripAccountingEngine.computeTripSummary(
            trip, members, pools, topUps, listOf(onlineExp, directExp), splits
        )

        val rows = TripReportExporter.buildCommonLedgerRows(summary, listOf(onlineExp, directExp), topUps)
        assertEquals(6, rows.size) // 2 initial + 1 topup + 1 removal + 1 online exp + 1 direct exp
        val totalCredits = rows.sumOf { it.creditPaise }
        val totalDebits = rows.sumOf { it.debitPaise }
        val closingBalance = rows.last().runningPoolBalancePaise
        val expectedPoolsRemaining = (summary.onlinePool?.remainingPaise ?: 0L) + (summary.cashPool?.remainingPaise ?: 0L)

        assertEquals(totalCredits - totalDebits, closingBalance)
        assertEquals(expectedPoolsRemaining, closingBalance)
    }
}
