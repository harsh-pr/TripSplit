package com.tripsplit.app.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import com.tripsplit.app.domain.*
import com.tripsplit.app.ui.components.buildUpiPaymentUri
import com.tripsplit.app.ui.components.generateQrBitmap
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class ExportedQrFile(
    val transfer: SettlementTransfer,
    val file: File,
    val uri: Uri
)

object TripReportExporter {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 32f
    private const val CONTENT_WIDTH = PAGE_WIDTH - MARGIN * 2f
    private const val CONTENT_BOTTOM = 796f

    private const val COLOR_TEXT_DARK = 0xFF121216.toInt()
    private const val COLOR_TEXT_MUTED = 0xFF5F6470.toInt()
    private const val COLOR_CARD_BG = 0xFFF5F6F8.toInt()
    private const val COLOR_BORDER = 0xFFD6DAE2.toInt()
    private const val COLOR_EMERALD = 0xFF0C8A5E.toInt()
    private const val COLOR_AMBER = 0xFFB46908.toInt()
    private const val COLOR_CORAL = 0xFFCD2A34.toInt()
    private const val COLOR_DARK_HEADER = 0xFF14161C.toInt()

    internal data class CommonLedgerRow(
        val timestampMillis: Long,
        val sortPriority: Int,
        val title: String,
        val subtitle: String,
        val creditPaise: Long,
        val debitPaise: Long,
        val runningPoolBalancePaise: Long,
        val sourceColor: Int
    )

    internal fun buildCommonLedgerRows(
        summary: TripAccountingSummary,
        expenses: List<ExpenseModel>,
        topUps: List<PoolTopUpModel>
    ): List<CommonLedgerRow> {
        val memberById = summary.members.associateBy { it.id }
        val onlinePoolId = summary.onlinePool?.pool?.id
        val cashPoolId = summary.cashPool?.pool?.id

        data class RawEntry(
            val timestamp: Long,
            val priority: Int,
            val orderIdx: Int,
            val title: String,
            val subtitle: String,
            val credit: Long,
            val debit: Long,
            val color: Int
        )

        val entries = mutableListOf<RawEntry>()
        var seq = 0

        summary.onlinePool?.let { op ->
            if (op.initialPaise > 0L) {
                entries.add(
                    RawEntry(
                        timestamp = summary.trip.createdAt,
                        priority = 0,
                        orderIdx = seq++,
                        title = "Starting Online Pool",
                        subtitle = "Initial deposit · Held by ${op.custodianName}",
                        credit = op.initialPaise,
                        debit = 0L,
                        color = COLOR_EMERALD
                    )
                )
            }
        }
        summary.cashPool?.let { cp ->
            if (cp.initialPaise > 0L) {
                entries.add(
                    RawEntry(
                        timestamp = summary.trip.createdAt,
                        priority = 0,
                        orderIdx = seq++,
                        title = "Starting Cash Pool",
                        subtitle = "Initial deposit · Held by ${cp.custodianName}",
                        credit = cp.initialPaise,
                        debit = 0L,
                        color = COLOR_AMBER
                    )
                )
            }
        }

        topUps.forEach { t ->
            val poolLabel = if (t.poolId == onlinePoolId) "Online Pool" else "Cash Pool"
            val poolColor = if (t.poolId == onlinePoolId) COLOR_EMERALD else COLOR_AMBER
            val funder = when {
                t.fundedByMemberId != null -> memberById[t.fundedByMemberId]?.name ?: "Member"
                t.fundedByMemberIds.isNotEmpty() -> t.fundedByMemberIds.mapNotNull { memberById[it]?.name }.joinToString(", ")
                else -> "Everyone"
            }
            if (t.amountPaise >= 0L) {
                entries.add(
                    RawEntry(
                        timestamp = t.createdAt,
                        priority = 1,
                        orderIdx = seq++,
                        title = t.note.ifBlank { "Pool Money Added" },
                        subtitle = "$poolLabel · Added by $funder",
                        credit = t.amountPaise,
                        debit = 0L,
                        color = poolColor
                    )
                )
            } else {
                entries.add(
                    RawEntry(
                        timestamp = t.createdAt,
                        priority = 1,
                        orderIdx = seq++,
                        title = t.note.ifBlank { "Pool Money Removed" },
                        subtitle = "$poolLabel · Withdrawn ($funder)",
                        credit = 0L,
                        debit = -t.amountPaise,
                        color = poolColor
                    )
                )
            }
        }

        expenses.filter {
            it.expenseType == ExpenseType.COMMON ||
                (it.paymentSource == PaymentSource.ONLINE_POOL || it.paymentSource == PaymentSource.CASH_POOL)
        }.forEach { exp ->
            val srcColor = when (exp.paymentSource) {
                PaymentSource.ONLINE_POOL -> COLOR_EMERALD
                PaymentSource.CASH_POOL -> COLOR_AMBER
                PaymentSource.DIRECT -> COLOR_TEXT_DARK
            }
            when (exp.paymentSource) {
                PaymentSource.ONLINE_POOL, PaymentSource.CASH_POOL -> {
                    val poolName = if (exp.paymentSource == PaymentSource.ONLINE_POOL) "Online Pool" else "Cash Pool"
                    val label = if (exp.expenseType == ExpenseType.PERSONAL) "${exp.title} (Personal from Pool)" else exp.title
                    val meta = buildList {
                        add(poolName)
                        add(exp.category.label)
                        if (exp.merchant.isNotBlank()) add("To ${exp.merchant}")
                    }.joinToString(" · ")
                    entries.add(
                        RawEntry(
                            timestamp = exp.occurredAt,
                            priority = 2,
                            orderIdx = seq++,
                            title = label,
                            subtitle = meta,
                            credit = 0L,
                            debit = exp.amountPaise,
                            color = srcColor
                        )
                    )
                }
                PaymentSource.DIRECT -> {
                    val payer = memberById[exp.paidByMemberId]?.name ?: "Member"
                    val meta = buildList {
                        add("Paid Direct by $payer")
                        add(exp.category.label)
                        if (exp.merchant.isNotBlank()) add("To ${exp.merchant}")
                    }.joinToString(" · ")
                    entries.add(
                        RawEntry(
                            timestamp = exp.occurredAt,
                            priority = 2,
                            orderIdx = seq++,
                            title = exp.title,
                            subtitle = meta,
                            credit = exp.amountPaise,
                            debit = exp.amountPaise,
                            color = srcColor
                        )
                    )
                }
            }
        }

        val sorted = entries.sortedWith(compareBy<RawEntry> { it.timestamp }.thenBy { it.priority }.thenBy { it.orderIdx })
        var runningBalance = 0L
        return sorted.map { entry ->
            runningBalance += (entry.credit - entry.debit)
            CommonLedgerRow(
                timestampMillis = entry.timestamp,
                sortPriority = entry.priority,
                title = entry.title,
                subtitle = entry.subtitle,
                creditPaise = entry.credit,
                debitPaise = entry.debit,
                runningPoolBalancePaise = runningBalance,
                sourceColor = entry.color
            )
        }
    }

    fun getShareUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun buildCommonShareMessage(
        summary: TripAccountingSummary,
        topUps: List<PoolTopUpModel>,
        settledMap: Map<String, Boolean>
    ): String {
        val onlineInitial = summary.onlinePool?.initialPaise ?: 0L
        val cashInitial = summary.cashPool?.initialPaise ?: 0L
        val onlineAdj = summary.onlinePool?.topUpsPaise ?: 0L
        val cashAdj = summary.cashPool?.topUpsPaise ?: 0L
        val totalInitial = onlineInitial + cashInitial
        val totalAdjustedPool = totalInitial + onlineAdj + cashAdj
        val onlineSpent = summary.onlinePool?.commonSpentPaise ?: 0L
        val cashSpent = summary.cashPool?.commonSpentPaise ?: 0L
        val onlineLeft = summary.onlinePool?.remainingPaise ?: 0L
        val cashLeft = summary.cashPool?.remainingPaise ?: 0L
        val directSpent = summary.memberSummaries.sumOf { it.directCommonPaidPaise }
        val unpaid = summary.transfers.filter { settledMap[it.id] != true }
        val mapPaidCount = summary.transfers.size - unpaid.size
        val liveSettled = summary.settledPayments
        val paidCount = liveSettled.size + mapPaidCount
        val memberById = summary.members.associateBy { it.id }

        return buildString {
            appendLine("*${summary.trip.name} — Common Trip Summary (${summary.members.size} members)*")
            appendLine("Total Common Spent: ${SplitCalculator.formatPaise(summary.totalCommonSpentPaise)}")
            appendLine("• Online Pool Spent: ${SplitCalculator.formatPaise(onlineSpent)} (Left ${SplitCalculator.formatPaise(onlineLeft)})")
            appendLine("• Cash Pool Spent: ${SplitCalculator.formatPaise(cashSpent)} (Left ${SplitCalculator.formatPaise(cashLeft)})")
            if (directSpent > 0L) {
                appendLine("• Direct Paid Common: ${SplitCalculator.formatPaise(directSpent)}")
            }
            appendLine()
            appendLine("*Pool Budget vs Adjustments:*")
            appendLine("Initial Set Pools: ${SplitCalculator.formatPaise(totalInitial)} (Online ${SplitCalculator.formatPaise(onlineInitial)} + Cash ${SplitCalculator.formatPaise(cashInitial)})")
            if (topUps.isNotEmpty()) {
                appendLine("Pool Added/Removed Later: Online ${SplitCalculator.formatPaise(onlineAdj, includeSign = true)} · Cash ${SplitCalculator.formatPaise(cashAdj, includeSign = true)}")
                appendLine("Adjusted Common Pool Total: ${SplitCalculator.formatPaise(totalAdjustedPool)}")
            }
            appendLine()
            appendLine("*Each Member Spend:*")
            summary.memberSummaries.forEach { ms ->
                val finalTag = if (liveSettled.isNotEmpty()) {
                    if (ms.finalAdjustmentPaise == 0L) " · Final ₹0 (Settled)"
                    else " · Final ${SplitCalculator.formatPaise(ms.finalAdjustmentPaise, includeSign = true)}"
                } else ""
                appendLine("• ${ms.member.name}: Share ${SplitCalculator.formatPaise(ms.totalCommonSharePaise)} (Online ${SplitCalculator.formatPaise(ms.commonOnlineSharePaise)} + Cash ${SplitCalculator.formatPaise(ms.commonCashSharePaise)}${if (ms.commonDirectSharePaise > 0L) " + Direct ${SplitCalculator.formatPaise(ms.commonDirectSharePaise)}" else ""})$finalTag")
            }
            if (liveSettled.isNotEmpty()) {
                appendLine()
                appendLine("*Settled Payments (${liveSettled.size} paid):*")
                liveSettled.forEach { p ->
                    val fromName = memberById[p.fromMemberId]?.name ?: "Member"
                    val toName = memberById[p.toMemberId]?.name ?: "Member"
                    val chTag = when (p.channel) {
                        SettlementChannel.ONLINE_POOL -> "Online"
                        SettlementChannel.CASH_POOL -> "Cash"
                        SettlementChannel.DIRECT -> "Direct"
                    }
                    appendLine("• $fromName → $toName: ${SplitCalculator.formatPaise(p.amountPaise)} ($chTag · Paid)")
                }
            }
            appendLine()
            if (unpaid.isEmpty()) {
                appendLine("All common pool settlements are settled up — Final ₹0 pending!")
            } else {
                appendLine("*Unpaid Settlements (${unpaid.size} pending${if (paidCount > 0) ", $paidCount paid" else ""}):*")
                val onlineUnpaid = unpaid.filter { it.channel == SettlementChannel.ONLINE_POOL }
                val cashUnpaid = unpaid.filter { it.channel == SettlementChannel.CASH_POOL }
                val directUnpaid = unpaid.filter { it.channel == SettlementChannel.DIRECT }
                if (onlineUnpaid.isNotEmpty()) {
                    appendLine("Online Pool:")
                    onlineUnpaid.forEach { t ->
                        val upi = if (t.toMember.upiId.isNotBlank()) " · UPI: ${t.toMember.upiId}" else ""
                        appendLine("• ${t.fromMember.name} → ${t.toMember.name}: ${SplitCalculator.formatPaise(t.amountPaise)}$upi")
                    }
                }
                if (cashUnpaid.isNotEmpty()) {
                    appendLine("Cash Pool:")
                    cashUnpaid.forEach { t ->
                        val upi = if (t.toMember.upiId.isNotBlank()) " · UPI: ${t.toMember.upiId}" else ""
                        appendLine("• ${t.fromMember.name} → ${t.toMember.name}: ${SplitCalculator.formatPaise(t.amountPaise)}$upi")
                    }
                }
                if (directUnpaid.isNotEmpty()) {
                    appendLine("Direct Paid:")
                    directUnpaid.forEach { t ->
                        val upi = if (t.toMember.upiId.isNotBlank()) " · UPI: ${t.toMember.upiId}" else ""
                        appendLine("• ${t.fromMember.name} → ${t.toMember.name}: ${SplitCalculator.formatPaise(t.amountPaise)}$upi")
                    }
                }
            }
        }.trim()
    }

    fun buildPersonalShareMessage(
        summary: TripAccountingSummary,
        expenses: List<ExpenseModel>,
        personalAdjustments: List<PersonalAdjustmentModel>
    ): String {
        val my = summary.mySummary
        val personalExpenses = expenses.filter { it.expenseType == ExpenseType.PERSONAL }
            .sortedByDescending { it.occurredAt }
        val onlinePersonal = personalExpenses.filter { !isPersonalCashExpense(it) }.sumOf { it.amountPaise }
        val cashPersonal = personalExpenses.filter { isPersonalCashExpense(it) }.sumOf { it.amountPaise }
        val totalPersonal = personalExpenses.sumOf { it.amountPaise }
        val dateFmt = SimpleDateFormat("dd MMM, h:mm a", Locale.ENGLISH)

        return buildString {
            appendLine("*${summary.trip.name} — Personal Wallet Summary*")
            if (my != null) {
                val basePersonal = (my.baseBudgetPaise - my.myInitialOnlinePaise - my.myInitialCashPaise).coerceAtLeast(0L)
                val rem = my.myPersonalBudgetRemainingPaise
                appendLine("Personal Budget: ${SplitCalculator.formatPaise(my.myPersonalBudgetCapPaise)}${if (my.personalPoolAdjustmentPaise != 0L) " (Initial ${SplitCalculator.formatPaise(basePersonal)} ${SplitCalculator.formatPaise(my.personalPoolAdjustmentPaise, includeSign = true)})" else ""}")
                appendLine("Total Personal Spent: ${SplitCalculator.formatPaise(totalPersonal)}")
                appendLine("• Online Personal: ${SplitCalculator.formatPaise(onlinePersonal)}")
                appendLine("• Cash Personal: ${SplitCalculator.formatPaise(cashPersonal)}")
                appendLine(
                    if (rem >= 0L) "Remaining Personal Budget: ${SplitCalculator.formatPaise(rem)}"
                    else "Over Personal Budget by (+${SplitCalculator.formatPaise(-rem)})"
                )
            } else {
                appendLine("Total Personal Spent: ${SplitCalculator.formatPaise(totalPersonal)}")
            }
            if (personalAdjustments.isNotEmpty()) {
                appendLine()
                appendLine("*Personal Pool Added / Removed:*")
                personalAdjustments.sortedBy { it.createdAt }.forEach { adj ->
                    val noteSuffix = if (adj.note.isNotBlank()) " · ${adj.note}" else ""
                    appendLine("• ${SplitCalculator.formatPaise(adj.amountPaise, includeSign = true)} (${dateFmt.format(Date(adj.createdAt))}$noteSuffix)")
                }
            }
            if (personalExpenses.isNotEmpty()) {
                appendLine()
                appendLine("*Personal Transactions (${personalExpenses.size}):*")
                personalExpenses.forEach { exp ->
                    val mode = if (isPersonalCashExpense(exp)) "Cash" else exp.paymentApp.ifBlank { "Online" }
                    appendLine("• ${exp.title}: ${SplitCalculator.formatPaise(exp.amountPaise)} ($mode · ${dateFmt.format(Date(exp.occurredAt))})")
                }
            }
        }.trim()
    }

    internal enum class PdfReportKind(val tag: String) {
        COMMON("Common"),
        PERSONAL("Personal")
    }

    internal sealed interface PdfCachePlan {
        data class Reuse(val file: File) : PdfCachePlan
        data class Regenerate(
            val targetFile: File,
            val tempFile: File,
            val hashFile: File,
            val fingerprint: String
        ) : PdfCachePlan
    }

    fun computeCommonPdfFingerprint(
        summary: TripAccountingSummary,
        expenses: List<ExpenseModel>,
        splits: List<ExpenseSplitModel>,
        topUps: List<PoolTopUpModel>,
        settledMap: Map<String, Boolean>
    ): String {
        val raw = buildString {
            append("v4|COMMON|")
            append(summary.trip.id).append('|').append(summary.trip.name).append('|')
            append(summary.trip.budgetPerPersonPaise).append('|')
            append(summary.trip.onlinePerPersonPaise).append('|')
            append(summary.trip.cashPerPersonPaise).append('|')
            append(summary.trip.status.name).append(';')

            summary.members.sortedBy { it.id }.forEach { m ->
                append(m.id).append(',').append(m.name).append(',').append(m.upiId).append(',')
                append(m.role.name).append(',').append(m.initialOnlineContributionPaise).append(',')
                append(m.initialCashContributionPaise).append(';')
            }
            listOfNotNull(summary.onlinePool?.pool, summary.cashPool?.pool)
                .sortedBy { it.id }
                .forEach { p ->
                    append(p.id).append(',').append(p.type.name).append(',')
                    append(p.custodianMemberId).append(',').append(p.initialTotalPaise).append(';')
                }
            topUps.sortedBy { it.id }.forEach { t ->
                append(t.id).append(',').append(t.poolId).append(',').append(t.amountPaise).append(',')
                append(t.fundedByMemberId).append(',').append(t.fundedByMemberIds.joinToString(":")).append(',')
                append(t.note).append(',').append(t.createdAt).append(';')
            }
            expenses.filter { it.expenseType == ExpenseType.COMMON }.sortedBy { it.id }.forEach { e ->
                val imgMeta = e.imagePath?.let { path ->
                    val f = File(path)
                    if (f.exists()) "${f.length()}@${f.lastModified()}" else "missing"
                } ?: "none"
                append(e.id).append(',').append(e.splitMode.name).append(',').append(e.amountPaise).append(',')
                append(e.title).append(',').append(e.merchant).append(',').append(e.upiRefId).append(',')
                append(e.paymentApp).append(',').append(e.category.name).append(',').append(e.paymentSource.name).append(',')
                append(e.paidByMemberId).append(',').append(e.occurredAt).append(',').append(imgMeta).append(';')
            }
            splits.sortedBy { "${it.expenseId}_${it.memberId}_${it.id}" }.forEach { s ->
                append(s.expenseId).append(',').append(s.memberId).append(',')
                append(s.shareAmountPaise).append(',').append(s.isLocked).append(';')
            }
            settledMap.entries.sortedBy { it.key }.forEach { (k, v) ->
                append(k).append('=').append(v).append(';')
            }
            summary.settledPayments.sortedBy { it.recordKey }.forEach { p ->
                append(p.recordKey).append(',').append(p.channel.name).append(',')
                append(p.fromMemberId).append(',').append(p.toMemberId).append(',')
                append(p.amountPaise).append(',').append(p.settledAt).append(';')
            }
        }
        return sha256Hex(raw)
    }

    fun computePersonalPdfFingerprint(
        summary: TripAccountingSummary,
        expenses: List<ExpenseModel>,
        personalAdjustments: List<PersonalAdjustmentModel>
    ): String {
        val raw = buildString {
            append("v2|PERSONAL|")
            append(summary.trip.id).append('|').append(summary.trip.name).append('|')
            append(summary.trip.budgetPerPersonPaise).append('|')
            append(summary.mySummary?.myInitialOnlinePaise ?: 0L).append('|')
            append(summary.mySummary?.myInitialCashPaise ?: 0L).append(';')

            personalAdjustments.sortedBy { it.id }.forEach { a ->
                append(a.id).append(',').append(a.amountPaise).append(',')
                append(a.note).append(',').append(a.createdAt).append(';')
            }
            expenses.filter { it.expenseType == ExpenseType.PERSONAL }.sortedBy { it.id }.forEach { e ->
                val imgMeta = e.imagePath?.let { path ->
                    val f = File(path)
                    if (f.exists()) "${f.length()}@${f.lastModified()}" else "missing"
                } ?: "none"
                append(e.id).append(',').append(e.amountPaise).append(',').append(e.title).append(',')
                append(e.merchant).append(',').append(e.category.name).append(',').append(e.paymentSource.name).append(',')
                append(e.paymentApp).append(',').append(e.occurredAt).append(',').append(imgMeta).append(';')
            }
        }
        return sha256Hex(raw)
    }

    fun clearTripExports(
        context: Context,
        tripId: Long,
        common: Boolean = true,
        personal: Boolean = true,
        qrImages: Boolean = false
    ) {
        val dir = File(context.cacheDir, "exports")
        if (!dir.exists()) return
        clearTripExportsInDir(dir, tripId, common, personal, qrImages)
    }

    internal fun clearTripExportsInDir(
        dir: File,
        tripId: Long,
        common: Boolean,
        personal: Boolean,
        qrImages: Boolean
    ) {
        val files = dir.listFiles().orEmpty()
        files.forEach { file ->
            val name = file.name
            val matchesCommon = common && (
                (name.startsWith("Trip_${tripId}_") && (name.endsWith("_Common.pdf") || name == "Trip_${tripId}_Common.sha256" || name.contains("_Common.pdf.tmp"))) ||
                    name.endsWith("_Common_Report.pdf")
                )
            val matchesPersonal = personal && (
                (name.startsWith("Trip_${tripId}_") && (name.endsWith("_Personal.pdf") || name == "Trip_${tripId}_Personal.sha256" || name.contains("_Personal.pdf.tmp"))) ||
                    name.endsWith("_Personal_Report.pdf")
                )
            val matchesQr = qrImages && (
                (name.startsWith("Trip_${tripId}_QR_") && name.endsWith(".png")) ||
                    (name.startsWith("QR_") && name.endsWith(".png"))
                )
            if (matchesCommon || matchesPersonal || matchesQr) {
                file.delete()
            }
        }
    }

    internal fun prepareSinglePdfCache(
        dir: File,
        tripId: Long,
        tripName: String,
        kind: PdfReportKind,
        fingerprint: String
    ): PdfCachePlan {
        if (!dir.exists()) dir.mkdirs()
        val safeTrip = sanitizeFilename(tripName)
        val targetFile = File(dir, "Trip_${tripId}_${safeTrip}_${kind.tag}.pdf")
        val hashFile = File(dir, "Trip_${tripId}_${kind.tag}.sha256")
        val tempFile = File(dir, "Trip_${tripId}_${kind.tag}.pdf.tmp")
        val suffix = "_${kind.tag}.pdf"
        val legacySuffix = if (kind == PdfReportKind.COMMON) "_Common_Report.pdf" else "_Personal_Report.pdf"

        // Always delete leftover temp files, legacy un-ID'd reports, and duplicate/renamed PDFs of this trip+kind
        dir.listFiles().orEmpty().forEach { f ->
            val n = f.name
            val isSameKindForTrip = n.startsWith("Trip_${tripId}_") && n.endsWith(suffix)
            val isStaleTmp = n.startsWith("Trip_${tripId}_") && n.endsWith(".tmp")
            val isLegacy = n.endsWith(legacySuffix)
            if (isStaleTmp || isLegacy || (isSameKindForTrip && n != targetFile.name)) {
                f.delete()
            }
        }

        val cachedHash = runCatching { if (hashFile.exists()) hashFile.readText().trim() else "" }.getOrDefault("")
        if (targetFile.exists() && targetFile.length() > 0L && cachedHash == fingerprint) {
            return PdfCachePlan.Reuse(targetFile)
        }

        // Trip was updated (or hash missing/mismatched): remove old PDF & stale hash before generating new one
        if (targetFile.exists()) targetFile.delete()
        if (hashFile.exists()) hashFile.delete()
        return PdfCachePlan.Regenerate(targetFile, tempFile, hashFile, fingerprint)
    }

    internal fun commitGeneratedPdf(plan: PdfCachePlan.Regenerate): File {
        if (plan.targetFile.exists()) plan.targetFile.delete()
        if (!plan.tempFile.renameTo(plan.targetFile)) {
            plan.tempFile.copyTo(plan.targetFile, overwrite = true)
            plan.tempFile.delete()
        }
        runCatching { plan.hashFile.writeText(plan.fingerprint) }
        return plan.targetFile
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun exportUnpaidQrPngs(
        context: Context,
        tripName: String,
        unpaidTransfers: List<SettlementTransfer>,
        tripId: Long = 0L
    ): List<ExportedQrFile> {
        val dir = ensureExportDir(context)
        if (tripId > 0L) {
            clearTripExportsInDir(dir, tripId, common = false, personal = false, qrImages = true)
        } else {
            dir.listFiles().orEmpty().filter { it.name.startsWith("QR_") && it.name.endsWith(".png") }.forEach { it.delete() }
        }
        val out = mutableListOf<ExportedQrFile>()
        val prefix = if (tripId > 0L) "Trip_${tripId}_QR" else "QR"
        unpaidTransfers.forEachIndexed { index, transfer ->
            val upiId = transfer.toMember.upiId.trim()
            if (upiId.isBlank()) return@forEachIndexed
            val upiUri = buildUpiPaymentUri(
                upiId = upiId,
                payeeName = transfer.toMember.name,
                amountPaise = transfer.amountPaise,
                tripName = tripName,
                channelLabel = transfer.channel.label
            )
            val qrBitmap = generateQrBitmap(upiUri, sizePx = 560) ?: return@forEachIndexed
            val cardBitmap = renderQrShareCardBitmap(tripName, transfer, qrBitmap)
            val safeFrom = sanitizeFilename(transfer.fromMember.name)
            val safeTo = sanitizeFilename(transfer.toMember.name)
            val file = File(dir, "${prefix}_${index + 1}_${transfer.channel.name}_${safeFrom}_to_${safeTo}.png")
            FileOutputStream(file).use { fos ->
                cardBitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            cardBitmap.recycle()
            qrBitmap.recycle()
            out.add(ExportedQrFile(transfer, file, getShareUri(context, file)))
        }
        return out
    }

    fun exportCommonPdfReport(
        context: Context,
        summary: TripAccountingSummary,
        expenses: List<ExpenseModel>,
        splits: List<ExpenseSplitModel>,
        topUps: List<PoolTopUpModel>,
        settledMap: Map<String, Boolean>
    ): File {
        val dir = ensureExportDir(context)
        val fingerprint = computeCommonPdfFingerprint(summary, expenses, splits, topUps, settledMap)
        val plan = prepareSinglePdfCache(dir, summary.trip.id, summary.trip.name, PdfReportKind.COMMON, fingerprint)
        if (plan is PdfCachePlan.Reuse) return plan.file
        val regen = plan as PdfCachePlan.Regenerate

        val pools = listOfNotNull(summary.onlinePool?.pool, summary.cashPool?.pool)
        val memberById = summary.members.associateBy { it.id }
        val splitsByExpenseId = splits.groupBy { it.expenseId }
        val dayKeyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)
        val dayHeaderFmt = SimpleDateFormat("EEE, dd MMM yyyy", Locale.ENGLISH)
        val timeFmt = SimpleDateFormat("h:mm a", Locale.ENGLISH)
        val dateTimeFmt = SimpleDateFormat("dd MMM, h:mm a", Locale.ENGLISH)

        val commonExpenses = expenses
            .filter { it.expenseType == ExpenseType.COMMON }
            .sortedBy { it.occurredAt }
        val dayGroups = commonExpenses.groupBy { dayKeyFmt.format(Date(it.occurredAt)) }
            .entries.toList()

        val pdf = PdfDocument()
        val writer = PdfPagedWriter(pdf, footerPrefix = "${summary.trip.name} · Common Report")

        try {
            if (dayGroups.isEmpty()) {
                writer.startPage { canvas ->
                    drawPageBanner(canvas, summary.trip.name, "Common Expense Log", "No common expenses recorded yet.")
                }
                writer.finishCurrentPage()
            } else {
                dayGroups.forEachIndexed { idx, (dayKey, dayExpenses) ->
                    val dayNum = idx + 1
                    val dayDate = dayExpenses.first().occurredAt
                    val dayTitle = "Day $dayNum — ${dayHeaderFmt.format(Date(dayDate))}"
                    val (dayStartMs, dayEndMs) = dayBoundsMillis(dayDate)

                    // Cumulative snapshot as of end of Day K (uses TripAccountingEngine as single source of truth)
                    val cumulativeSnapshot = TripAccountingEngine.computeTripSummary(
                        trip = summary.trip,
                        members = summary.members,
                        pools = pools,
                        topUps = topUps.filter { it.createdAt <= dayEndMs },
                        expenses = expenses.filter { it.occurredAt <= dayEndMs },
                        splits = splits,
                        personalAdjustments = emptyList()
                    )
                    val dayTopUps = topUps.filter { it.createdAt in dayStartMs..dayEndMs }

                    var y = writer.startPage { canvas ->
                        drawPageBanner(canvas, summary.trip.name, dayTitle, "${dayExpenses.size} transaction${if (dayExpenses.size == 1) "" else "s"}")
                    }

                    // Day summary box (spent today, cumulative pools left, member pools left)
                    y = drawDaySummaryCard(
                        writer = writer,
                        startY = y,
                        dayTitleCont = "$dayTitle (cont.)",
                        tripName = summary.trip.name,
                        dayExpenses = dayExpenses,
                        dayTopUps = dayTopUps,
                        cumulativeSnapshot = cumulativeSnapshot,
                        memberById = memberById
                    )
                    y += 10f

                    // Transactions for this day (overflows to continuation page if needed, next day always starts fresh)
                    dayExpenses.forEach { expense ->
                        val expSplits = splitsByExpenseId[expense.id].orEmpty()
                        val receiptBmp = expense.imagePath?.let { decodeFullReceiptBitmap(it) }
                        val layout = planCommonTransactionLayout(expense, expSplits, memberById, receiptBmp)
                        y = writer.ensureSpace(layout.cardHeight + 8f, y) { canvas ->
                            drawPageBanner(canvas, summary.trip.name, "$dayTitle (cont.)", "Common Transactions")
                        }
                        y = drawCommonTransactionCard(
                            canvas = writer.currentCanvas,
                            y = y,
                            expense = expense,
                            splits = expSplits,
                            memberById = memberById,
                            timeStr = timeFmt.format(Date(expense.occurredAt)),
                            layout = layout,
                            bitmap = receiptBmp
                        )
                        receiptBmp?.recycle()
                        y += 8f
                    }

                    writer.finishCurrentPage()
                }
            }

            // Credit / Debit Statement Table (after all day-wise transactions, before Calculation Summary)
            drawCommonCreditDebitLedgerPage(
                writer = writer,
                summary = summary,
                expenses = expenses,
                topUps = topUps,
                dateTimeFmt = dateTimeFmt
            )

            // Calculation & Pool Adjustments Page (fresh page after Credit/Debit Ledger)
            var calcY = writer.startPage { canvas ->
                drawPageBanner(canvas, summary.trip.name, "Trip Calculation & Budget Summary", "${summary.members.size} members · Initial, Adjusted & Per-Member Totals")
            }

            calcY = drawBudgetAndAdjustmentsSection(
                writer = writer,
                startY = calcY,
                summary = summary,
                topUps = topUps,
                memberById = memberById,
                dateTimeFmt = dateTimeFmt
            )
            calcY += 10f

            calcY = drawGroupSpendTotalsCard(writer, calcY, summary)
            calcY += 10f

            drawMemberTotalsSection(writer, calcY, summary)
            writer.finishCurrentPage()

            // Next Page: Settlement Transactions & QR Codes
            var qrY = writer.startPage { canvas ->
                drawPageBanner(canvas, summary.trip.name, "Settlement Transactions & UPI QR Codes", "Separate Online, Cash & Direct Transfers")
            }
            qrY = drawSettlementQrSections(writer, qrY, summary, settledMap, memberById, dateTimeFmt)
            val membersWithUpi = summary.members.filter { it.upiId.isNotBlank() }
            if (membersWithUpi.isNotEmpty()) {
                qrY += 10f
                drawMemberDirectoryQrGrid(writer, qrY, summary.trip.name, membersWithUpi)
            }
            writer.finishCurrentPage()

            FileOutputStream(regen.tempFile).use { fos -> pdf.writeTo(fos) }
        } finally {
            pdf.close()
        }

        return commitGeneratedPdf(regen)
    }

    fun exportPersonalPdfReport(
        context: Context,
        summary: TripAccountingSummary,
        expenses: List<ExpenseModel>,
        personalAdjustments: List<PersonalAdjustmentModel>
    ): File {
        val dir = ensureExportDir(context)
        val fingerprint = computePersonalPdfFingerprint(summary, expenses, personalAdjustments)
        val plan = prepareSinglePdfCache(dir, summary.trip.id, summary.trip.name, PdfReportKind.PERSONAL, fingerprint)
        if (plan is PdfCachePlan.Reuse) return plan.file
        val regen = plan as PdfCachePlan.Regenerate

        val personalExpenses = expenses
            .filter { it.expenseType == ExpenseType.PERSONAL }
            .sortedBy { it.occurredAt }
        val dateTimeFmt = SimpleDateFormat("dd MMM yyyy, h:mm a", Locale.ENGLISH)

        val pdf = PdfDocument()
        val writer = PdfPagedWriter(pdf, footerPrefix = "${summary.trip.name} · Personal Wallet")
        try {
            var y = writer.startPage { canvas ->
                drawPageBanner(canvas, summary.trip.name, "Personal Wallet Report", "Private spend & budget summary")
            }

            y = drawPersonalSummaryPdfCard(writer, y, summary, personalExpenses, personalAdjustments, dateTimeFmt)
            y += 12f

            if (personalExpenses.isEmpty()) {
                val p = fillPaint(COLOR_TEXT_MUTED, 10.5f)
                writer.currentCanvas.drawText("No personal expenses recorded in this trip.", MARGIN, y + 14f, p)
            } else {
                personalExpenses.forEach { exp ->
                    val receiptBmp = exp.imagePath?.let { decodeFullReceiptBitmap(it) }
                    val layout = planPersonalTransactionLayout(exp, receiptBmp)
                    y = writer.ensureSpace(layout.cardHeight + 8f, y) { canvas ->
                        drawPageBanner(canvas, summary.trip.name, "Personal Transactions (cont.)", "")
                    }
                    y = drawPersonalTransactionCard(
                        canvas = writer.currentCanvas,
                        y = y,
                        exp = exp,
                        dateStr = dateTimeFmt.format(Date(exp.occurredAt)),
                        layout = layout,
                        bitmap = receiptBmp
                    )
                    receiptBmp?.recycle()
                    y += 8f
                }
            }
            writer.finishCurrentPage()
            FileOutputStream(regen.tempFile).use { fos -> pdf.writeTo(fos) }
        } finally {
            pdf.close()
        }
        return commitGeneratedPdf(regen)
    }

    private fun drawDaySummaryCard(
        writer: PdfPagedWriter,
        startY: Float,
        dayTitleCont: String,
        tripName: String,
        dayExpenses: List<ExpenseModel>,
        dayTopUps: List<PoolTopUpModel>,
        cumulativeSnapshot: TripAccountingSummary,
        memberById: Map<Long, MemberModel>
    ): Float {
        val dayOnlineSpent = dayExpenses.filter { it.paymentSource == PaymentSource.ONLINE_POOL }.sumOf { it.amountPaise }
        val dayCashSpent = dayExpenses.filter { it.paymentSource == PaymentSource.CASH_POOL }.sumOf { it.amountPaise }
        val dayDirectSpent = dayExpenses.filter { it.paymentSource == PaymentSource.DIRECT }.sumOf { it.amountPaise }
        val dayTotalSpent = dayExpenses.sumOf { it.amountPaise }

        val onlineLeft = cumulativeSnapshot.onlinePool?.remainingPaise ?: 0L
        val cashLeft = cumulativeSnapshot.cashPool?.remainingPaise ?: 0L

        val onlineById = cumulativeSnapshot.onlineMemberBreakdowns.associateBy { it.member.id }
        val cashById = cumulativeSnapshot.cashMemberBreakdowns.associateBy { it.member.id }
        val memberRowsCount = (cumulativeSnapshot.members.size + 1) / 2
        val wrappedAdjLines = dayTopUps.flatMap { t ->
            val pName = if (t.poolId == cumulativeSnapshot.onlinePool?.pool?.id) "Online" else "Cash"
            val funder = when {
                t.fundedByMemberId != null -> memberById[t.fundedByMemberId]?.name ?: "Member"
                t.fundedByMemberIds.isNotEmpty() -> t.fundedByMemberIds.mapNotNull { memberById[it]?.name }.joinToString(", ")
                else -> "Everyone"
            }
            val rawLine = "• $pName ${SplitCalculator.formatPaise(t.amountPaise, includeSign = true)} by $funder${if (t.note.isNotBlank()) " (${t.note})" else ""}"
            wrapText(rawLine, fillPaint(COLOR_TEXT_DARK, 9f), CONTENT_WIDTH - 28f)
        }
        val adjHeight = if (wrappedAdjLines.isEmpty()) 0f else (16f + wrappedAdjLines.size * 13f)
        val boxHeight = 64f + adjHeight + (memberRowsCount * 14f) + 12f

        var y = writer.ensureSpace(boxHeight, startY) { canvas ->
            drawPageBanner(canvas, tripName, dayTitleCont, "")
        }
        val canvas = writer.currentCanvas

        drawRoundedBox(canvas, MARGIN, y, MARGIN + CONTENT_WIDTH, y + boxHeight, COLOR_CARD_BG, COLOR_BORDER, 10f)
        var cy = y + 16f

        canvas.drawText("Day Spend: ${SplitCalculator.formatPaise(dayTotalSpent)}", MARGIN + 12f, cy, boldPaint(COLOR_TEXT_DARK, 11.5f))
        val splitLine = buildString {
            append("Online ${SplitCalculator.formatPaise(dayOnlineSpent)}  ·  Cash ${SplitCalculator.formatPaise(dayCashSpent)}")
            if (dayDirectSpent > 0L) append("  ·  Direct ${SplitCalculator.formatPaise(dayDirectSpent)}")
        }
        canvas.drawText(splitLine, PAGE_WIDTH - MARGIN - 12f, cy, rightPaint(COLOR_TEXT_MUTED, 9.5f))
        cy += 16f

        canvas.drawText(
            "Pools Left After Day:   Online ${SplitCalculator.formatPaise(onlineLeft)}   ·   Cash ${SplitCalculator.formatPaise(cashLeft)}",
            MARGIN + 12f,
            cy,
            boldPaint(if (onlineLeft >= 0L && cashLeft >= 0L) COLOR_EMERALD else COLOR_CORAL, 10f)
        )
        cy += 16f

        if (wrappedAdjLines.isNotEmpty()) {
            canvas.drawText("Pool Adjustments Today:", MARGIN + 12f, cy, boldPaint(COLOR_AMBER, 9.5f))
            cy += 13f
            wrappedAdjLines.forEach { line ->
                canvas.drawText(line, MARGIN + 16f, cy, fillPaint(COLOR_TEXT_DARK, 9f))
                cy += 13f
            }
            cy += 3f
        }

        canvas.drawText("Each Member's Unused Share Left (End of Day):", MARGIN + 12f, cy, boldPaint(COLOR_TEXT_MUTED, 9.5f))
        cy += 13f
        val colWidth = (CONTENT_WIDTH - 32f) / 2f
        cumulativeSnapshot.members.chunked(2).forEach { pair ->
            pair.forEachIndexed { colIdx, m ->
                val x = MARGIN + 12f + colIdx * (colWidth + 8f)
                val onNet = onlineById[m.id]?.personalNetPaise ?: 0L
                val caNet = cashById[m.id]?.personalNetPaise ?: 0L
                val line = "${m.name}: Online ${SplitCalculator.formatPaise(onNet)} · Cash ${SplitCalculator.formatPaise(caNet)}"
                canvas.drawText(line, x, cy, fillPaint(COLOR_TEXT_DARK, 8.8f))
            }
            cy += 14f
        }

        return y + boxHeight
    }

    internal enum class ReceiptPlacement { NONE, SIDE_SHORT, BELOW_LONG }

    private data class TransactionCardLayout(
        val placement: ReceiptPlacement,
        val textHeight: Float,
        val textMaxW: Float,
        val imgW: Float,
        val imgH: Float,
        val cardHeight: Float
    )

    internal fun resolveReceiptPlacementDimensions(
        imgWidth: Int,
        imgHeight: Int
    ): Pair<Float, Float> {
        if (imgWidth <= 0 || imgHeight <= 0) return 0f to 0f
        // Compact side thumbnail box with zero stretching (preserves exact natural aspect ratio)
        val maxSideW = 48f
        val maxSideH = 66f
        val scale = minOf(maxSideW / imgWidth.toFloat(), maxSideH / imgHeight.toFloat())
        return (imgWidth * scale) to (imgHeight * scale)
    }

    private fun computeSideThumbSize(bitmap: Bitmap?): Pair<Float, Float> {
        if (bitmap == null) return 0f to 0f
        return resolveReceiptPlacementDimensions(bitmap.width, bitmap.height)
    }

    private fun computeTransactionTextMaxW(imgW: Float): Float {
        return if (imgW > 0f) (CONTENT_WIDTH - imgW - 44f).coerceAtMost(CONTENT_WIDTH - 95f)
        else CONTENT_WIDTH - 95f
    }

    private fun planCommonTransactionLayout(
        expense: ExpenseModel,
        splits: List<ExpenseSplitModel>,
        memberById: Map<Long, MemberModel>,
        bitmap: Bitmap?
    ): TransactionCardLayout {
        val (imgW, imgH) = computeSideThumbSize(bitmap)
        val placement = if (imgW > 0f) ReceiptPlacement.SIDE_SHORT else ReceiptPlacement.NONE
        val textMaxW = computeTransactionTextMaxW(imgW)
        val splitLines = wrapText("Split: ${formatSplitSummary(expense, splits, memberById)}", fillPaint(COLOR_TEXT_MUTED, 9f), textMaxW).size.coerceAtLeast(1)
        val hasMeta = expense.merchant.isNotBlank() || expense.upiRefId.isNotBlank() || expense.paymentApp.isNotBlank()
        val textH = 18f + 13f + (if (hasMeta) 13f else 0f) + 13f + (splitLines * 11.5f) + 8f

        val cardH = if (placement == ReceiptPlacement.SIDE_SHORT) {
            maxOf(textH + 4f, imgH + 30f, 58f)
        } else {
            maxOf(textH + 4f, 54f)
        }
        return TransactionCardLayout(placement, textH, textMaxW, imgW, imgH, cardH)
    }

    private fun drawCommonTransactionCard(
        canvas: Canvas,
        y: Float,
        expense: ExpenseModel,
        splits: List<ExpenseSplitModel>,
        memberById: Map<Long, MemberModel>,
        timeStr: String,
        layout: TransactionCardLayout,
        bitmap: Bitmap?
    ): Float {
        val h = layout.cardHeight
        drawRoundedBox(canvas, MARGIN, y, MARGIN + CONTENT_WIDTH, y + h, Color.WHITE, COLOR_BORDER, 8f)

        val rightEdge = MARGIN + CONTENT_WIDTH - 12f
        var cy = y + 16f
        val titleLine = wrapText(expense.title, boldPaint(COLOR_TEXT_DARK, 10.5f), layout.textMaxW).firstOrNull() ?: expense.title
        canvas.drawText(titleLine, MARGIN + 12f, cy, boldPaint(COLOR_TEXT_DARK, 10.5f))
        canvas.drawText(SplitCalculator.formatPaise(expense.amountPaise), rightEdge, cy, rightPaint(COLOR_TEXT_DARK, 11.5f, bold = true))
        cy += 13f

        val srcColor = when (expense.paymentSource) {
            PaymentSource.ONLINE_POOL -> COLOR_EMERALD
            PaymentSource.CASH_POOL -> COLOR_AMBER
            PaymentSource.DIRECT -> COLOR_TEXT_DARK
        }
        val srcLabel = when (expense.paymentSource) {
            PaymentSource.ONLINE_POOL -> "Online Pool"
            PaymentSource.CASH_POOL -> "Cash Pool"
            PaymentSource.DIRECT -> "Direct by ${memberById[expense.paidByMemberId]?.name ?: "Member"}"
        }
        canvas.drawText("$timeStr · ${expense.category.label} · $srcLabel", MARGIN + 12f, cy, boldPaint(srcColor, 9f))
        cy += 13f

        val metaParts = buildList {
            if (expense.merchant.isNotBlank()) add("To ${expense.merchant}")
            if (expense.paymentApp.isNotBlank()) add(expense.paymentApp)
            if (expense.upiRefId.isNotBlank()) add("UTR ${expense.upiRefId}")
        }
        if (metaParts.isNotEmpty()) {
            val metaLine = wrapText(metaParts.joinToString(" · "), fillPaint(COLOR_TEXT_MUTED, 8.8f), layout.textMaxW).firstOrNull().orEmpty()
            canvas.drawText(metaLine, MARGIN + 12f, cy, fillPaint(COLOR_TEXT_MUTED, 8.8f))
            cy += 13f
        }

        val splitText = "Split: ${formatSplitSummary(expense, splits, memberById)}"
        wrapText(splitText, fillPaint(COLOR_TEXT_MUTED, 9f), layout.textMaxW).forEach { line ->
            canvas.drawText(line, MARGIN + 12f, cy, fillPaint(COLOR_TEXT_MUTED, 9f))
            cy += 11.5f
        }

        drawReceiptAtLayout(canvas, y, layout, bitmap)

        return y + h
    }

    private fun drawBudgetAndAdjustmentsSection(
        writer: PdfPagedWriter,
        startY: Float,
        summary: TripAccountingSummary,
        topUps: List<PoolTopUpModel>,
        memberById: Map<Long, MemberModel>,
        dateTimeFmt: SimpleDateFormat
    ): Float {
        val onlineInit = summary.onlinePool?.initialPaise ?: 0L
        val cashInit = summary.cashPool?.initialPaise ?: 0L
        val onlineAdj = summary.onlinePool?.topUpsPaise ?: 0L
        val cashAdj = summary.cashPool?.topUpsPaise ?: 0L
        val finalOnline = onlineInit + onlineAdj
        val finalCash = cashInit + cashAdj

        val sortedTopUps = topUps.sortedBy { it.createdAt }
        val textPaint = fillPaint(COLOR_TEXT_DARK, 9.3f)
        val adjPaint = fillPaint(COLOR_TEXT_DARK, 9f)
        val wrapW = CONTENT_WIDTH - 24f

        val topLines = buildList {
            summary.mySummary?.let { my ->
                val persInit = (my.baseBudgetPaise - my.myInitialOnlinePaise - my.myInitialCashPaise).coerceAtLeast(0L)
                addAll(
                    wrapText(
                        "Your Set Budget: ${SplitCalculator.formatPaise(my.baseBudgetPaise)} (Online ${SplitCalculator.formatPaise(my.myInitialOnlinePaise)} + Cash ${SplitCalculator.formatPaise(my.myInitialCashPaise)} + Personal ${SplitCalculator.formatPaise(persInit)})",
                        textPaint,
                        wrapW
                    )
                )
            }
            addAll(
                wrapText(
                    "Initial Group Common Pools: ${SplitCalculator.formatPaise(onlineInit + cashInit)} (Online ${SplitCalculator.formatPaise(onlineInit)} + Cash ${SplitCalculator.formatPaise(cashInit)})",
                    textPaint,
                    wrapW
                )
            )
        }

        val topBoxH = 38f + topLines.size * 13.5f + 22f
        var y = writer.ensureSpace(topBoxH, startY) { canvas ->
            drawPageBanner(canvas, summary.trip.name, "Trip Calculation & Budget Summary (cont.)", "")
        }
        val cTop = writer.currentCanvas
        drawRoundedBox(cTop, MARGIN, y, MARGIN + CONTENT_WIDTH, y + topBoxH, COLOR_CARD_BG, COLOR_BORDER, 10f)
        var cy = y + 17f
        cTop.drawText("1. Initial Budget Set & Pool Adjustments (Added / Removed Later)", MARGIN + 12f, cy, boldPaint(COLOR_TEXT_DARK, 11f))
        cy += 16f
        topLines.forEach { line ->
            cTop.drawText(line, MARGIN + 12f, cy, textPaint)
            cy += 13.5f
        }
        cTop.drawText(
            "Adjusted Final Common Pools: ${SplitCalculator.formatPaise(finalOnline + finalCash)} (Online ${SplitCalculator.formatPaise(finalOnline)} · Cash ${SplitCalculator.formatPaise(finalCash)})",
            MARGIN + 12f,
            cy + 2f,
            boldPaint(COLOR_EMERALD, 9.6f)
        )
        y += topBoxH + 8f

        if (sortedTopUps.isEmpty()) {
            y = writer.ensureSpace(28f, y) { canvas ->
                drawPageBanner(canvas, summary.trip.name, "Pool Adjustments (cont.)", "")
            }
            drawRoundedBox(writer.currentCanvas, MARGIN, y, MARGIN + CONTENT_WIDTH, y + 26f, Color.WHITE, COLOR_BORDER, 8f)
            writer.currentCanvas.drawText("Money Added / Removed Later: None (pools unchanged since trip creation).", MARGIN + 12f, y + 17f, fillPaint(COLOR_TEXT_MUTED, 9.2f))
            y += 28f
        } else {
            y = writer.ensureSpace(24f, y) { canvas ->
                drawPageBanner(canvas, summary.trip.name, "Pool Adjustments (cont.)", "")
            }
            writer.currentCanvas.drawText("Money Added / Removed Later (${sortedTopUps.size}):", MARGIN + 4f, y + 13f, boldPaint(COLOR_AMBER, 9.8f))
            y += 18f
            sortedTopUps.forEach { t ->
                val pLabel = if (t.poolId == summary.onlinePool?.pool?.id) "Online Pool" else "Cash Pool"
                val funder = when {
                    t.fundedByMemberId != null -> memberById[t.fundedByMemberId]?.name ?: "Member"
                    t.fundedByMemberIds.isNotEmpty() -> t.fundedByMemberIds.mapNotNull { memberById[it]?.name }.joinToString(", ")
                    else -> "All members"
                }
                val action = if (t.amountPaise >= 0L) "Added ${SplitCalculator.formatPaise(t.amountPaise)}" else "Removed ${SplitCalculator.formatPaise(-t.amountPaise)}"
                val notePart = if (t.note.isNotBlank()) " · ${t.note}" else ""
                val lines = wrapText("• ${dateTimeFmt.format(Date(t.createdAt))} · $pLabel · $action · By $funder$notePart", adjPaint, wrapW)
                val rowH = 10f + lines.size * 12.5f
                y = writer.ensureSpace(rowH + 4f, y) { canvas ->
                    drawPageBanner(canvas, summary.trip.name, "Pool Adjustments (cont.)", "")
                }
                drawRoundedBox(writer.currentCanvas, MARGIN, y, MARGIN + CONTENT_WIDTH, y + rowH, Color.WHITE, COLOR_BORDER, 6f)
                var ry = y + 14f
                lines.forEach { line ->
                    writer.currentCanvas.drawText(line, MARGIN + 10f, ry, adjPaint)
                    ry += 12.5f
                }
                y += rowH + 4f
            }
        }
        return y
    }

    private fun drawCommonCreditDebitLedgerPage(
        writer: PdfPagedWriter,
        summary: TripAccountingSummary,
        expenses: List<ExpenseModel>,
        topUps: List<PoolTopUpModel>,
        dateTimeFmt: SimpleDateFormat
    ) {
        val rows = buildCommonLedgerRows(summary, expenses, topUps)
        var y = writer.startPage { canvas ->
            drawPageBanner(
                canvas,
                summary.trip.name,
                "Credit & Debit Statement (Passbook)",
                "All money added (Credit +) vs money spent/withdrawn (Debit −) & running balance"
            )
        }

        val legendPaint = fillPaint(COLOR_TEXT_MUTED, 8f)
        val legendLines = wrapText(
            "Credit (+) = Money added to pools or paid directly  ·  Debit (−) = Spent or removed  ·  Balance = Combined Online + Cash pools left",
            legendPaint,
            CONTENT_WIDTH - 4f
        )
        legendLines.forEach { line ->
            writer.currentCanvas.drawText(line, MARGIN + 2f, y + 10f, legendPaint)
            y += 11f
        }
        y += 6f

        val colDateX = MARGIN + 8f
        val colDescX = MARGIN + 92f
        val colDescMaxW = 196f
        val colCreditRight = MARGIN + 382f
        val colDebitRight = MARGIN + 454f
        val colBalRight = PAGE_WIDTH - MARGIN - 8f

        fun drawLedgerHeader(canvas: Canvas, startY: Float): Float {
            val headerH = 24f
            drawRoundedBox(canvas, MARGIN, startY, MARGIN + CONTENT_WIDTH, startY + headerH, COLOR_DARK_HEADER, COLOR_DARK_HEADER, 6f)
            val ty = startY + 15.5f
            canvas.drawText("Date & Time", colDateX, ty, boldPaint(Color.WHITE, 8.5f))
            canvas.drawText("Particulars & Pool", colDescX, ty, boldPaint(Color.WHITE, 8.5f))
            canvas.drawText("Credit (+)", colCreditRight, ty, rightPaint(Color.rgb(110, 231, 183), 8.5f, bold = true))
            canvas.drawText("Debit (−)", colDebitRight, ty, rightPaint(Color.rgb(252, 165, 165), 8.5f, bold = true))
            canvas.drawText("Balance", colBalRight, ty, rightPaint(Color.WHITE, 8.5f, bold = true))
            return startY + headerH
        }

        y = drawLedgerHeader(writer.currentCanvas, y)

        if (rows.isEmpty()) {
            drawRoundedBox(writer.currentCanvas, MARGIN, y + 4f, MARGIN + CONTENT_WIDTH, y + 34f, COLOR_CARD_BG, COLOR_BORDER, 6f)
            writer.currentCanvas.drawText("No pool deposits or common transactions yet.", colDateX, y + 23f, fillPaint(COLOR_TEXT_MUTED, 9.5f))
            writer.finishCurrentPage()
            return
        }

        val titlePaint = boldPaint(COLOR_TEXT_DARK, 8.8f)
        val subPaint = fillPaint(COLOR_TEXT_MUTED, 7.8f)

        rows.forEachIndexed { idx, row ->
            val titleLines = wrapText(row.title, titlePaint, colDescMaxW).take(2)
            val subLines = wrapText(row.subtitle, subPaint, colDescMaxW).take(1)
            val rowH = (12f + titleLines.size * 11f + subLines.size * 10f).coerceAtLeast(30f)

            if (y + rowH > CONTENT_BOTTOM) {
                writer.finishCurrentPage()
                y = writer.startPage { canvas ->
                    drawPageBanner(
                        canvas,
                        summary.trip.name,
                        "Credit & Debit Statement (cont.)",
                        "Chronological money in vs spent"
                    )
                }
                y = drawLedgerHeader(writer.currentCanvas, y)
            }

            val c = writer.currentCanvas
            val rowBg = if (idx % 2 == 0) Color.WHITE else COLOR_CARD_BG
            drawRoundedBox(c, MARGIN, y, MARGIN + CONTENT_WIDTH, y + rowH, rowBg, COLOR_BORDER, 0f)

            val dateStr = dateTimeFmt.format(Date(row.timestampMillis))
            c.drawText(dateStr, colDateX, y + 14f, fillPaint(COLOR_TEXT_MUTED, 7.8f))

            var dy = y + 13.5f
            titleLines.forEach { line ->
                c.drawText(line, colDescX, dy, titlePaint)
                dy += 11f
            }
            subLines.forEach { line ->
                c.drawText(line, colDescX, dy, fillPaint(row.sourceColor, 7.8f))
                dy += 10f
            }

            val numY = y + 15f
            c.drawText(
                if (row.creditPaise > 0L) "+${SplitCalculator.formatPaise(row.creditPaise)}" else "—",
                colCreditRight,
                numY,
                if (row.creditPaise > 0L) rightPaint(COLOR_EMERALD, 8.8f, bold = true) else rightPaint(COLOR_TEXT_MUTED, 8.5f)
            )
            c.drawText(
                if (row.debitPaise > 0L) "−${SplitCalculator.formatPaise(row.debitPaise)}" else "—",
                colDebitRight,
                numY,
                if (row.debitPaise > 0L) rightPaint(COLOR_CORAL, 8.8f, bold = true) else rightPaint(COLOR_TEXT_MUTED, 8.5f)
            )
            c.drawText(
                SplitCalculator.formatPaise(row.runningPoolBalancePaise),
                colBalRight,
                numY,
                rightPaint(if (row.runningPoolBalancePaise >= 0L) COLOR_TEXT_DARK else COLOR_CORAL, 8.8f, bold = true)
            )

            y += rowH
        }

        val totalCredits = rows.sumOf { it.creditPaise }
        val totalDebits = rows.sumOf { it.debitPaise }
        val closingBalance = rows.last().runningPoolBalancePaise

        val totalRowH = if (summary.settledPayments.isNotEmpty()) 52f else 34f
        if (y + totalRowH > CONTENT_BOTTOM) {
            writer.finishCurrentPage()
            y = writer.startPage { canvas ->
                drawPageBanner(canvas, summary.trip.name, "Credit & Debit Statement (Totals)", "")
            }
            y = drawLedgerHeader(writer.currentCanvas, y)
        }

        val cTot = writer.currentCanvas
        drawRoundedBox(cTot, MARGIN, y + 4f, MARGIN + CONTENT_WIDTH, y + totalRowH, COLOR_CARD_BG, COLOR_BORDER, 6f)
        val totY = y + 21f
        cTot.drawText("TOTALS", colDateX, totY, boldPaint(COLOR_TEXT_DARK, 9.5f))
        cTot.drawText("Closing Online + Cash Pools", colDescX, totY, boldPaint(COLOR_TEXT_MUTED, 8.8f))
        cTot.drawText("+${SplitCalculator.formatPaise(totalCredits)}", colCreditRight, totY, rightPaint(COLOR_EMERALD, 9.2f, bold = true))
        cTot.drawText("−${SplitCalculator.formatPaise(totalDebits)}", colDebitRight, totY, rightPaint(COLOR_CORAL, 9.2f, bold = true))
        cTot.drawText(SplitCalculator.formatPaise(closingBalance), colBalRight, totY, rightPaint(if (closingBalance >= 0L) COLOR_TEXT_DARK else COLOR_CORAL, 9.5f, bold = true))

        if (summary.settledPayments.isNotEmpty()) {
            val settledTotal = summary.totalSettledPaise
            val pendingTotal = summary.totalPendingSettlementPaise
            cTot.drawText(
                "Post-trip settlements: ${SplitCalculator.formatPaise(settledTotal)} marked paid · Remaining pending: ${SplitCalculator.formatPaise(pendingTotal)}",
                colDateX,
                y + 38f,
                boldPaint(if (pendingTotal == 0L) COLOR_EMERALD else COLOR_AMBER, 8.2f)
            )
        }

        writer.finishCurrentPage()
    }

    private fun drawGroupSpendTotalsCard(
        writer: PdfPagedWriter,
        startY: Float,
        summary: TripAccountingSummary
    ): Float {
        val onlineSpent = summary.onlinePool?.commonSpentPaise ?: 0L
        val cashSpent = summary.cashPool?.commonSpentPaise ?: 0L
        val onlineLeft = summary.onlinePool?.remainingPaise ?: 0L
        val cashLeft = summary.cashPool?.remainingPaise ?: 0L
        val directSpent = summary.memberSummaries.sumOf { it.directCommonPaidPaise }
        val totalAdjusted = (summary.onlinePool?.totalFundedPaise ?: 0L) + (summary.cashPool?.totalFundedPaise ?: 0L)
        val overPool = (summary.totalCommonSpentPaise - totalAdjusted).coerceAtLeast(0L)
        val totalPendingSettlement = summary.totalPendingSettlementPaise
        val totalSettled = summary.totalSettledPaise

        val h = if (directSpent > 0L) 128f else 112f
        val y = writer.ensureSpace(h, startY) { canvas ->
            drawPageBanner(canvas, summary.trip.name, "Trip Calculation & Budget Summary (cont.)", "")
        }
        val c = writer.currentCanvas
        drawRoundedBox(c, MARGIN, y, MARGIN + CONTENT_WIDTH, y + h, COLOR_CARD_BG, COLOR_BORDER, 10f)
        var cy = y + 18f
        c.drawText("2. Group Total Spend & Pool Summary", MARGIN + 12f, cy, boldPaint(COLOR_TEXT_DARK, 11f))
        cy += 18f

        val totalText = if (overPool > 0L) {
            "Total Common Trip Spend: ${SplitCalculator.formatPaise(summary.totalCommonSpentPaise)}  (+${SplitCalculator.formatPaise(overPool)} over pool budget)"
        } else {
            "Total Common Trip Spend: ${SplitCalculator.formatPaise(summary.totalCommonSpentPaise)}"
        }
        c.drawText(totalText, MARGIN + 12f, cy, boldPaint(if (overPool > 0L) COLOR_CORAL else COLOR_TEXT_DARK, 10.5f))
        cy += 12f

        val halfW = (CONTENT_WIDTH - 32f) / 2f
        val leftX = MARGIN + 12f
        val rightX = leftX + halfW + 8f
        drawRoundedBox(c, leftX, cy, leftX + halfW, cy + 36f, Color.WHITE, COLOR_BORDER, 6f)
        c.drawText("Online Pool Spent: ${SplitCalculator.formatPaise(onlineSpent)}", leftX + 10f, cy + 14f, boldPaint(COLOR_EMERALD, 9.2f))
        c.drawText("Money Left in Online Pool: ${SplitCalculator.formatPaise(onlineLeft)}", leftX + 10f, cy + 28f, fillPaint(if (onlineLeft >= 0L) COLOR_TEXT_MUTED else COLOR_CORAL, 8.6f))

        drawRoundedBox(c, rightX, cy, rightX + halfW, cy + 36f, Color.WHITE, COLOR_BORDER, 6f)
        c.drawText("Cash Pool Spent: ${SplitCalculator.formatPaise(cashSpent)}", rightX + 10f, cy + 14f, boldPaint(COLOR_AMBER, 9.2f))
        c.drawText("Money Left in Cash Pool: ${SplitCalculator.formatPaise(cashLeft)}", rightX + 10f, cy + 28f, fillPaint(if (cashLeft >= 0L) COLOR_TEXT_MUTED else COLOR_CORAL, 8.6f))

        cy += 48f
        if (directSpent > 0L) {
            c.drawText("Paid Directly Out-of-Pocket by Members: ${SplitCalculator.formatPaise(directSpent)}", MARGIN + 12f, cy, fillPaint(COLOR_TEXT_MUTED, 9.2f))
            cy += 16f
        }
        val settlementStatusText = if (totalPendingSettlement == 0L) {
            "Final Settlement Status: All Settled — ₹0 Remaining${if (totalSettled > 0L) " (${SplitCalculator.formatPaise(totalSettled)} settled)" else ""}"
        } else {
            "Pending Settlement Remaining: ${SplitCalculator.formatPaise(totalPendingSettlement)}${if (totalSettled > 0L) " (${SplitCalculator.formatPaise(totalSettled)} settled so far)" else ""}"
        }
        c.drawText(
            settlementStatusText,
            MARGIN + 12f,
            cy,
            boldPaint(if (totalPendingSettlement == 0L) COLOR_EMERALD else COLOR_AMBER, 9.8f)
        )
        return y + h
    }

    private fun drawMemberTotalsSection(
        writer: PdfPagedWriter,
        startY: Float,
        summary: TripAccountingSummary
    ): Float {
        val guidePaint = fillPaint(COLOR_TEXT_MUTED, 8.3f)
        val guideLines = wrapText(
            "Put In = money contributed  ·  Trip Share = their share of bills  ·  Final Balance = still to get (+) or pay (−)",
            guidePaint,
            CONTENT_WIDTH
        )
        var y = writer.ensureSpace(28f + guideLines.size * 11f, startY) { canvas ->
            drawPageBanner(canvas, summary.trip.name, "Trip Calculation & Budget Summary (cont.)", "")
        }
        writer.currentCanvas.drawText("3. Each Member's Breakdown — Plain & Easy Guide", MARGIN, y + 14f, boldPaint(COLOR_TEXT_DARK, 11f))
        y += 26f
        guideLines.forEach { line ->
            writer.currentCanvas.drawText(line, MARGIN, y, guidePaint)
            y += 11f
        }
        y += 6f

        val onlineById = summary.onlineMemberBreakdowns.associateBy { it.member.id }
        val cashById = summary.cashMemberBreakdowns.associateBy { it.member.id }
        val directById = summary.directMemberBreakdowns.associateBy { it.member.id }
        val noteMaxW = CONTENT_WIDTH - 24f

        val colSourceX = MARGIN + 12f
        val colPutRight = MARGIN + 224f
        val colUsedRight = MARGIN + 316f
        val colSettledRight = MARGIN + 412f
        val colFinalRight = PAGE_WIDTH - MARGIN - 12f

        summary.memberSummaries.forEach { ms ->
            val on = onlineById[ms.member.id]
            val ca = cashById[ms.member.id]
            val dr = directById[ms.member.id]
            val hasDirect = (dr?.totalContributedPaise ?: 0L) > 0L || (dr?.totalUsedPaise ?: 0L) > 0L
            val hasSettledAny = ms.settledPaidPaise > 0L || ms.settledReceivedPaise > 0L

            val custodianNotes = buildList {
                if (on != null && on.poolHeldPaise > 0L) {
                    add("Pool Holder Note: ${ms.member.name} holds ${SplitCalculator.formatPaise(on.poolHeldPaise)} unspent Online Pool money and returns others' unused share from it.")
                } else if (on != null && on.poolHeldPaise < 0L) {
                    add("Pool Holder Note: ${ms.member.name} covered ${SplitCalculator.formatPaise(-on.poolHeldPaise)} extra Online Pool overspend out of pocket.")
                }
                if (ca != null && ca.poolHeldPaise > 0L) {
                    add("Cash Holder Note: ${ms.member.name} holds ${SplitCalculator.formatPaise(ca.poolHeldPaise)} unspent Cash Pool money and returns others' unused cash share.")
                } else if (ca != null && ca.poolHeldPaise < 0L) {
                    add("Cash Holder Note: ${ms.member.name} covered ${SplitCalculator.formatPaise(-ca.poolHeldPaise)} extra Cash Pool overspend out of pocket.")
                }
            }
            val noteLines = custodianNotes.flatMap { wrapText(it, fillPaint(COLOR_TEXT_MUTED, 8f), noteMaxW) }

            val channelCount = 2 + (if (hasDirect) 1 else 0)
            val cardH = 44f + (channelCount * 17f) + (if (noteLines.isEmpty()) 6f else 8f + noteLines.size * 10.5f)

            y = writer.ensureSpace(cardH + 8f, y) { canvas ->
                drawPageBanner(canvas, summary.trip.name, "Member Breakdown (cont.)", "")
            }
            val c = writer.currentCanvas
            drawRoundedBox(c, MARGIN, y, MARGIN + CONTENT_WIDTH, y + cardH, Color.WHITE, COLOR_BORDER, 8f)
            drawRoundedBox(c, MARGIN + 1.5f, y + 1.5f, MARGIN + CONTENT_WIDTH - 1.5f, y + 24f, COLOR_CARD_BG, COLOR_CARD_BG, 6f)
            c.drawLine(MARGIN, y + 24f, MARGIN + CONTENT_WIDTH, y + 24f, fillPaint(COLOR_BORDER, 1f))

            c.drawText(ms.member.name, MARGIN + 12f, y + 16f, boldPaint(COLOR_TEXT_DARK, 10.8f))

            val finalBadgeText = when {
                ms.finalAdjustmentPaise == 0L && hasSettledAny -> "All Settled (₹0)"
                ms.finalAdjustmentPaise == 0L -> "Final: ₹0"
                ms.finalAdjustmentPaise > 0L -> "To Receive: ${SplitCalculator.formatPaise(ms.finalAdjustmentPaise)}"
                else -> "Needs to Pay: ${SplitCalculator.formatPaise(-ms.finalAdjustmentPaise)}"
            }
            val finalBadgeColor = if (ms.finalAdjustmentPaise >= 0L) COLOR_EMERALD else COLOR_CORAL
            c.drawText(
                "Total Share: ${SplitCalculator.formatPaise(ms.totalCommonSharePaise)}   ·   $finalBadgeText",
                PAGE_WIDTH - MARGIN - 12f,
                y + 16f,
                rightPaint(finalBadgeColor, 9.6f, bold = true)
            )

            var cy = y + 36f
            val hdrPaint = boldPaint(COLOR_TEXT_MUTED, 8f)
            c.drawText("Pool / Payment", colSourceX, cy, hdrPaint)
            c.drawText("Money Put In", colPutRight, cy, rightPaint(COLOR_TEXT_MUTED, 8f, bold = true))
            c.drawText("Trip Share", colUsedRight, cy, rightPaint(COLOR_TEXT_MUTED, 8f, bold = true))
            c.drawText("Settled", colSettledRight, cy, rightPaint(COLOR_TEXT_MUTED, 8f, bold = true))
            c.drawText("Final Balance", colFinalRight, cy, rightPaint(COLOR_TEXT_MUTED, 8f, bold = true))
            cy += 15f

            fun drawChannelRow(label: String, color: Int, breakdown: PoolMemberNetBreakdown?) {
                val put = breakdown?.totalContributedPaise ?: 0L
                val used = breakdown?.totalUsedPaise ?: 0L
                val settledPaid = breakdown?.settledPaidPaise ?: 0L
                val settledRecv = breakdown?.settledReceivedPaise ?: 0L
                val finalAdj = breakdown?.finalAdjustmentPaise ?: 0L

                val settledStr = when {
                    settledPaid > 0L && settledRecv == 0L -> "Paid ${SplitCalculator.formatPaise(settledPaid)}"
                    settledRecv > 0L && settledPaid == 0L -> "Got ${SplitCalculator.formatPaise(settledRecv)}"
                    settledPaid > 0L || settledRecv > 0L -> SplitCalculator.formatPaise(settledPaid - settledRecv, includeSign = true)
                    else -> "—"
                }
                val (finalStr, finalCol) = when {
                    finalAdj == 0L && (settledPaid > 0L || settledRecv > 0L) -> "Settled ₹0" to COLOR_EMERALD
                    finalAdj == 0L -> "₹0" to COLOR_TEXT_MUTED
                    finalAdj > 0L -> "Gets ${SplitCalculator.formatPaise(finalAdj)}" to COLOR_EMERALD
                    else -> "Pays ${SplitCalculator.formatPaise(-finalAdj)}" to COLOR_CORAL
                }

                c.drawText(label, colSourceX, cy, boldPaint(color, 9f))
                c.drawText(SplitCalculator.formatPaise(put), colPutRight, cy, rightPaint(COLOR_TEXT_DARK, 9f))
                c.drawText(SplitCalculator.formatPaise(used), colUsedRight, cy, rightPaint(COLOR_TEXT_DARK, 9f))
                c.drawText(settledStr, colSettledRight, cy, rightPaint(COLOR_TEXT_MUTED, 8.6f))
                c.drawText(finalStr, colFinalRight, cy, rightPaint(finalCol, 9f, bold = true))
                cy += 17f
            }

            drawChannelRow("Online Pool", COLOR_EMERALD, on)
            drawChannelRow("Cash Pool", COLOR_AMBER, ca)
            if (hasDirect) {
                drawChannelRow("Direct Paid", COLOR_TEXT_DARK, dr)
            }

            if (noteLines.isNotEmpty()) {
                cy += 2f
                noteLines.forEach { nLine ->
                    c.drawText(nLine, colSourceX, cy, fillPaint(COLOR_TEXT_MUTED, 8f))
                    cy += 10.5f
                }
            }
            y += cardH + 8f
        }
        return y
    }

    private fun drawSettlementQrSections(
        writer: PdfPagedWriter,
        startY: Float,
        summary: TripAccountingSummary,
        settledMap: Map<String, Boolean>,
        memberById: Map<Long, MemberModel>,
        dateTimeFmt: SimpleDateFormat
    ): Float {
        var y = startY
        val onlineUnpaid = summary.onlineTransfers.filter { settledMap[it.id] != true }
        val cashUnpaid = summary.cashTransfers.filter { settledMap[it.id] != true }
        val directUnpaid = summary.directTransfers.filter { settledMap[it.id] != true }
        val groups = listOf(
            Triple("Online Pool Settlements", COLOR_EMERALD, onlineUnpaid),
            Triple("Cash Pool Settlements", COLOR_AMBER, cashUnpaid),
            Triple("Direct Out-of-Pocket Settlements", COLOR_TEXT_DARK, directUnpaid)
        ).filter { it.third.isNotEmpty() || it.first != "Direct Out-of-Pocket Settlements" }

        groups.forEach { (sectionTitle, sectionColor, transfers) ->
            y = writer.ensureSpace(34f, y) { canvas ->
                drawPageBanner(canvas, summary.trip.name, "Settlement Transactions & QR Codes (cont.)", "")
            }
            writer.currentCanvas.drawText(sectionTitle, MARGIN, y + 14f, boldPaint(sectionColor, 11.5f))
            y += 22f

            if (transfers.isEmpty()) {
                y = writer.ensureSpace(32f, y) { canvas ->
                    drawPageBanner(canvas, summary.trip.name, "Settlement Transactions & QR Codes (cont.)", "")
                }
                drawRoundedBox(writer.currentCanvas, MARGIN, y, MARGIN + CONTENT_WIDTH, y + 28f, COLOR_CARD_BG, COLOR_BORDER, 8f)
                writer.currentCanvas.drawText("Settled up — ₹0 pending transfers.", MARGIN + 12f, y + 18f, boldPaint(COLOR_EMERALD, 9.5f))
                y += 36f
            } else {
                transfers.forEach { t ->
                    val cardH = 98f
                    y = writer.ensureSpace(cardH + 8f, y) { canvas ->
                        drawPageBanner(canvas, summary.trip.name, "Settlement Transactions & QR Codes (cont.)", "")
                    }
                    val c = writer.currentCanvas
                    drawRoundedBox(c, MARGIN, y, MARGIN + CONTENT_WIDTH, y + cardH, Color.WHITE, COLOR_BORDER, 9f)

                    val qrSize = 78f
                    val qrLeft = MARGIN + CONTENT_WIDTH - qrSize - 10f
                    val qrTop = y + 10f
                    val maxTextW = CONTENT_WIDTH - qrSize - 32f

                    var cy = y + 18f
                    c.drawText("${t.fromMember.name} → ${t.toMember.name}", MARGIN + 12f, cy, boldPaint(COLOR_TEXT_DARK, 11.5f))
                    cy += 16f
                    c.drawText("${SplitCalculator.formatPaise(t.amountPaise)}  ·  [PENDING]", MARGIN + 12f, cy, boldPaint(COLOR_AMBER, 11f))
                    cy += 15f

                    val upiLabel = if (t.toMember.upiId.isNotBlank()) "Pay To UPI: ${t.toMember.upiId}" else "Pay To UPI: Not added yet"
                    c.drawText(upiLabel, MARGIN + 12f, cy, fillPaint(COLOR_TEXT_DARK, 9.2f))
                    cy += 14f

                    val mathSummary = if (t.toBreakdown != null && t.fromBreakdown != null) {
                        "${t.toMember.name} Pending ${SplitCalculator.formatPaise(t.toBreakdown.finalAdjustmentPaise, includeSign = true)} · ${t.fromMember.name} Pending ${SplitCalculator.formatPaise(t.fromBreakdown.finalAdjustmentPaise, includeSign = true)}"
                    } else t.reason
                    wrapText(mathSummary, fillPaint(COLOR_TEXT_MUTED, 8.8f), maxTextW).take(2).forEach { line ->
                        c.drawText(line, MARGIN + 12f, cy, fillPaint(COLOR_TEXT_MUTED, 8.8f))
                        cy += 11.5f
                    }

                    if (t.toMember.upiId.isNotBlank()) {
                        val upiUri = buildUpiPaymentUri(
                            upiId = t.toMember.upiId,
                            payeeName = t.toMember.name,
                            amountPaise = t.amountPaise,
                            tripName = summary.trip.name,
                            channelLabel = t.channel.label
                        )
                        val qrBmp = generateQrBitmap(upiUri, sizePx = 240)
                        if (qrBmp != null) {
                            drawRoundedBox(c, qrLeft - 2f, qrTop - 2f, qrLeft + qrSize + 2f, qrTop + qrSize + 2f, Color.WHITE, COLOR_BORDER, 6f)
                            c.drawBitmap(qrBmp, null, RectF(qrLeft, qrTop, qrLeft + qrSize, qrTop + qrSize), null)
                            qrBmp.recycle()
                        }
                    } else {
                        drawRoundedBox(c, qrLeft, qrTop, qrLeft + qrSize, qrTop + qrSize, COLOR_CARD_BG, COLOR_BORDER, 6f)
                        c.drawText("No UPI", qrLeft + qrSize / 2f, qrTop + 42f, centerPaint(COLOR_TEXT_MUTED, 9f))
                    }

                    y += cardH + 8f
                }
            }
        }

        if (summary.settledPayments.isNotEmpty()) {
            y += 6f
            y = writer.ensureSpace(34f, y) { canvas ->
                drawPageBanner(canvas, summary.trip.name, "Settled Payments Log (cont.)", "")
            }
            writer.currentCanvas.drawText("Settled Payments Completed (${summary.settledPayments.size})", MARGIN, y + 14f, boldPaint(COLOR_EMERALD, 11.5f))
            y += 22f

            summary.settledPayments.forEach { p ->
                val fromName = memberById[p.fromMemberId]?.name ?: "Member"
                val toName = memberById[p.toMemberId]?.name ?: "Member"
                val timeText = if (p.settledAt > 0L) dateTimeFmt.format(Date(p.settledAt)) else "Marked settled"
                val rowH = 38f
                y = writer.ensureSpace(rowH + 6f, y) { canvas ->
                    drawPageBanner(canvas, summary.trip.name, "Settled Payments Log (cont.)", "")
                }
                val c = writer.currentCanvas
                drawRoundedBox(c, MARGIN, y, MARGIN + CONTENT_WIDTH, y + rowH, COLOR_CARD_BG, COLOR_BORDER, 7f)
                c.drawText("$fromName → $toName", MARGIN + 12f, y + 16f, boldPaint(COLOR_TEXT_DARK, 10.5f))
                c.drawText("${SplitCalculator.formatPaise(p.amountPaise)} · [PAID ✓]", PAGE_WIDTH - MARGIN - 12f, y + 16f, rightPaint(COLOR_EMERALD, 10.5f, bold = true))
                c.drawText("${p.channel.label} · Marked paid on $timeText", MARGIN + 12f, y + 30f, fillPaint(COLOR_TEXT_MUTED, 8.8f))
                y += rowH + 6f
            }
        }

        val totalUnpaidList = onlineUnpaid + cashUnpaid + directUnpaid
        val remainingTotal = totalUnpaidList.sumOf { it.amountPaise }
        y += 6f
        y = writer.ensureSpace(36f, y) { canvas ->
            drawPageBanner(canvas, summary.trip.name, "Final Settlement Status", "")
        }
        drawRoundedBox(writer.currentCanvas, MARGIN, y, MARGIN + CONTENT_WIDTH, y + 32f, COLOR_CARD_BG, COLOR_BORDER, 8f)
        val bannerText = if (remainingTotal == 0L) {
            "FINAL SETTLEMENT BALANCE: ₹0 PENDING — ALL PAYMENTS SETTLED"
        } else {
            "REMAINING UNPAID BALANCE: ${SplitCalculator.formatPaise(remainingTotal)} (${totalUnpaidList.size} pending)"
        }
        writer.currentCanvas.drawText(
            bannerText,
            MARGIN + CONTENT_WIDTH / 2f,
            y + 20f,
            centerPaint(if (remainingTotal == 0L) COLOR_EMERALD else COLOR_AMBER, 10.5f, bold = true)
        )
        return y + 36f
    }

    private fun drawMemberDirectoryQrGrid(
        writer: PdfPagedWriter,
        startY: Float,
        tripName: String,
        membersWithUpi: List<MemberModel>
    ): Float {
        var y = writer.ensureSpace(100f, startY) { canvas ->
            drawPageBanner(canvas, tripName, "Member UPI QR Directory (cont.)", "")
        }
        writer.currentCanvas.drawText("Each Member's Personal UPI QR (Scan any amount)", MARGIN, y + 14f, boldPaint(COLOR_TEXT_DARK, 11f))
        y += 22f

        val colW = (CONTENT_WIDTH - 10f) / 2f
        val rowH = 74f
        membersWithUpi.chunked(2).forEach { pair ->
            y = writer.ensureSpace(rowH + 8f, y) { canvas ->
                drawPageBanner(canvas, tripName, "Member UPI QR Directory (cont.)", "")
            }
            val c = writer.currentCanvas
            pair.forEachIndexed { idx, m ->
                val x = MARGIN + idx * (colW + 10f)
                drawRoundedBox(c, x, y, x + colW, y + rowH, COLOR_CARD_BG, COLOR_BORDER, 8f)
                val qrSize = 56f
                val qrX = x + colW - qrSize - 8f
                val qrY = y + 9f
                val uri = "upi://pay?pa=${Uri.encode(m.upiId.trim())}&pn=${Uri.encode(m.name.trim())}&cu=INR"
                generateQrBitmap(uri, sizePx = 180)?.let { bmp ->
                    drawRoundedBox(c, qrX - 1f, qrY - 1f, qrX + qrSize + 1f, qrY + qrSize + 1f, Color.WHITE, COLOR_BORDER, 4f)
                    c.drawBitmap(bmp, null, RectF(qrX, qrY, qrX + qrSize, qrY + qrSize), null)
                    bmp.recycle()
                }
                c.drawText(m.name, x + 10f, y + 26f, boldPaint(COLOR_TEXT_DARK, 10.5f))
                wrapText(m.upiId, fillPaint(COLOR_TEXT_MUTED, 8.5f), colW - qrSize - 24f).take(2).forEachIndexed { lIdx, line ->
                    c.drawText(line, x + 10f, y + 40f + lIdx * 11f, fillPaint(COLOR_TEXT_MUTED, 8.5f))
                }
            }
            y += rowH + 8f
        }
        return y
    }

    private fun drawPersonalSummaryPdfCard(
        writer: PdfPagedWriter,
        startY: Float,
        summary: TripAccountingSummary,
        personalExpenses: List<ExpenseModel>,
        adjustments: List<PersonalAdjustmentModel>,
        dateTimeFmt: SimpleDateFormat
    ): Float {
        val onlineSpent = personalExpenses.filter { !isPersonalCashExpense(it) }.sumOf { it.amountPaise }
        val cashSpent = personalExpenses.filter { isPersonalCashExpense(it) }.sumOf { it.amountPaise }
        val totalSpent = personalExpenses.sumOf { it.amountPaise }
        val my = summary.mySummary
        val sortedAdj = adjustments.sortedBy { it.createdAt }
        val adjH = if (sortedAdj.isEmpty()) 0f else (18f + sortedAdj.size * 13f)
        val h = 76f + adjH

        val y = writer.ensureSpace(h, startY) { canvas ->
            drawPageBanner(canvas, summary.trip.name, "Personal Wallet Report", "")
        }
        val c = writer.currentCanvas
        drawRoundedBox(c, MARGIN, y, MARGIN + CONTENT_WIDTH, y + h, COLOR_CARD_BG, COLOR_BORDER, 10f)
        var cy = y + 18f

        c.drawText("Total Personal Spend: ${SplitCalculator.formatPaise(totalSpent)}", MARGIN + 12f, cy, boldPaint(COLOR_TEXT_DARK, 12f))
        if (my != null) {
            val rem = my.myPersonalBudgetRemainingPaise
            val status = if (rem >= 0L) "Left ${SplitCalculator.formatPaise(rem)}" else "Over (+${SplitCalculator.formatPaise(-rem)})"
            c.drawText("Budget ${SplitCalculator.formatPaise(my.myPersonalBudgetCapPaise)} · $status", PAGE_WIDTH - MARGIN - 12f, cy, rightPaint(if (rem >= 0L) COLOR_EMERALD else COLOR_CORAL, 10f, bold = true))
        }
        cy += 16f
        c.drawText(
            "Online Personal: ${SplitCalculator.formatPaise(onlineSpent)}   ·   Cash Personal: ${SplitCalculator.formatPaise(cashSpent)}",
            MARGIN + 12f,
            cy,
            fillPaint(COLOR_TEXT_DARK, 10f)
        )
        cy += 16f

        if (my != null) {
            val baseCap = (my.baseBudgetPaise - my.myInitialOnlinePaise - my.myInitialCashPaise).coerceAtLeast(0L)
            c.drawText(
                "Initial Personal Cap: ${SplitCalculator.formatPaise(baseCap)}   ·   Pool Added/Removed Net: ${SplitCalculator.formatPaise(my.personalPoolAdjustmentPaise, includeSign = true)}",
                MARGIN + 12f,
                cy,
                fillPaint(COLOR_TEXT_MUTED, 9.5f)
            )
            cy += 16f
        }

        if (sortedAdj.isNotEmpty()) {
            c.drawText("Personal Pool Added / Removed:", MARGIN + 12f, cy, boldPaint(COLOR_TEXT_DARK, 9.5f))
            cy += 13f
            sortedAdj.forEach { a ->
                val note = if (a.note.isNotBlank()) " · ${a.note}" else ""
                c.drawText("• ${SplitCalculator.formatPaise(a.amountPaise, includeSign = true)} (${dateTimeFmt.format(Date(a.createdAt))}$note)", MARGIN + 16f, cy, fillPaint(COLOR_TEXT_MUTED, 9f))
                cy += 13f
            }
        }
        return y + h
    }

    private fun planPersonalTransactionLayout(
        exp: ExpenseModel,
        bitmap: Bitmap?
    ): TransactionCardLayout {
        val (imgW, imgH) = computeSideThumbSize(bitmap)
        val placement = if (imgW > 0f) ReceiptPlacement.SIDE_SHORT else ReceiptPlacement.NONE
        val textMaxW = computeTransactionTextMaxW(imgW)
        val textH = if (exp.merchant.isNotBlank()) 52f else 40f
        val cardH = if (placement == ReceiptPlacement.SIDE_SHORT) {
            maxOf(textH + 8f, imgH + 30f, 58f)
        } else {
            textH + 8f
        }
        return TransactionCardLayout(placement, textH, textMaxW, imgW, imgH, cardH)
    }

    private fun drawPersonalTransactionCard(
        canvas: Canvas,
        y: Float,
        exp: ExpenseModel,
        dateStr: String,
        layout: TransactionCardLayout,
        bitmap: Bitmap?
    ): Float {
        val h = layout.cardHeight
        drawRoundedBox(canvas, MARGIN, y, MARGIN + CONTENT_WIDTH, y + h, Color.WHITE, COLOR_BORDER, 8f)
        val isCash = isPersonalCashExpense(exp)
        val mode = if (isCash) "Cash Payment" else exp.paymentApp.ifBlank { "Online Payment" }
        val rightEdge = MARGIN + CONTENT_WIDTH - 12f

        canvas.drawText(wrapText(exp.title, boldPaint(COLOR_TEXT_DARK, 10.5f), layout.textMaxW).firstOrNull() ?: exp.title, MARGIN + 12f, y + 17f, boldPaint(COLOR_TEXT_DARK, 10.5f))
        canvas.drawText(SplitCalculator.formatPaise(exp.amountPaise), rightEdge, y + 17f, rightPaint(if (isCash) COLOR_AMBER else COLOR_EMERALD, 11f, bold = true))
        canvas.drawText("$dateStr · ${exp.category.label} · $mode", MARGIN + 12f, y + 32f, fillPaint(COLOR_TEXT_MUTED, 9f))
        if (exp.merchant.isNotBlank()) {
            canvas.drawText("To ${exp.merchant}", MARGIN + 12f, y + 45f, fillPaint(COLOR_TEXT_MUTED, 9f))
        }
        drawReceiptAtLayout(canvas, y, layout, bitmap)
        return y + h
    }

    private fun drawReceiptAtLayout(
        canvas: Canvas,
        cardTopY: Float,
        layout: TransactionCardLayout,
        bitmap: Bitmap?
    ) {
        if (bitmap == null || layout.placement != ReceiptPlacement.SIDE_SHORT || layout.imgW <= 0f || layout.imgH <= 0f) return
        val rightEdge = MARGIN + CONTENT_WIDTH - 12f
        val boxRect = RectF(rightEdge - layout.imgW, cardTopY + 22f, rightEdge, cardTopY + 22f + layout.imgH)
        drawFittedReceiptBitmap(canvas, bitmap, boxRect)
    }

    private fun drawFittedReceiptBitmap(canvas: Canvas, bitmap: Bitmap, containerRect: RectF) {
        drawRoundedBox(canvas, containerRect.left - 1f, containerRect.top - 1f, containerRect.right + 1f, containerRect.bottom + 1f, COLOR_CARD_BG, COLOR_BORDER, 4f)
        val scale = minOf(containerRect.width() / bitmap.width.toFloat(), containerRect.height() / bitmap.height.toFloat())
        val drawW = bitmap.width * scale
        val drawH = bitmap.height * scale
        val left = containerRect.left + (containerRect.width() - drawW) / 2f
        val top = containerRect.top + (containerRect.height() - drawH) / 2f
        val destRect = RectF(left, top, left + drawW, top + drawH)
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(bitmap, null, destRect, bitmapPaint)
    }

    private fun renderQrShareCardBitmap(
        tripName: String,
        transfer: SettlementTransfer,
        qrBitmap: Bitmap
    ): Bitmap {
        val w = 1080
        val h = 1320
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.rgb(8, 8, 12))

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(20, 22, 28) }
        c.drawRoundRect(RectF(48f, 48f, w - 48f, h - 48f), 44f, 44f, cardPaint)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.rgb(48, 52, 62)
        }
        c.drawRoundRect(RectF(48f, 48f, w - 48f, h - 48f), 44f, 44f, borderPaint)

        val channelColor = when (transfer.channel) {
            SettlementChannel.ONLINE_POOL -> Color.rgb(52, 211, 153)
            SettlementChannel.CASH_POOL -> Color.rgb(251, 191, 36)
            SettlementChannel.DIRECT -> Color.WHITE
        }

        c.drawText("TripSplit · ${transfer.channel.label}", w / 2f, 130f, centerPaint(channelColor, 34f, bold = true))
        c.drawText(tripName, w / 2f, 178f, centerPaint(Color.rgb(165, 170, 182), 26f))
        c.drawText("${transfer.fromMember.name} → ${transfer.toMember.name}", w / 2f, 258f, centerPaint(Color.WHITE, 46f, bold = true))
        c.drawText(SplitCalculator.formatPaise(transfer.amountPaise), w / 2f, 355f, centerPaint(channelColor, 76f, bold = true))

        val qrBg = RectF(220f, 415f, w - 220f, 415f + (w - 440f))
        val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        c.drawRoundRect(qrBg, 36f, 36f, whitePaint)
        val inset = 36f
        c.drawBitmap(qrBitmap, null, RectF(qrBg.left + inset, qrBg.top + inset, qrBg.right - inset, qrBg.bottom - inset), null)

        val afterQrY = qrBg.bottom + 72f
        c.drawText("Scan with GPay, Paytm, PhonePe or BHIM", w / 2f, afterQrY, centerPaint(Color.rgb(180, 185, 196), 27f))
        c.drawText("Payee: ${transfer.toMember.name} (${transfer.toMember.upiId})", w / 2f, afterQrY + 48f, centerPaint(Color.WHITE, 30f, bold = true))

        transfer.toBreakdown?.let { tb ->
            c.drawText(
                "Put ${SplitCalculator.formatPaise(tb.totalContributedPaise)} − Used ${SplitCalculator.formatPaise(tb.totalUsedPaise)} = Net ${SplitCalculator.formatPaise(tb.personalNetPaise, includeSign = true)}",
                w / 2f,
                afterQrY + 102f,
                centerPaint(Color.rgb(150, 155, 168), 25f)
            )
        }

        return out
    }

    private fun drawPageBanner(canvas: Canvas, tripName: String, title: String, subtitle: String): Float {
        drawRoundedBox(canvas, MARGIN, 24f, MARGIN + CONTENT_WIDTH, 82f, COLOR_DARK_HEADER, COLOR_DARK_HEADER, 10f)
        canvas.drawText(tripName.uppercase(Locale.ENGLISH), MARGIN + 14f, 43f, boldPaint(Color.rgb(52, 211, 153), 8.5f))
        canvas.drawText(title, MARGIN + 14f, 61f, boldPaint(Color.WHITE, 14f))
        if (subtitle.isNotBlank()) {
            canvas.drawText(subtitle, MARGIN + 14f, 75f, fillPaint(Color.rgb(190, 196, 208), 9f))
        }
        return 96f
    }

    private class PdfPagedWriter(
        private val pdf: PdfDocument,
        private val footerPrefix: String
    ) {
        private var pageNumber = 0
        private var activePage: PdfDocument.Page? = null
        val currentCanvas: Canvas
            get() = activePage!!.canvas

        fun startPage(drawHeader: (Canvas) -> Float): Float {
            pageNumber += 1
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            val page = pdf.startPage(info)
            activePage = page
            page.canvas.drawColor(Color.WHITE)
            return drawHeader(page.canvas)
        }

        fun ensureSpace(neededHeight: Float, currentY: Float, drawHeader: (Canvas) -> Float): Float {
            if (currentY + neededHeight <= CONTENT_BOTTOM) return currentY
            finishCurrentPage()
            return startPage(drawHeader)
        }

        fun finishCurrentPage() {
            val page = activePage ?: return
            page.canvas.drawText("$footerPrefix  ·  Page $pageNumber", PAGE_WIDTH / 2f, 822f, centerPaint(COLOR_TEXT_MUTED, 8.5f))
            pdf.finishPage(page)
            activePage = null
        }
    }

    private fun formatSplitSummary(
        expense: ExpenseModel,
        splits: List<ExpenseSplitModel>,
        memberById: Map<Long, MemberModel>
    ): String {
        if (splits.isEmpty()) return "Not split"
        return splits.joinToString(", ") { s ->
            val name = memberById[s.memberId]?.name ?: "Member"
            "$name ${SplitCalculator.formatPaise(s.shareAmountPaise)}"
        }
    }

    private fun isPersonalCashExpense(exp: ExpenseModel): Boolean =
        exp.paymentSource == PaymentSource.CASH_POOL || exp.paymentApp.equals("Cash", ignoreCase = true)

    private fun dayBoundsMillis(timestamp: Long): Pair<Long, Long> {
        val cal = Calendar.getInstance().apply {
            timeInMillis = timestamp
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val start = cal.timeInMillis
        cal.set(Calendar.HOUR_OF_DAY, 23)
        cal.set(Calendar.MINUTE, 59)
        cal.set(Calendar.SECOND, 59)
        cal.set(Calendar.MILLISECOND, 999)
        return start to cal.timeInMillis
    }

    private fun ensureExportDir(context: Context): File {
        val dir = File(context.cacheDir, "exports")
        if (!dir.exists()) dir.mkdirs()
        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { old ->
            val ageMs = now - old.lastModified()
            val isStaleTmp = old.name.endsWith(".tmp") && ageMs > 60_000L
            val isStaleNonPdf = !old.name.endsWith(".pdf") && !old.name.endsWith(".sha256") && ageMs > 24 * 60 * 60 * 1000L
            val isAncientPdf = (old.name.endsWith(".pdf") || old.name.endsWith(".sha256")) && ageMs > 7 * 24 * 60 * 60 * 1000L
            if (isStaleTmp || isStaleNonPdf || isAncientPdf) {
                old.delete()
            }
        }
        return dir
    }

    private fun decodeFullReceiptBitmap(path: String): Bitmap? {
        return runCatching {
            val file = File(path)
            if (!file.exists()) return null
            // Keep native screenshot resolution (no downsampling) so PDF pinch-zoom remains sharp
            BitmapFactory.decodeFile(path) ?: run {
                val fallbackOpts = BitmapFactory.Options().apply { inSampleSize = 2 }
                BitmapFactory.decodeFile(path, fallbackOpts)
            }
        }.getOrNull()
    }

    private fun sanitizeFilename(raw: String): String {
        return raw.trim().replace(Regex("[^A-Za-z0-9._-]+"), "_").ifBlank { "Trip" }
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (text.isBlank()) return emptyList()
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var current = ""
        words.forEach { word ->
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = candidate
            } else {
                if (current.isNotEmpty()) lines.add(current)
                current = if (paint.measureText(word) <= maxWidth) {
                    word
                } else {
                    word.take(((maxWidth / paint.measureText("M")).toInt()).coerceAtLeast(8)) + "…"
                }
            }
        }
        if (current.isNotEmpty()) lines.add(current)
        return lines
    }

    private fun drawRoundedBox(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        fillColor: Int,
        borderColor: Int,
        radius: Float
    ) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor }
        val rect = RectF(left, top, right, bottom)
        canvas.drawRoundRect(rect, radius, radius, fill)
        if (borderColor != fillColor) {
            val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1f
                color = borderColor
            }
            canvas.drawRoundRect(rect, radius, radius, stroke)
        }
    }

    private fun fillPaint(color: Int, textSize: Float): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.textSize = textSize
        this.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }

    private fun boldPaint(color: Int, textSize: Float): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.textSize = textSize
        this.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    private fun rightPaint(color: Int, textSize: Float, bold: Boolean = false): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.textSize = textSize
        this.textAlign = Paint.Align.RIGHT
        this.typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun centerPaint(color: Int, textSize: Float, bold: Boolean = false): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.textSize = textSize
        this.textAlign = Paint.Align.CENTER
        this.typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }
}
