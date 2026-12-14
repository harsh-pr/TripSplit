package com.tripsplit.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tripsplit.app.domain.*
import com.tripsplit.app.export.TripReportExporter
import com.tripsplit.app.ui.components.AnimatedRupeeText
import com.tripsplit.app.ui.components.BouncyCard
import com.tripsplit.app.ui.components.SlidingPillTabs
import com.tripsplit.app.ui.components.UpiQrDialog
import com.tripsplit.app.ui.theme.AmoledColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class PoolBreakdownSheetData(
    val channel: SettlementChannel,
    val title: String,
    val accent: Color,
    val poolSummary: PoolSummary?,
    val breakdowns: List<PoolMemberNetBreakdown>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettleScreen(
    summary: TripAccountingSummary,
    expenses: List<ExpenseModel>,
    splits: List<ExpenseSplitModel>,
    topUps: List<PoolTopUpModel>,
    personalAdjustments: List<PersonalAdjustmentModel>,
    settledMap: Map<String, Boolean>,
    onBack: () -> Unit,
    onUpdateMemberUpi: (memberId: Long, upiId: String) -> Unit,
    onToggleTripEnded: (Boolean) -> Unit,
    onMarkTransferPaid: (SettlementTransfer) -> Unit,
    onUndoSettledPayment: (recordKey: String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var includeUnloggedCash by remember { mutableStateOf(true) }
    var activeQrTransfer by remember { mutableStateOf<SettlementTransfer?>(null) }
    var activeMathTransfer by remember { mutableStateOf<SettlementTransfer?>(null) }
    var activeBreakdownSheet by remember { mutableStateOf<PoolBreakdownSheetData?>(null) }
    var showShareSheet by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var showUpiEditor by remember { mutableStateOf(false) }

    val upiDrafts = remember(summary.members) {
        mutableStateMapOf<Long, String>().apply {
            summary.members.forEach { put(it.id, it.upiId) }
        }
    }

    activeQrTransfer?.let { transfer ->
        if (transfer.toMember.upiId.isBlank()) {
            showUpiEditor = true
            activeQrTransfer = null
        } else {
            UpiQrDialog(
                transfer = transfer,
                tripName = summary.trip.name,
                onDismiss = { activeQrTransfer = null },
                onMarkSettled = { onMarkTransferPaid(transfer) }
            )
        }
    }

    activeBreakdownSheet?.let { sheetData ->
        ModalBottomSheet(
            onDismissRequest = { activeBreakdownSheet = null },
            containerColor = AmoledColors.Surface,
            contentColor = AmoledColors.TextPrimary,
            dragHandle = { BottomSheetDefaults.DragHandle(color = AmoledColors.BorderStrong) },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            PoolBreakdownBottomSheetContent(data = sheetData)
        }
    }

    activeMathTransfer?.let { transfer ->
        ModalBottomSheet(
            onDismissRequest = { activeMathTransfer = null },
            containerColor = AmoledColors.Surface,
            contentColor = AmoledColors.TextPrimary,
            dragHandle = { BottomSheetDefaults.DragHandle(color = AmoledColors.BorderStrong) },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            TransferMathBottomSheetContent(
                transfer = transfer,
                onOpenQr = {
                    activeMathTransfer = null
                    if (transfer.toMember.upiId.isBlank()) {
                        showUpiEditor = true
                    } else {
                        activeQrTransfer = transfer
                    }
                }
            )
        }
    }

    if (showShareSheet) {
        ModalBottomSheet(
            onDismissRequest = { if (!isExporting) showShareSheet = false },
            containerColor = AmoledColors.Surface,
            contentColor = AmoledColors.TextPrimary,
            dragHandle = { BottomSheetDefaults.DragHandle(color = AmoledColors.BorderStrong) },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            ShareSummaryBottomSheetContent(
                summary = summary,
                expenses = expenses,
                topUps = topUps,
                personalAdjustments = personalAdjustments,
                settledMap = settledMap,
                isExporting = isExporting,
                onShareCommonPdf = {
                    if (isExporting) return@ShareSummaryBottomSheetContent
                    isExporting = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                val file = TripReportExporter.exportCommonPdfReport(
                                    context = context,
                                    summary = summary,
                                    expenses = expenses,
                                    splits = splits,
                                    topUps = topUps,
                                    settledMap = settledMap
                                )
                                val uri = TripReportExporter.getShareUri(context, file)
                                val msg = TripReportExporter.buildCommonShareMessage(summary, topUps, settledMap)
                                uri to msg
                            }
                        }
                        isExporting = false
                        result.onSuccess { (uri, msg) ->
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/pdf"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                putExtra(Intent.EXTRA_SUBJECT, "${summary.trip.name} — Common Trip Report")
                                putExtra(Intent.EXTRA_TEXT, msg)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Share Common Trip PDF"))
                        }.onFailure { err ->
                            Toast.makeText(context, "Could not build PDF: ${err.message}", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onShareCommonMessage = {
                    val msg = TripReportExporter.buildCommonShareMessage(summary, topUps, settledMap)
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, msg)
                    }
                    context.startActivity(Intent.createChooser(sendIntent, "Share Common Summary"))
                },
                onCopyCommonMessage = {
                    val msg = TripReportExporter.buildCommonShareMessage(summary, topUps, settledMap)
                    copyToClipboard(context, "Common Trip Summary", msg)
                    Toast.makeText(context, "Common summary copied", Toast.LENGTH_SHORT).show()
                },
                onShareUnpaidQrs = { targetTransfers ->
                    if (isExporting || targetTransfers.isEmpty()) return@ShareSummaryBottomSheetContent
                    isExporting = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                val qrFiles = TripReportExporter.exportUnpaidQrPngs(
                                    context = context,
                                    tripName = summary.trip.name,
                                    unpaidTransfers = targetTransfers,
                                    tripId = summary.trip.id
                                )
                                val msg = TripReportExporter.buildCommonShareMessage(summary, topUps, settledMap)
                                qrFiles to msg
                            }
                        }
                        isExporting = false
                        result.onSuccess { (qrFiles, msg) ->
                            if (qrFiles.isEmpty()) {
                                Toast.makeText(context, "Add missing UPI IDs to generate QRs", Toast.LENGTH_SHORT).show()
                                showUpiEditor = true
                            } else if (qrFiles.size == 1) {
                                val single = qrFiles.first()
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "image/png"
                                    putExtra(Intent.EXTRA_STREAM, single.uri)
                                    putExtra(
                                        Intent.EXTRA_TEXT,
                                        "${single.transfer.fromMember.name} → ${single.transfer.toMember.name}: ${SplitCalculator.formatPaise(single.transfer.amountPaise)} (${single.transfer.channel.label})\nUPI: ${single.transfer.toMember.upiId}"
                                    )
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Share Payment QR"))
                            } else {
                                val uris = ArrayList<Uri>(qrFiles.map { it.uri })
                                val sendIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                    type = "image/png"
                                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                                    putExtra(Intent.EXTRA_TEXT, msg)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Share Unpaid Payment QRs"))
                            }
                        }.onFailure { err ->
                            Toast.makeText(context, "Could not generate QR images: ${err.message}", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onOpenMissingUpi = {
                    showShareSheet = false
                    showUpiEditor = true
                },
                onSharePersonalPdf = {
                    if (isExporting) return@ShareSummaryBottomSheetContent
                    isExporting = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                val file = TripReportExporter.exportPersonalPdfReport(
                                    context = context,
                                    summary = summary,
                                    expenses = expenses,
                                    personalAdjustments = personalAdjustments
                                )
                                TripReportExporter.getShareUri(context, file) to
                                    TripReportExporter.buildPersonalShareMessage(summary, expenses, personalAdjustments)
                            }
                        }
                        isExporting = false
                        result.onSuccess { (uri, msg) ->
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/pdf"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                putExtra(Intent.EXTRA_SUBJECT, "${summary.trip.name} — Personal Wallet Report")
                                putExtra(Intent.EXTRA_TEXT, msg)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Share Personal Report PDF"))
                        }.onFailure { err ->
                            Toast.makeText(context, "Could not build Personal PDF: ${err.message}", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onSharePersonalMessage = {
                    val msg = TripReportExporter.buildPersonalShareMessage(summary, expenses, personalAdjustments)
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, msg)
                    }
                    context.startActivity(Intent.createChooser(sendIntent, "Share Personal Summary"))
                },
                onCopyPersonalMessage = {
                    val msg = TripReportExporter.buildPersonalShareMessage(summary, expenses, personalAdjustments)
                    copyToClipboard(context, "Personal Trip Summary", msg)
                    Toast.makeText(context, "Personal summary copied", Toast.LENGTH_SHORT).show()
                }
            )
        }
    }

    val isTripEnded = summary.trip.status == TripStatus.SETTLED
    val hasMissingUpiForReceivers = summary.transfers.any { it.toMember.upiId.isBlank() }
    val memberById = remember(summary.members) { summary.members.associateBy { it.id } }
    val onlineSettledPayments = remember(summary.settledPayments) {
        summary.settledPayments.filter { it.channel == SettlementChannel.ONLINE_POOL }
    }
    val cashSettledPayments = remember(summary.settledPayments) {
        summary.settledPayments.filter { it.channel == SettlementChannel.CASH_POOL }
    }
    val directSettledPayments = remember(summary.settledPayments) {
        summary.settledPayments.filter { it.channel == SettlementChannel.DIRECT }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledColors.Black),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = AmoledColors.TextPrimary)
                    }
                    Column {
                        Text("Trip Summary & Settle", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = AmoledColors.TextPrimary)
                        Text(summary.trip.name, fontSize = 12.sp, color = AmoledColors.TextSecondary)
                    }
                }

                IconButton(onClick = { showShareSheet = true }) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share summary", tint = AmoledColors.TextPrimary)
                }
            }
        }

        // BOX 1: Your Trip Expense Summary
        item {
            summary.mySummary?.let { my ->
                val displayTotal = if (!my.hasCashExpenseData && includeUnloggedCash) {
                    my.myTotalWithUnloggedCashPaise
                } else {
                    my.myTotalLoggedSpendPaise
                }
                val displayRemaining = my.totalBudgetPaise - displayTotal
                val overTotalBudgetPaise = (displayTotal - my.totalBudgetPaise).coerceAtLeast(0L)
                val personalOverPaise = (my.myPersonalSpendPaise - my.myPersonalBudgetCapPaise).coerceAtLeast(0L)

                BouncyCard(
                    backgroundBrush = AmoledColors.HeroCardBrush,
                    borderColor = AmoledColors.Border
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Person, contentDescription = null, tint = AmoledColors.TextPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Your Trip Expense Summary", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AmoledColors.TextPrimary)
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column {
                                Text("Your Total Trip Spend", fontSize = 11.sp, color = AmoledColors.TextSecondary)
                                Row(verticalAlignment = Alignment.Bottom) {
                                    AnimatedRupeeText(
                                        paise = displayTotal,
                                        style = androidx.compose.material3.MaterialTheme.typography.headlineLarge,
                                        color = AmoledColors.TextPrimary
                                    )
                                    if (overTotalBudgetPaise > 0L) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "(+${SplitCalculator.formatPaise(overTotalBudgetPaise)})",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = AmoledColors.Coral,
                                            modifier = Modifier.padding(bottom = 5.dp)
                                        )
                                    }
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "of ${SplitCalculator.formatPaise(my.totalBudgetPaise)} budget",
                                    fontSize = 11.sp,
                                    color = AmoledColors.TextSecondary
                                )
                                Text(
                                    text = if (displayRemaining >= 0)
                                        "${SplitCalculator.formatPaise(displayRemaining)} saved"
                                    else
                                        "Over (+${SplitCalculator.formatPaise(overTotalBudgetPaise)})",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (displayRemaining >= 0) AmoledColors.Emerald else AmoledColors.Coral
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider(color = AmoledColors.BorderSoft)
                        Spacer(Modifier.height(10.dp))

                        SummaryLine(
                            label = "Common Online Share",
                            value = SplitCalculator.formatPaise(my.myCommonOnlineSharePaise),
                            color = AmoledColors.Emerald
                        )
                        SummaryLine(
                            label = if (my.hasCashExpenseData) "Common Cash Share"
                            else if (includeUnloggedCash) "Common Cash (contributed, unlogged)"
                            else "Common Cash Share (no data yet)",
                            value = if (my.hasCashExpenseData) SplitCalculator.formatPaise(my.myCommonCashSharePaise)
                            else if (includeUnloggedCash) SplitCalculator.formatPaise(my.unloggedCashContributionPaise)
                            else "₹0",
                            color = AmoledColors.Amber
                        )
                        if (my.myCommonDirectSharePaise > 0L) {
                            SummaryLine(
                                label = "Common Direct Share",
                                value = SplitCalculator.formatPaise(my.myCommonDirectSharePaise),
                                color = AmoledColors.TextSecondary
                            )
                        }

                        Spacer(Modifier.height(6.dp))
                        HorizontalDivider(color = AmoledColors.BorderSoft)
                        Spacer(Modifier.height(6.dp))

                        SummaryLine(
                            label = "Personal Spend (of ${SplitCalculator.formatPaise(my.myPersonalBudgetCapPaise)})",
                            value = if (personalOverPaise > 0L) {
                                "${SplitCalculator.formatPaise(my.myPersonalSpendPaise)} (+${SplitCalculator.formatPaise(personalOverPaise)})"
                            } else {
                                SplitCalculator.formatPaise(my.myPersonalSpendPaise)
                            },
                            color = if (personalOverPaise > 0L) AmoledColors.Coral else AmoledColors.TextPrimary
                        )

                        summary.memberSummaries.firstOrNull { it.member.id == my.primaryMember.id }?.let { mySummaryRow ->
                            if (summary.transfers.isNotEmpty() || summary.settledPayments.isNotEmpty()) {
                                val myAdj = mySummaryRow.finalAdjustmentPaise
                                val adjText = when {
                                    myAdj == 0L -> "Settled ₹0"
                                    myAdj > 0L -> "Receives ${SplitCalculator.formatPaise(myAdj)}"
                                    else -> "To Pay ${SplitCalculator.formatPaise(-myAdj)}"
                                }
                                SummaryLine(
                                    label = "Your Pending Settlement",
                                    value = adjText,
                                    color = when {
                                        myAdj == 0L -> AmoledColors.Emerald
                                        myAdj > 0L -> AmoledColors.Emerald
                                        else -> AmoledColors.Coral
                                    }
                                )
                            }
                        }

                        if (!my.hasCashExpenseData) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Count unlogged cash pool contribution",
                                    fontSize = 12.sp,
                                    color = AmoledColors.TextSecondary,
                                    modifier = Modifier.weight(1f).padding(end = 10.dp)
                                )
                                Switch(
                                    checked = includeUnloggedCash,
                                    onCheckedChange = { includeUnloggedCash = it },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.Black,
                                        checkedTrackColor = AmoledColors.AccentWhite,
                                        uncheckedThumbColor = AmoledColors.TextSecondary,
                                        uncheckedTrackColor = AmoledColors.SurfaceHighlight
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        // BOX 2: Group Common Summary (2-col clean Online/Cash row + over-funded indicator)
        item {
            val totalOnlineCommon = summary.onlinePool?.commonSpentPaise ?: 0L
            val totalCashCommon = summary.cashPool?.commonSpentPaise ?: 0L
            val onlineLeft = summary.onlinePool?.remainingPaise ?: 0L
            val cashLeft = summary.cashPool?.remainingPaise ?: 0L
            val totalCommonContrib = summary.memberSummaries.sumOf { it.totalContributedPaise }
            val commonOverFundedPaise = (summary.totalCommonSpentPaise - totalCommonContrib).coerceAtLeast(0L)

            BouncyCard {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        ) {
                            Icon(Icons.Rounded.Groups, contentDescription = null, tint = AmoledColors.TextPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Group Common Summary (${summary.members.size} members)",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AmoledColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (summary.transfers.isNotEmpty() || summary.settledPayments.isNotEmpty()) {
                            val pendingTotal = summary.totalPendingSettlementPaise
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = AmoledColors.SurfaceElevated,
                                border = BorderStroke(1.dp, AmoledColors.BorderSoft)
                            ) {
                                Text(
                                    text = if (pendingTotal == 0L) "Settled ₹0" else "Pending ${SplitCalculator.formatPaise(pendingTotal)}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (pendingTotal == 0L) AmoledColors.Emerald else AmoledColors.Amber,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column {
                            Text("Total Common Spent", fontSize = 11.sp, color = AmoledColors.TextSecondary)
                            Row(verticalAlignment = Alignment.Bottom) {
                                AnimatedRupeeText(
                                    paise = summary.totalCommonSpentPaise,
                                    style = androidx.compose.material3.MaterialTheme.typography.headlineMedium,
                                    color = AmoledColors.TextPrimary
                                )
                                if (commonOverFundedPaise > 0L) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "(+${SplitCalculator.formatPaise(commonOverFundedPaise)})",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = AmoledColors.Coral,
                                        modifier = Modifier.padding(bottom = 3.dp)
                                    )
                                }
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Common Funded", fontSize = 10.sp, color = AmoledColors.TextMuted)
                            Text(
                                text = SplitCalculator.formatPaise(totalCommonContrib),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AmoledColors.TextSecondary
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // Clean 2-column Online vs Cash spent/left layout (prevents line wrapping)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Online Spent", fontSize = 10.sp, color = AmoledColors.TextMuted)
                            Text(
                                text = SplitCalculator.formatPaise(totalOnlineCommon),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AmoledColors.Emerald,
                                maxLines = 1
                            )
                            Text(
                                text = if (onlineLeft >= 0L) "Left ${SplitCalculator.formatPaise(onlineLeft)}"
                                else "Over (+${SplitCalculator.formatPaise(-onlineLeft)})",
                                fontSize = 11.sp,
                                color = if (onlineLeft >= 0L) AmoledColors.TextSecondary else AmoledColors.Coral,
                                maxLines = 1
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text("Cash Spent", fontSize = 10.sp, color = AmoledColors.TextMuted)
                            Text(
                                text = SplitCalculator.formatPaise(totalCashCommon),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AmoledColors.Amber,
                                maxLines = 1
                            )
                            Text(
                                text = if (cashLeft >= 0L) "Left ${SplitCalculator.formatPaise(cashLeft)}"
                                else "Over (+${SplitCalculator.formatPaise(-cashLeft)})",
                                fontSize = 11.sp,
                                color = if (cashLeft >= 0L) AmoledColors.TextSecondary else AmoledColors.Coral,
                                maxLines = 1
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = AmoledColors.BorderSoft)
                    Spacer(Modifier.height(8.dp))

                    summary.memberSummaries.forEach { ms ->
                        val hasMemberSettled = ms.settledPaidPaise > 0L || ms.settledReceivedPaise > 0L
                        val adj = ms.finalAdjustmentPaise
                        val settledDetail = buildString {
                            append("Paid ${SplitCalculator.formatPaise(ms.totalContributedPaise)} · Share ${SplitCalculator.formatPaise(ms.totalCommonSharePaise)}")
                            if (ms.settledPaidPaise > 0L) append(" · Settled out ${SplitCalculator.formatPaise(ms.settledPaidPaise)}")
                            if (ms.settledReceivedPaise > 0L) append(" · Recv ${SplitCalculator.formatPaise(ms.settledReceivedPaise)}")
                        }
                        val rightText = when {
                            adj == 0L && hasMemberSettled -> "Settled ₹0"
                            adj == 0L -> "₹0"
                            else -> SplitCalculator.formatPaise(adj, includeSign = true)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp)
                            ) {
                                Text(
                                    text = ms.member.name,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = AmoledColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = settledDetail,
                                    fontSize = 11.sp,
                                    color = AmoledColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = rightText,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (adj >= 0L) AmoledColors.Emerald else AmoledColors.Coral,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        // Member UPI IDs (auto-save on typing, Hide button works cleanly)
        item {
            BouncyCard(onClick = { showUpiEditor = !showUpiEditor }) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Member UPI IDs", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AmoledColors.TextPrimary)
                            Text(
                                text = if (hasMissingUpiForReceivers) "Tap to add missing UPI IDs (auto-saves)"
                                else "Tap to edit saved UPI IDs (auto-saves)",
                                fontSize = 11.sp,
                                color = if (hasMissingUpiForReceivers) AmoledColors.Amber else AmoledColors.TextSecondary
                            )
                        }
                        Text(if (showUpiEditor) "Hide" else "Edit", fontSize = 12.sp, color = AmoledColors.TextPrimary)
                    }

                    AnimatedVisibility(
                        visible = showUpiEditor,
                        enter = fadeIn(tween(180)) + expandVertically(tween(220, easing = FastOutSlowInEasing)),
                        exit = fadeOut(tween(120)) + shrinkVertically(tween(200, easing = FastOutSlowInEasing))
                    ) {
                        Column(modifier = Modifier.padding(top = 10.dp)) {
                            summary.members.forEach { member ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                ) {
                                    AmoledTextField(
                                        value = upiDrafts[member.id].orEmpty(),
                                        onValueChange = { newValue ->
                                            upiDrafts[member.id] = newValue
                                            onUpdateMemberUpi(member.id, newValue)
                                        },
                                        label = "${member.name}'s UPI ID",
                                        placeholder = "name@okicici",
                                        capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.None
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Clean Separate Pool Settlement Cards (tap "Breakdown" for full member math, tap row for transaction math)
        item(key = "settlement_online") {
            PoolSettlementCard(
                channel = SettlementChannel.ONLINE_POOL,
                title = "Online Pool Settlement",
                icon = Icons.Rounded.AccountBalanceWallet,
                accent = AmoledColors.Emerald,
                poolSummary = summary.onlinePool,
                breakdowns = summary.onlineMemberBreakdowns,
                transfers = summary.onlineTransfers,
                settledPayments = onlineSettledPayments,
                memberById = memberById,
                emptyText = "Online Pool is settled up — ₹0 transfers needed.",
                onOpenPoolBreakdown = {
                    activeBreakdownSheet = PoolBreakdownSheetData(
                        channel = SettlementChannel.ONLINE_POOL,
                        title = "Online Pool Net Breakdown",
                        accent = AmoledColors.Emerald,
                        poolSummary = summary.onlinePool,
                        breakdowns = summary.onlineMemberBreakdowns
                    )
                },
                onOpenTransferMath = { activeMathTransfer = it },
                onMarkTransferPaid = onMarkTransferPaid,
                onUndoSettledPayment = onUndoSettledPayment,
                onQrClick = { transfer ->
                    if (transfer.toMember.upiId.isBlank()) showUpiEditor = true
                    else activeQrTransfer = transfer
                }
            )
        }

        item(key = "settlement_cash") {
            PoolSettlementCard(
                channel = SettlementChannel.CASH_POOL,
                title = "Cash Pool Settlement",
                icon = Icons.Rounded.Payments,
                accent = AmoledColors.Amber,
                poolSummary = summary.cashPool,
                breakdowns = summary.cashMemberBreakdowns,
                transfers = summary.cashTransfers,
                settledPayments = cashSettledPayments,
                memberById = memberById,
                emptyText = "Cash Pool is settled up — ₹0 transfers needed.",
                onOpenPoolBreakdown = {
                    activeBreakdownSheet = PoolBreakdownSheetData(
                        channel = SettlementChannel.CASH_POOL,
                        title = "Cash Pool Net Breakdown",
                        accent = AmoledColors.Amber,
                        poolSummary = summary.cashPool,
                        breakdowns = summary.cashMemberBreakdowns
                    )
                },
                onOpenTransferMath = { activeMathTransfer = it },
                onMarkTransferPaid = onMarkTransferPaid,
                onUndoSettledPayment = onUndoSettledPayment,
                onQrClick = { transfer ->
                    if (transfer.toMember.upiId.isBlank()) showUpiEditor = true
                    else activeQrTransfer = transfer
                }
            )
        }

        if (summary.directTransfers.isNotEmpty() || directSettledPayments.isNotEmpty()) {
            item(key = "settlement_direct") {
                PoolSettlementCard(
                    channel = SettlementChannel.DIRECT,
                    title = "Direct Out-of-Pocket Settlement",
                    icon = Icons.Rounded.Groups,
                    accent = AmoledColors.TextPrimary,
                    poolSummary = null,
                    breakdowns = summary.directMemberBreakdowns,
                    transfers = summary.directTransfers,
                    settledPayments = directSettledPayments,
                    memberById = memberById,
                    emptyText = "Direct expenses are settled up — ₹0 transfers needed.",
                    onOpenPoolBreakdown = {
                        activeBreakdownSheet = PoolBreakdownSheetData(
                            channel = SettlementChannel.DIRECT,
                            title = "Direct Paid Breakdown",
                            accent = AmoledColors.TextPrimary,
                            poolSummary = null,
                            breakdowns = summary.directMemberBreakdowns
                        )
                    },
                    onOpenTransferMath = { activeMathTransfer = it },
                    onMarkTransferPaid = onMarkTransferPaid,
                    onUndoSettledPayment = onUndoSettledPayment,
                    onQrClick = { transfer ->
                        if (transfer.toMember.upiId.isBlank()) showUpiEditor = true
                        else activeQrTransfer = transfer
                    }
                )
            }
        }

        item {
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = { onToggleTripEnded(!isTripEnded) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isTripEnded) AmoledColors.SurfaceElevated else AmoledColors.AccentWhite,
                    contentColor = if (isTripEnded) AmoledColors.TextPrimary else Color.Black
                )
            ) {
                Text(
                    text = if (isTripEnded) "Re-open Trip (Mark Active)" else "Mark Trip Ended & Settled",
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(100.dp))
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String, color: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = AmoledColors.TextSecondary,
            modifier = Modifier.weight(1f).padding(end = 10.dp)
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = color,
            maxLines = 1,
            softWrap = false
        )
    }
}

private data class ChannelCopy(
    val contribVerb: String,
    val usedVerb: String,
    val heldVerb: String
)

private fun channelCopyFor(channel: SettlementChannel): ChannelCopy = when (channel) {
    SettlementChannel.ONLINE_POOL -> ChannelCopy("Online Contributed", "Online Used", "Online Pool Held")
    SettlementChannel.CASH_POOL -> ChannelCopy("Cash Contributed", "Cash Used", "Cash Pool Held")
    SettlementChannel.DIRECT -> ChannelCopy("Paid Directly", "Direct Share", "Pool Held")
}

@Composable
private fun PoolSettlementCard(
    channel: SettlementChannel,
    title: String,
    icon: ImageVector,
    accent: Color,
    poolSummary: PoolSummary?,
    breakdowns: List<PoolMemberNetBreakdown>,
    transfers: List<SettlementTransfer>,
    settledPayments: List<SettlementPaymentModel>,
    memberById: Map<Long, MemberModel>,
    emptyText: String,
    onOpenPoolBreakdown: () -> Unit,
    onOpenTransferMath: (SettlementTransfer) -> Unit,
    onMarkTransferPaid: (SettlementTransfer) -> Unit,
    onUndoSettledPayment: (String) -> Unit,
    onQrClick: (SettlementTransfer) -> Unit
) {
    val pendingTotalPaise = transfers.sumOf { it.amountPaise }
    val dateTimeFmt = remember { SimpleDateFormat("dd MMM, h:mm a", Locale.ENGLISH) }

    BouncyCard(borderColor = AmoledColors.Border) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AmoledColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (breakdowns.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = AmoledColors.SurfaceElevated,
                        border = BorderStroke(1.dp, AmoledColors.BorderSoft),
                        modifier = Modifier.clickable(onClick = onOpenPoolBreakdown)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Breakdown",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = accent
                            )
                            Spacer(Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (poolSummary != null) {
                    val leftOrOver = if (poolSummary.remainingPaise >= 0L) {
                        "Pool Left ${SplitCalculator.formatPaise(poolSummary.remainingPaise)}"
                    } else {
                        "Over (+${SplitCalculator.formatPaise(-poolSummary.remainingPaise)})"
                    }
                    Text(
                        text = "Held by ${poolSummary.custodianName} · Funded ${SplitCalculator.formatPaise(poolSummary.totalFundedPaise)} · $leftOrOver",
                        fontSize = 11.sp,
                        color = AmoledColors.TextSecondary,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text(
                        text = "Out-of-pocket shared payments",
                        fontSize = 11.sp,
                        color = AmoledColors.TextSecondary,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = if (pendingTotalPaise == 0L) "Settled ₹0" else "Pending ${SplitCalculator.formatPaise(pendingTotalPaise)}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (pendingTotalPaise == 0L) AmoledColors.Emerald else accent,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = AmoledColors.BorderSoft)

            if (transfers.isEmpty()) {
                Text(
                    text = emptyText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (settledPayments.isNotEmpty()) AmoledColors.Emerald else AmoledColors.TextSecondary,
                    modifier = Modifier.padding(top = 12.dp)
                )
            } else {
                transfers.forEachIndexed { index, transfer ->
                    val receiverNetHint = transfer.toBreakdown?.let { tb ->
                        val putWord = if (channel == SettlementChannel.DIRECT) "Paid" else "Put"
                        val usedWord = if (channel == SettlementChannel.DIRECT) "Share" else "Used"
                        val base = "$putWord ${SplitCalculator.formatPaise(tb.totalContributedPaise)} − $usedWord ${SplitCalculator.formatPaise(tb.totalUsedPaise)} = ${SplitCalculator.formatPaise(tb.personalNetPaise, includeSign = true)}"
                        if (tb.settledReceivedPaise > 0L || tb.settledPaidPaise > 0L) {
                            "$base · Pending ${SplitCalculator.formatPaise(tb.finalAdjustmentPaise)}"
                        } else base
                    } ?: transfer.reason

                    if (index > 0) {
                        HorizontalDivider(color = AmoledColors.BorderSoft)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenTransferMath(transfer) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        ) {
                            IconButton(
                                onClick = { onMarkTransferPaid(transfer) },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = "Mark payment as paid",
                                    tint = AmoledColors.TextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "${transfer.fromMember.name} → ${transfer.toMember.name}",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AmoledColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = SplitCalculator.formatPaise(transfer.amountPaise),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = accent,
                                        maxLines = 1
                                    )
                                }
                                Text(
                                    text = "$receiverNetHint · Tap ○ to mark paid",
                                    fontSize = 10.sp,
                                    color = AmoledColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = { onQrClick(transfer) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, AmoledColors.BorderStrong),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = AmoledColors.TextPrimary, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (transfer.toMember.upiId.isBlank()) "Add UPI" else "QR",
                                fontSize = 11.sp,
                                color = AmoledColors.TextPrimary
                            )
                        }
                    }
                }
            }

            if (settledPayments.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = AmoledColors.BorderSoft)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Settled Payments (${settledPayments.size})",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AmoledColors.Emerald
                )
                Spacer(Modifier.height(4.dp))
                settledPayments.forEach { payment ->
                    val fromName = memberById[payment.fromMemberId]?.name ?: "Member"
                    val toName = memberById[payment.toMemberId]?.name ?: "Member"
                    val paidTime = if (payment.settledAt > 0L) dateTimeFmt.format(Date(payment.settledAt)) else "Marked paid"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Paid",
                                tint = AmoledColors.Emerald,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "$fromName → $toName · ${SplitCalculator.formatPaise(payment.amountPaise)}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = AmoledColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Paid · $paidTime",
                                    fontSize = 10.sp,
                                    color = AmoledColors.TextMuted,
                                    maxLines = 1
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = AmoledColors.SurfaceElevated,
                            border = BorderStroke(1.dp, AmoledColors.BorderSoft),
                            modifier = Modifier.clickable { onUndoSettledPayment(payment.recordKey) }
                        ) {
                            Text(
                                text = "Undo",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                color = AmoledColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PoolBreakdownBottomSheetContent(data: PoolBreakdownSheetData) {
    val copy = channelCopyFor(data.channel)
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.70f).dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp)
    ) {
        Text(data.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AmoledColors.TextPrimary)
        data.poolSummary?.let { pool ->
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Held by ${pool.custodianName} · Funded ${SplitCalculator.formatPaise(pool.totalFundedPaise)} − Used ${SplitCalculator.formatPaise(pool.totalSpentPaise)} = ${
                    if (pool.remainingPaise >= 0L) "Left ${SplitCalculator.formatPaise(pool.remainingPaise)}"
                    else "Overspent (+${SplitCalculator.formatPaise(-pool.remainingPaise)})"
                }",
                fontSize = 12.sp,
                color = AmoledColors.TextSecondary
            )
        }

        Spacer(Modifier.height(14.dp))
        data.breakdowns.forEach { b ->
            val isHolder = data.poolSummary?.pool?.custodianMemberId == b.member.id
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AmoledColors.SurfaceElevated,
                border = BorderStroke(1.dp, AmoledColors.BorderSoft),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    MemberTransferMathBlock(
                        roleLabel = if (isHolder) "Pool Holder" else "Member",
                        breakdown = b,
                        copy = copy
                    )
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun TransferMathBottomSheetContent(
    transfer: SettlementTransfer,
    onOpenQr: () -> Unit
) {
    val copy = channelCopyFor(transfer.channel)
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.72f).dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp)
    ) {
        Text(
            text = "${transfer.fromMember.name} → ${transfer.toMember.name}",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = AmoledColors.TextPrimary
        )
        Text(
            text = "${transfer.channel.label} · ${SplitCalculator.formatPaise(transfer.amountPaise)}",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = AmoledColors.Emerald
        )
        Spacer(Modifier.height(4.dp))
        Text(transfer.reason, fontSize = 12.sp, color = AmoledColors.TextSecondary)

        if (transfer.toBreakdown != null && transfer.fromBreakdown != null) {
            Spacer(Modifier.height(14.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AmoledColors.SurfaceElevated,
                border = BorderStroke(1.dp, AmoledColors.BorderSoft),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    MemberTransferMathBlock(
                        roleLabel = "Receiver",
                        breakdown = transfer.toBreakdown,
                        copy = copy
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AmoledColors.SurfaceElevated,
                border = BorderStroke(1.dp, AmoledColors.BorderSoft),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    MemberTransferMathBlock(
                        roleLabel = "Sender",
                        breakdown = transfer.fromBreakdown,
                        copy = copy
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            val senderPayout = -transfer.fromBreakdown.finalAdjustmentPaise
            val receiverNet = transfer.toBreakdown.finalAdjustmentPaise
            val summaryMath = when {
                senderPayout == transfer.amountPaise && receiverNet == transfer.amountPaise ->
                    "Transfer = ${SplitCalculator.formatPaise(transfer.amountPaise)} (exact match between sender payout & receiver net)"
                senderPayout > transfer.amountPaise ->
                    "Transfer = ${SplitCalculator.formatPaise(transfer.amountPaise)} (from ${transfer.fromMember.name}'s ${SplitCalculator.formatPaise(senderPayout)} payout toward ${transfer.toMember.name}'s +${SplitCalculator.formatPaise(receiverNet)} net)"
                else ->
                    "Transfer = ${SplitCalculator.formatPaise(transfer.amountPaise)} (covers part of ${transfer.toMember.name}'s +${SplitCalculator.formatPaise(receiverNet)} net)"
            }
            Text(
                text = summaryMath,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = AmoledColors.TextPrimary
            )
        }

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onOpenQr,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = AmoledColors.AccentWhite,
                contentColor = Color.Black
            )
        ) {
            Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (transfer.toMember.upiId.isBlank()) "Add ${transfer.toMember.name}'s UPI ID" else "Show UPI Payment QR",
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun MemberTransferMathBlock(
    roleLabel: String,
    breakdown: PoolMemberNetBreakdown,
    copy: ChannelCopy
) {
    val contribDetail = if (breakdown.topUpNetPaise != 0L) {
        "${SplitCalculator.formatPaise(breakdown.totalContributedPaise)} (${SplitCalculator.formatPaise(breakdown.initialContributedPaise)} init + ${SplitCalculator.formatPaise(breakdown.topUpNetPaise, includeSign = true)} adj)"
    } else {
        SplitCalculator.formatPaise(breakdown.totalContributedPaise)
    }
    val usedDetail = if (breakdown.personalUsedPaise > 0L) {
        "${SplitCalculator.formatPaise(breakdown.totalUsedPaise)} (${SplitCalculator.formatPaise(breakdown.commonUsedPaise)} common + ${SplitCalculator.formatPaise(breakdown.personalUsedPaise)} personal)"
    } else {
        SplitCalculator.formatPaise(breakdown.totalUsedPaise)
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "$roleLabel · ${breakdown.member.name}",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = AmoledColors.TextPrimary
        )
        MathRow(copy.contribVerb, contribDetail)
        MathRow(copy.usedVerb, "−$usedDetail")
        val personalNetLabel = if (breakdown.channel == SettlementChannel.DIRECT) {
            "Personal Net (Paid − Share)"
        } else {
            "Personal Net (Put − Used)"
        }
        MathRow(
            label = personalNetLabel,
            value = SplitCalculator.formatPaise(breakdown.personalNetPaise, includeSign = true),
            valueColor = if (breakdown.personalNetPaise >= 0L) AmoledColors.Emerald else AmoledColors.Coral
        )
        val hasAnySettled = breakdown.settledPaidPaise > 0L || breakdown.settledReceivedPaise > 0L
        if (breakdown.poolHeldPaise > 0L) {
            MathRow(
                label = "Less Unspent ${copy.heldVerb}",
                value = "−${SplitCalculator.formatPaise(breakdown.poolHeldPaise)}",
                valueColor = AmoledColors.Amber
            )
            MathRow(
                label = if (hasAnySettled) "Pre-Settle Payout Net" else "Final Payout Net",
                value = "${SplitCalculator.formatPaise(breakdown.personalNetPaise, includeSign = true)} − ${SplitCalculator.formatPaise(breakdown.poolHeldPaise)} = ${SplitCalculator.formatPaise(breakdown.preSettlementAdjustmentPaise, includeSign = true)}",
                valueColor = if (breakdown.preSettlementAdjustmentPaise >= 0L) AmoledColors.Emerald else AmoledColors.Coral,
                bold = !hasAnySettled
            )
        } else if (breakdown.poolHeldPaise < 0L) {
            MathRow(
                label = "Plus Pool Overspend Covered",
                value = "+${SplitCalculator.formatPaise(-breakdown.poolHeldPaise)}",
                valueColor = AmoledColors.Emerald
            )
            MathRow(
                label = if (hasAnySettled) "Pre-Settle Net" else "Final Settlement Net",
                value = "${SplitCalculator.formatPaise(breakdown.personalNetPaise, includeSign = true)} + ${SplitCalculator.formatPaise(-breakdown.poolHeldPaise)} = ${SplitCalculator.formatPaise(breakdown.preSettlementAdjustmentPaise, includeSign = true)}",
                valueColor = if (breakdown.preSettlementAdjustmentPaise >= 0L) AmoledColors.Emerald else AmoledColors.Coral,
                bold = !hasAnySettled
            )
        } else if (!hasAnySettled) {
            val statusText = when {
                breakdown.finalAdjustmentPaise > 0L -> "Receives ${SplitCalculator.formatPaise(breakdown.finalAdjustmentPaise)}"
                breakdown.finalAdjustmentPaise < 0L -> "Sends ${SplitCalculator.formatPaise(-breakdown.finalAdjustmentPaise)}"
                else -> "Settled (₹0)"
            }
            val statusColor = when {
                breakdown.finalAdjustmentPaise > 0L -> AmoledColors.Emerald
                breakdown.finalAdjustmentPaise < 0L -> AmoledColors.Coral
                else -> AmoledColors.TextSecondary
            }
            MathRow(
                label = "Result",
                value = statusText,
                valueColor = statusColor,
                bold = true
            )
        }

        if (hasAnySettled) {
            if (breakdown.settledPaidPaise > 0L) {
                MathRow(
                    label = "Settlement Paid Out",
                    value = "+${SplitCalculator.formatPaise(breakdown.settledPaidPaise)}",
                    valueColor = AmoledColors.Emerald
                )
            }
            if (breakdown.settledReceivedPaise > 0L) {
                MathRow(
                    label = "Settlement Received",
                    value = "−${SplitCalculator.formatPaise(breakdown.settledReceivedPaise)}",
                    valueColor = AmoledColors.Amber
                )
            }
            val finalStatusText = when {
                breakdown.finalAdjustmentPaise > 0L -> "Receives ${SplitCalculator.formatPaise(breakdown.finalAdjustmentPaise)}"
                breakdown.finalAdjustmentPaise < 0L -> "Sends ${SplitCalculator.formatPaise(-breakdown.finalAdjustmentPaise)}"
                else -> "₹0 (Settled)"
            }
            MathRow(
                label = "Final Pending Balance",
                value = finalStatusText,
                valueColor = if (breakdown.finalAdjustmentPaise >= 0L) AmoledColors.Emerald else AmoledColors.Coral,
                bold = true
            )
        }
    }
}

@Composable
private fun MathRow(
    label: String,
    value: String,
    valueColor: Color = AmoledColors.TextSecondary,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = AmoledColors.TextMuted,
            modifier = Modifier.padding(end = 10.dp)
        )
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            color = valueColor,
            textAlign = TextAlign.End
        )
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
private fun ShareSummaryBottomSheetContent(
    summary: TripAccountingSummary,
    expenses: List<ExpenseModel>,
    topUps: List<PoolTopUpModel>,
    personalAdjustments: List<PersonalAdjustmentModel>,
    settledMap: Map<String, Boolean>,
    isExporting: Boolean,
    onShareCommonPdf: () -> Unit,
    onShareCommonMessage: () -> Unit,
    onCopyCommonMessage: () -> Unit,
    onShareUnpaidQrs: (List<SettlementTransfer>) -> Unit,
    onOpenMissingUpi: () -> Unit,
    onSharePersonalPdf: () -> Unit,
    onSharePersonalMessage: () -> Unit,
    onCopyPersonalMessage: () -> Unit
) {
    var shareModeIdx by remember { mutableIntStateOf(0) }
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.76f).dp

    val commonExpenses = remember(expenses) { expenses.filter { it.expenseType == ExpenseType.COMMON } }
    val personalExpenses = remember(expenses) { expenses.filter { it.expenseType == ExpenseType.PERSONAL } }
    val unpaidTransfers = remember(summary.transfers, settledMap) {
        summary.transfers.filter { settledMap[it.id] != true }
    }
    val unpaidWithUpi = remember(unpaidTransfers) {
        unpaidTransfers.filter { it.toMember.upiId.isNotBlank() }
    }
    val missingUpiTransfers = remember(unpaidTransfers) {
        unpaidTransfers.filter { it.toMember.upiId.isBlank() }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Share Trip Summary", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AmoledColors.TextPrimary)
                Text(summary.trip.name, fontSize = 12.sp, color = AmoledColors.TextSecondary)
            }
            if (isExporting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = AmoledColors.AccentWhite
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        SlidingPillTabs(
            items = listOf("Common Share", "Personal Spend"),
            selectedIndex = shareModeIdx,
            labelProvider = { it },
            onSelect = { shareModeIdx = it }
        )
        Spacer(Modifier.height(14.dp))

        if (shareModeIdx == 0) {
            // Common Group Share: PDF + Summary Message + Individual Unpaid QRs
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = AmoledColors.SurfaceElevated,
                border = BorderStroke(1.dp, AmoledColors.BorderSoft),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Rounded.ReceiptLong, contentDescription = null, tint = AmoledColors.Emerald, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("1. Full Common Trip PDF", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AmoledColors.TextPrimary)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${commonExpenses.size} common txns (1 day per page + overflow), ${topUps.size} pool adjustments, initial vs final calculations & all settlement QRs.",
                        fontSize = 11.sp,
                        color = AmoledColors.TextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        enabled = !isExporting,
                        onClick = onShareCommonPdf,
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AmoledColors.AccentWhite,
                            contentColor = Color.Black
                        )
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share Common Report PDF", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = AmoledColors.SurfaceElevated,
                border = BorderStroke(1.dp, AmoledColors.BorderSoft),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Groups, contentDescription = null, tint = AmoledColors.TextPrimary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("2. Total Summary Message", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AmoledColors.TextPrimary)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Total spent (${SplitCalculator.formatPaise(summary.totalCommonSpentPaise)}), online & cash spent, pool adjustments & pending amounts.",
                        fontSize = 11.sp,
                        color = AmoledColors.TextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onShareCommonMessage,
                            modifier = Modifier.weight(1f).height(42.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AmoledColors.SurfaceHighlight,
                                contentColor = AmoledColors.TextPrimary
                            )
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Share Msg", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = onCopyCommonMessage,
                            modifier = Modifier.weight(1f).height(42.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, AmoledColors.Border)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = AmoledColors.TextPrimary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Copy", fontSize = 12.sp, color = AmoledColors.TextPrimary)
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = AmoledColors.SurfaceElevated,
                border = BorderStroke(1.dp, AmoledColors.BorderSoft),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = AmoledColors.Amber, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(7.dp))
                            Text("3. Unpaid Payment QRs", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AmoledColors.TextPrimary)
                        }
                        Text(
                            text = "${unpaidTransfers.size} unpaid",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (unpaidTransfers.isEmpty()) AmoledColors.Emerald else AmoledColors.Amber
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "1 QR image per unpaid settlement (already-paid transfers are excluded automatically).",
                        fontSize = 11.sp,
                        color = AmoledColors.TextSecondary
                    )

                    if (unpaidTransfers.isEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Everyone has paid! ₹0 unpaid QRs left.",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = AmoledColors.Emerald
                        )
                    } else {
                        if (unpaidWithUpi.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Button(
                                enabled = !isExporting,
                                onClick = { onShareUnpaidQrs(unpaidWithUpi) },
                                modifier = Modifier.fillMaxWidth().height(42.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AmoledColors.AccentWhite,
                                    contentColor = Color.Black
                                )
                            ) {
                                Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Share All Unpaid QRs (${unpaidWithUpi.size} image${if (unpaidWithUpi.size == 1) "" else "s"}) + Msg",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        if (missingUpiTransfers.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Missing UPI ID for ${missingUpiTransfers.map { it.toMember.name }.distinct().joinToString(", ")} — add it to generate their QR.",
                                fontSize = 11.sp,
                                color = AmoledColors.Coral
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider(color = AmoledColors.BorderSoft)
                        unpaidTransfers.forEachIndexed { idx, t ->
                            if (idx > 0) HorizontalDivider(color = AmoledColors.BorderSoft)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = "${t.fromMember.name} → ${t.toMember.name}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AmoledColors.TextPrimary
                                    )
                                    Text(
                                        text = "${SplitCalculator.formatPaise(t.amountPaise)} · ${t.channel.label}",
                                        fontSize = 10.sp,
                                        color = AmoledColors.TextMuted
                                    )
                                }
                                OutlinedButton(
                                    enabled = !isExporting,
                                    onClick = {
                                        if (t.toMember.upiId.isBlank()) onOpenMissingUpi()
                                        else onShareUnpaidQrs(listOf(t))
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    border = BorderStroke(1.dp, AmoledColors.Border),
                                    modifier = Modifier.height(32.dp)
                                ) {
                                    Text(
                                        text = if (t.toMember.upiId.isBlank()) "Add UPI" else "Send QR",
                                        fontSize = 11.sp,
                                        color = AmoledColors.TextPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Personal Spend Share
            val my = summary.mySummary
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = AmoledColors.SurfaceElevated,
                border = BorderStroke(1.dp, AmoledColors.BorderSoft),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Person, contentDescription = null, tint = AmoledColors.TextPrimary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("Personal Spend Export", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AmoledColors.TextPrimary)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (my != null) {
                            "${personalExpenses.size} personal txns · Total ${SplitCalculator.formatPaise(my.myPersonalSpendPaise)} of ${SplitCalculator.formatPaise(my.myPersonalBudgetCapPaise)} budget"
                        } else {
                            "${personalExpenses.size} personal txns"
                        },
                        fontSize = 11.sp,
                        color = AmoledColors.TextSecondary
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        enabled = !isExporting,
                        onClick = onSharePersonalPdf,
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AmoledColors.AccentWhite,
                            contentColor = Color.Black
                        )
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share Personal PDF Report", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onSharePersonalMessage,
                            modifier = Modifier.weight(1f).height(42.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AmoledColors.SurfaceHighlight,
                                contentColor = AmoledColors.TextPrimary
                            )
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Share Msg", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = onCopyPersonalMessage,
                            modifier = Modifier.weight(1f).height(42.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, AmoledColors.Border)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = AmoledColors.TextPrimary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Copy", fontSize = 12.sp, color = AmoledColors.TextPrimary)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(22.dp))
    }
}
