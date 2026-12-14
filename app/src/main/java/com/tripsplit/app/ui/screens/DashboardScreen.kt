package com.tripsplit.app.ui.screens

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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tripsplit.app.domain.*
import com.tripsplit.app.ui.components.AnimatedBudgetBar
import com.tripsplit.app.ui.components.AnimatedRupeeText
import com.tripsplit.app.ui.components.BouncyCard
import com.tripsplit.app.ui.components.FullScreenReceiptDialog
import com.tripsplit.app.ui.components.LocalReceiptThumbnail
import com.tripsplit.app.ui.components.PulsingDot
import com.tripsplit.app.ui.components.SlidingPillTabs
import com.tripsplit.app.ui.theme.AmoledColors
import com.tripsplit.app.ui.theme.accentColor
import com.tripsplit.app.ui.theme.icon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class CommonFeedFilter(val label: String) {
    ALL("All Common"),
    ONLINE("Online Pool"),
    CASH("Cash Pool")
}

private data class PoolAdjustRequest(
    val poolSummary: PoolSummary,
    val initialIsRemove: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    summary: TripAccountingSummary,
    expenses: List<ExpenseModel>,
    splits: List<ExpenseSplitModel>,
    topUps: List<PoolTopUpModel>,
    onBackToHome: () -> Unit,
    onEditExpense: (ExpenseModel) -> Unit,
    onAddTopUp: (poolId: Long, amountPaise: Long, fundedByMemberIds: List<Long>, note: String) -> Unit,
    onDeleteTopUp: (Long) -> Unit
) {
    var selectedFilterIdx by remember { mutableIntStateOf(0) }
    var showAllMembersBreakdown by remember { mutableStateOf(false) }
    var expandedExpenseId by remember { mutableStateOf<Long?>(null) }
    var poolAdjustRequest by remember { mutableStateOf<PoolAdjustRequest?>(null) }
    var historyPoolTarget by remember { mutableStateOf<PoolSummary?>(null) }
    var zoomedExpense by remember { mutableStateOf<ExpenseModel?>(null) }

    val splitsByExpense = remember(splits) { splits.groupBy { it.expenseId } }
    val memberById = remember(summary.members) { summary.members.associateBy { it.id } }

    val commonExpenses = remember(expenses) {
        expenses.filter { it.expenseType == ExpenseType.COMMON }
    }

    val currentFilter = CommonFeedFilter.entries[selectedFilterIdx]
    val filteredExpenses = remember(commonExpenses, currentFilter) {
        when (currentFilter) {
            CommonFeedFilter.ALL -> commonExpenses
            CommonFeedFilter.ONLINE -> commonExpenses.filter { it.paymentSource == PaymentSource.ONLINE_POOL }
            CommonFeedFilter.CASH -> commonExpenses.filter { it.paymentSource == PaymentSource.CASH_POOL }
        }
    }

    zoomedExpense?.let { exp ->
        if (exp.imagePath != null) {
            FullScreenReceiptDialog(
                imagePath = exp.imagePath,
                title = "${exp.title} · ${SplitCalculator.formatPaise(exp.amountPaise)}",
                onDismiss = { zoomedExpense = null }
            )
        }
    }

    poolAdjustRequest?.let { req ->
        ModalBottomSheet(
            onDismissRequest = { poolAdjustRequest = null },
            containerColor = AmoledColors.Surface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = AmoledColors.BorderStrong) },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            AdjustPoolSheet(
                poolSummary = req.poolSummary,
                initialIsRemove = req.initialIsRemove,
                members = summary.members,
                onSave = { signedAmountPaise, fundedByIds, note ->
                    onAddTopUp(req.poolSummary.pool.id, signedAmountPaise, fundedByIds, note)
                    poolAdjustRequest = null
                }
            )
        }
    }

    historyPoolTarget?.let { targetPool ->
        val poolHistory = topUps.filter { it.poolId == targetPool.pool.id }
        ModalBottomSheet(
            onDismissRequest = { historyPoolTarget = null },
            containerColor = AmoledColors.Surface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = AmoledColors.BorderStrong) },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            PoolHistorySheet(
                poolSummary = targetPool,
                history = poolHistory,
                memberById = memberById,
                onDeleteEntry = onDeleteTopUp,
                onOpenAdjust = { isRemove ->
                    historyPoolTarget = null
                    poolAdjustRequest = PoolAdjustRequest(targetPool, initialIsRemove = isRemove)
                }
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledColors.Black),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top Bar: Back to Home + Trip Title
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBackToHome) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "All Trips",
                            tint = AmoledColors.TextPrimary
                        )
                    }
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (summary.trip.status == TripStatus.ACTIVE) {
                                PulsingDot(color = AmoledColors.Emerald, size = 7.dp)
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(AmoledColors.TextMuted)
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = summary.trip.name,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = AmoledColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "Common Group Pools · ${summary.members.size} people",
                            fontSize = 11.sp,
                            color = AmoledColors.TextSecondary
                        )
                    }
                }
            }
        }

        // Clickable Online Pool & Cash Pool Boxes (tap card to view that pool's Add/Remove history)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                summary.onlinePool?.let { pool ->
                    val count = topUps.count { it.poolId == pool.pool.id }
                    PoolBalanceCard(
                        title = "Online Pool",
                        accent = AmoledColors.Emerald,
                        icon = Icons.Rounded.AccountBalanceWallet,
                        poolSummary = pool,
                        adjustmentCount = count,
                        onOpenHistory = { historyPoolTarget = pool },
                        onAdd = { poolAdjustRequest = PoolAdjustRequest(pool, initialIsRemove = false) },
                        onRemove = { poolAdjustRequest = PoolAdjustRequest(pool, initialIsRemove = true) },
                        modifier = Modifier.weight(1f)
                    )
                }
                summary.cashPool?.let { pool ->
                    val count = topUps.count { it.poolId == pool.pool.id }
                    PoolBalanceCard(
                        title = "Cash Pool",
                        accent = AmoledColors.Amber,
                        icon = Icons.Rounded.Payments,
                        poolSummary = pool,
                        adjustmentCount = count,
                        onOpenHistory = { historyPoolTarget = pool },
                        onAdd = { poolAdjustRequest = PoolAdjustRequest(pool, initialIsRemove = false) },
                        onRemove = { poolAdjustRequest = PoolAdjustRequest(pool, initialIsRemove = true) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Trip Total Common Share (All Members)
        item {
            val totalOnlineCommon = summary.onlinePool?.commonSpentPaise ?: 0L
            val totalCashCommon = summary.cashPool?.commonSpentPaise ?: 0L
            val totalOnlineLeft = summary.onlinePool?.remainingPaise ?: 0L
            val totalCashLeft = summary.cashPool?.remainingPaise ?: 0L
            val totalLeftInPools = totalOnlineLeft + totalCashLeft
            val totalPoolsFunded = (summary.onlinePool?.totalFundedPaise ?: 0L) + (summary.cashPool?.totalFundedPaise ?: 0L)
            val groupRatio = if (totalPoolsFunded > 0L) {
                summary.totalCommonSpentPaise.toFloat() / totalPoolsFunded.toFloat()
            } else 0f
            val hasAnyCashCommon = summary.mySummary?.hasCashExpenseData == true

            BouncyCard(
                onClick = { showAllMembersBreakdown = !showAllMembersBreakdown },
                backgroundBrush = AmoledColors.HeroCardBrush,
                borderColor = AmoledColors.Border
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Groups,
                                contentDescription = null,
                                tint = AmoledColors.TextPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Trip Total Common (${summary.members.size} members)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AmoledColors.TextPrimary
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (showAllMembersBreakdown) "Hide members" else "Members",
                                fontSize = 11.sp,
                                color = AmoledColors.TextSecondary
                            )
                            Spacer(Modifier.width(3.dp))
                            Icon(
                                imageVector = if (showAllMembersBreakdown) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = AmoledColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        AnimatedRupeeText(
                            paise = summary.totalCommonSpentPaise,
                            style = androidx.compose.material3.MaterialTheme.typography.headlineMedium,
                            color = AmoledColors.TextPrimary
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Total Left in Pools", fontSize = 10.sp, color = AmoledColors.TextMuted)
                            AnimatedRupeeText(
                                paise = totalLeftInPools,
                                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                                color = if (totalLeftInPools >= 0L) AmoledColors.TextPrimary else AmoledColors.Coral
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    AnimatedBudgetBar(
                        fraction = groupRatio,
                        fillColor = if (groupRatio > 1f) AmoledColors.Coral else AmoledColors.AccentWhite
                    )
                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MiniStat(
                            label = "All Online Spent",
                            value = SplitCalculator.formatPaise(totalOnlineCommon),
                            subLabel = "Left ${SplitCalculator.formatPaise(totalOnlineLeft)}",
                            color = AmoledColors.Emerald
                        )
                        MiniStat(
                            label = "All Cash Spent",
                            value = if (hasAnyCashCommon) SplitCalculator.formatPaise(totalCashCommon) else "No data",
                            subLabel = "Left ${SplitCalculator.formatPaise(totalCashLeft)}",
                            color = AmoledColors.Amber
                        )
                        MiniStat(
                            label = "All Pools Left",
                            value = SplitCalculator.formatPaise(totalLeftInPools),
                            subLabel = "of ${SplitCalculator.formatPaise(totalPoolsFunded)}",
                            color = AmoledColors.TextPrimary
                        )
                    }

                    AnimatedVisibility(
                        visible = showAllMembersBreakdown,
                        enter = fadeIn(tween(180)) + expandVertically(
                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                            expandFrom = Alignment.Top
                        ),
                        exit = fadeOut(tween(120)) + shrinkVertically(
                            animationSpec = tween(200, easing = FastOutSlowInEasing),
                            shrinkTowards = Alignment.Top
                        )
                    ) {
                        Column(modifier = Modifier.padding(top = 12.dp)) {
                            HorizontalDivider(color = AmoledColors.Border)
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Member Breakdown",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AmoledColors.TextSecondary
                            )
                            Spacer(Modifier.height(6.dp))
                            summary.memberSummaries.forEach { ms ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 5.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 10.dp)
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
                                            text = "Online ${SplitCalculator.formatPaise(ms.commonOnlineSharePaise)} · Cash ${SplitCalculator.formatPaise(ms.commonCashSharePaise)}",
                                            fontSize = 10.sp,
                                            color = AmoledColors.TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "Share ${SplitCalculator.formatPaise(ms.totalCommonSharePaise)}",
                                            fontSize = 12.sp,
                                            color = AmoledColors.TextSecondary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                        val hasSettledActivity = summary.settledPayments.isNotEmpty()
                                        val displayBalance = if (hasSettledActivity) ms.finalAdjustmentPaise else ms.netSettlementBalancePaise
                                        val balanceLabel = when {
                                            hasSettledActivity && displayBalance == 0L -> "Settled ₹0"
                                            hasSettledActivity -> "Pending ${SplitCalculator.formatPaise(displayBalance, includeSign = true)}"
                                            else -> "Net ${SplitCalculator.formatPaise(displayBalance, includeSign = true)}"
                                        }
                                        Text(
                                            text = balanceLabel,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (displayBalance >= 0L) AmoledColors.Emerald else AmoledColors.Coral,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Sliding Filter Tabs
        item {
            SlidingPillTabs(
                items = CommonFeedFilter.entries,
                selectedIndex = selectedFilterIdx,
                labelProvider = { it.label },
                onSelect = { selectedFilterIdx = it }
            )
        }

        if (filteredExpenses.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = AmoledColors.Surface,
                    border = BorderStroke(1.dp, AmoledColors.Border)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ReceiptLong,
                            contentDescription = null,
                            tint = AmoledColors.TextMuted,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "No common expenses yet",
                            fontWeight = FontWeight.SemiBold,
                            color = AmoledColors.TextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Share a GPay / Paytm / BHIM / Amazon Pay screenshot to TripSplit, or tap + below.",
                            fontSize = 12.sp,
                            color = AmoledColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(filteredExpenses, key = { it.id }) { expense ->
                val expSplits = splitsByExpense[expense.id].orEmpty()
                val isExpanded = expandedExpenseId == expense.id
                CommonExpenseRowCard(
                    expense = expense,
                    splits = expSplits,
                    totalMembers = summary.members.size,
                    memberById = memberById,
                    isExpanded = isExpanded,
                    onToggleExpand = {
                        expandedExpenseId = if (isExpanded) null else expense.id
                    },
                    onEdit = { onEditExpense(expense) },
                    onThumbnailClick = {
                        if (expense.imagePath != null) zoomedExpense = expense
                        else expandedExpenseId = if (isExpanded) null else expense.id
                    }
                )
            }
        }

        item { Spacer(Modifier.height(100.dp)) }
    }
}

@Composable
private fun PoolBalanceCard(
    title: String,
    accent: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    poolSummary: PoolSummary,
    adjustmentCount: Int,
    onOpenHistory: () -> Unit,
    onAdd: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    BouncyCard(onClick = onOpenHistory, modifier = modifier) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(title, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = AmoledColors.TextSecondary)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.History, contentDescription = "History", tint = AmoledColors.TextMuted, modifier = Modifier.size(13.dp))
                    if (adjustmentCount > 0) {
                        Spacer(Modifier.width(2.dp))
                        Text("$adjustmentCount", fontSize = 10.sp, color = AmoledColors.TextMuted)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            AnimatedRupeeText(
                paise = poolSummary.remainingPaise,
                style = androidx.compose.material3.MaterialTheme.typography.headlineMedium,
                color = if (poolSummary.remainingPaise >= 0) AmoledColors.TextPrimary else AmoledColors.Coral
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "of ${SplitCalculator.formatPaise(poolSummary.totalFundedPaise)} · ${poolSummary.custodianName}",
                fontSize = 11.sp,
                color = AmoledColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PoolMiniActionPill(
                    icon = Icons.Rounded.Add,
                    label = "Add",
                    onClick = onAdd,
                    modifier = Modifier.weight(1f)
                )
                PoolMiniActionPill(
                    icon = Icons.Rounded.Remove,
                    label = "Remove",
                    onClick = onRemove,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun PoolHistorySheet(
    poolSummary: PoolSummary,
    history: List<PoolTopUpModel>,
    memberById: Map<Long, MemberModel>,
    onDeleteEntry: (Long) -> Unit,
    onOpenAdjust: (isRemove: Boolean) -> Unit
) {
    val isOnline = poolSummary.pool.type == PoolType.ONLINE
    val poolTitle = if (isOnline) "Online Pool History" else "Cash Pool History"

    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.78f).dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(poolTitle, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AmoledColors.TextPrimary)
                Text(
                    text = "Initial ${SplitCalculator.formatPaise(poolSummary.initialPaise)} · Remaining ${SplitCalculator.formatPaise(poolSummary.remainingPaise)}",
                    fontSize = 12.sp,
                    color = AmoledColors.TextSecondary
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PoolMiniActionPill(
                icon = Icons.Rounded.Add,
                label = "Add Money",
                onClick = { onOpenAdjust(false) },
                modifier = Modifier.weight(1f)
            )
            PoolMiniActionPill(
                icon = Icons.Rounded.Remove,
                label = "Remove Money",
                onClick = { onOpenAdjust(true) },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = AmoledColors.BorderSoft)
        Spacer(Modifier.height(10.dp))

        if (history.isEmpty()) {
            Text(
                text = "No add or remove transactions yet for this pool.",
                fontSize = 13.sp,
                color = AmoledColors.TextMuted,
                modifier = Modifier.padding(vertical = 18.dp)
            )
        } else {
            history.forEach { entry ->
                val dateStr = remember(entry.createdAt) {
                    SimpleDateFormat("dd MMM, h:mm a", Locale.ENGLISH).format(Date(entry.createdAt))
                }
                val funder = when {
                    entry.fundedByMemberId != null -> memberById[entry.fundedByMemberId]?.name ?: "Member"
                    entry.fundedByMemberIds.isNotEmpty() -> entry.fundedByMemberIds
                        .mapNotNull { memberById[it]?.name }
                        .joinToString(", ")
                        .ifBlank { "Selected" }
                    else -> "Everyone equally"
                }
                val isNeg = entry.amountPaise < 0L
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AmoledColors.SurfaceElevated,
                    border = BorderStroke(1.dp, AmoledColors.BorderSoft),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = SplitCalculator.formatPaise(entry.amountPaise, includeSign = true),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isNeg) AmoledColors.Coral else AmoledColors.Emerald
                            )
                            Text(
                                text = "$funder · $dateStr",
                                fontSize = 11.sp,
                                color = AmoledColors.TextSecondary
                            )
                            if (entry.note.isNotBlank()) {
                                Text(entry.note, fontSize = 11.sp, color = AmoledColors.TextMuted)
                            }
                        }
                        IconButton(onClick = { onDeleteEntry(entry.id) }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Undo",
                                tint = AmoledColors.Coral.copy(alpha = 0.85f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(22.dp))
    }
}

@Composable
fun PoolMiniActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = AmoledColors.SurfaceElevated,
        border = BorderStroke(1.dp, AmoledColors.Border),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = AmoledColors.TextPrimary, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(3.dp))
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = AmoledColors.TextPrimary)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommonExpenseRowCard(
    expense: ExpenseModel,
    splits: List<ExpenseSplitModel>,
    totalMembers: Int,
    memberById: Map<Long, MemberModel>,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onEdit: () -> Unit,
    onThumbnailClick: () -> Unit
) {
    val shortDateStr = remember(expense.occurredAt) {
        SimpleDateFormat("dd MMM, h:mm a", Locale.ENGLISH).format(Date(expense.occurredAt))
    }
    val fullDateStr = remember(expense.occurredAt) {
        SimpleDateFormat("EEE, dd MMM yyyy · h:mm a", Locale.ENGLISH).format(Date(expense.occurredAt))
    }
    val sourceColor = when (expense.paymentSource) {
        PaymentSource.ONLINE_POOL -> AmoledColors.Emerald
        PaymentSource.CASH_POOL -> AmoledColors.Amber
        PaymentSource.DIRECT -> AmoledColors.TextPrimary
    }
    val sourceLabel = when (expense.paymentSource) {
        PaymentSource.ONLINE_POOL -> "Online Pool"
        PaymentSource.CASH_POOL -> "Cash Pool"
        PaymentSource.DIRECT -> expense.paidByMemberId?.let { "By ${memberById[it]?.name ?: "Direct"}" } ?: "Direct"
    }
    val splitText = when {
        expense.splitMode == SplitMode.CUSTOM -> "Custom (${splits.size}/$totalMembers)"
        splits.size < totalMembers -> "${splits.size}/$totalMembers equal"
        else -> "All ($totalMembers)"
    }
    val merchantPart = if (expense.merchant.isNotBlank() && !expense.title.equals(expense.merchant, ignoreCase = true)) {
        "To ${expense.merchant} · "
    } else ""

    BouncyCard(onClick = onToggleExpand) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LocalReceiptThumbnail(
                    imagePath = expense.imagePath,
                    size = 46.dp,
                    onClick = onThumbnailClick
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = expense.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AmoledColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "$merchantPart$sourceLabel · $splitText",
                        fontSize = 11.sp,
                        color = AmoledColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = shortDateStr,
                        fontSize = 10.sp,
                        color = AmoledColors.TextMuted
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = SplitCalculator.formatPaise(expense.amountPaise),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = sourceColor
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = expense.category.icon(),
                            contentDescription = null,
                            tint = expense.category.accentColor(),
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = expense.category.label,
                            fontSize = 10.sp,
                            color = AmoledColors.TextMuted
                        )
                        Spacer(Modifier.width(2.dp))
                        Icon(
                            imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = AmoledColors.TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = fadeIn(tween(180)) + expandVertically(tween(220, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(120)) + shrinkVertically(tween(200, easing = FastOutSlowInEasing))
            ) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    HorizontalDivider(color = AmoledColors.BorderSoft)
                    Spacer(Modifier.height(8.dp))

                    DetailRow("Paid To", expense.merchant.ifBlank { "Not specified" })
                    DetailRow("Why / Note", expense.title)
                    DetailRow("When", fullDateStr)
                    DetailRow(
                        "Payment Info",
                        listOfNotNull(
                            sourceLabel,
                            expense.paymentApp.takeIf { it.isNotBlank() },
                            expense.upiRefId.takeIf { it.isNotBlank() }?.let { "UTR $it" }
                        ).joinToString(" · ")
                    )

                    if (splits.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Split Shares", fontSize = 11.sp, color = AmoledColors.TextMuted)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            splits.forEach { sp ->
                                val name = memberById[sp.memberId]?.name ?: "Member"
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = AmoledColors.SurfaceElevated,
                                    border = BorderStroke(1.dp, AmoledColors.BorderSoft)
                                ) {
                                    Text(
                                        text = "$name ${SplitCalculator.formatPaise(sp.shareAmountPaise)}",
                                        fontSize = 11.sp,
                                        color = AmoledColors.TextPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (expense.imagePath != null) {
                            OutlinedButton(
                                onClick = onThumbnailClick,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, AmoledColors.Border)
                            ) {
                                Icon(Icons.Rounded.Image, contentDescription = null, tint = AmoledColors.TextPrimary, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Receipt", fontSize = 12.sp, color = AmoledColors.TextPrimary)
                            }
                        }
                        Button(
                            onClick = onEdit,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AmoledColors.SurfaceHighlight,
                                contentColor = AmoledColors.TextPrimary
                            ),
                            border = BorderStroke(1.dp, AmoledColors.BorderStrong)
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Edit", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontSize = 11.sp, color = AmoledColors.TextMuted)
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            fontSize = 11.sp,
            color = AmoledColors.TextPrimary,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MiniStat(
    label: String,
    value: String,
    subLabel: String = "",
    color: Color
) {
    Column {
        Text(label, fontSize = 10.sp, color = AmoledColors.TextMuted)
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = color)
        if (subLabel.isNotBlank()) {
            Text(subLabel, fontSize = 10.sp, color = AmoledColors.TextMuted)
        }
    }
}

@Composable
private fun AdjustPoolSheet(
    poolSummary: PoolSummary,
    initialIsRemove: Boolean,
    members: List<MemberModel>,
    onSave: (signedAmountPaise: Long, fundedByMemberIds: List<Long>, note: String) -> Unit
) {
    var modeIndex by remember { mutableIntStateOf(if (initialIsRemove) 1 else 0) }
    var amountText by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }
    var selectSpecificPeople by remember { mutableStateOf(false) }
    val selectedMemberMap = remember(members) {
        mutableStateMapOf<Long, Boolean>().apply {
            members.forEach { put(it.id, true) }
        }
    }

    val isRemove = modeIndex == 1
    val poolTitle = if (poolSummary.pool.type == PoolType.ONLINE) "Online Pool" else "Cash Pool"
    val amountPaise = SplitCalculator.rupeesToPaise(amountText) ?: 0L
    val chosenIds = if (selectSpecificPeople) {
        members.map { it.id }.filter { selectedMemberMap[it] == true }
    } else {
        emptyList()
    }
    val canSave = amountPaise > 0L && (!selectSpecificPeople || chosenIds.isNotEmpty())

    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.80f).dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Text(
            text = "${if (isRemove) "Remove from" else "Add to"} $poolTitle",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = AmoledColors.TextPrimary
        )
        Text(
            text = "Current balance: ${SplitCalculator.formatPaise(poolSummary.remainingPaise)}",
            fontSize = 12.sp,
            color = AmoledColors.TextSecondary
        )
        Spacer(Modifier.height(12.dp))

        SlidingPillTabs(
            items = listOf("Add Money (+)", "Remove Money (−)"),
            selectedIndex = modeIndex,
            labelProvider = { it },
            onSelect = { modeIndex = it }
        )

        Spacer(Modifier.height(14.dp))

        AmoledTextField(
            value = amountText,
            onValueChange = { amountText = it },
            label = if (isRemove) "Amount to Remove (₹)" else "Amount to Add (₹)",
            placeholder = "e.g. 2000",
            keyboardType = KeyboardType.Decimal
        )
        Spacer(Modifier.height(10.dp))
        AmoledTextField(
            value = noteText,
            onValueChange = { noteText = it },
            label = "Note (optional)",
            placeholder = if (isRemove) "e.g. Returned unused cash" else "e.g. Extra for river rafting"
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = if (isRemove) "Deduct from whose contribution?" else "Who funded this top-up?",
            fontSize = 12.sp,
            color = AmoledColors.TextSecondary
        )
        Spacer(Modifier.height(8.dp))

        SlidingPillTabs(
            items = listOf("Everyone Equally", "Select People"),
            selectedIndex = if (selectSpecificPeople) 1 else 0,
            labelProvider = { it },
            onSelect = { selectSpecificPeople = it == 1 }
        )

        AnimatedVisibility(
            visible = selectSpecificPeople,
            enter = fadeIn(tween(160)) + expandVertically(tween(200)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(180))
        ) {
            Column(modifier = Modifier.padding(top = 10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    members.forEach { m ->
                        val picked = selectedMemberMap[m.id] == true
                        FilterChip(
                            selected = picked,
                            onClick = { selectedMemberMap[m.id] = !picked },
                            label = { Text(m.name, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AmoledColors.CapsulePill,
                                selectedLabelColor = AmoledColors.TextPrimary,
                                containerColor = AmoledColors.SurfaceElevated,
                                labelColor = AmoledColors.TextMuted
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = picked,
                                borderColor = AmoledColors.Border,
                                selectedBorderColor = AmoledColors.BorderStrong
                            )
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (chosenIds.isEmpty()) "Select at least 1 person"
                    else if (amountPaise > 0L) {
                        val perPerson = amountPaise / chosenIds.size
                        "~${SplitCalculator.formatPaise(perPerson)} each across ${chosenIds.size} ${if (chosenIds.size == 1) "person" else "people"}"
                    } else "${chosenIds.size} selected",
                    fontSize = 11.sp,
                    color = if (chosenIds.isEmpty()) AmoledColors.Coral else AmoledColors.TextSecondary
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        Button(
            enabled = canSave,
            onClick = {
                val signed = if (isRemove) -amountPaise else amountPaise
                onSave(signed, chosenIds, noteText)
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = AmoledColors.AccentWhite,
                contentColor = Color.Black,
                disabledContainerColor = AmoledColors.SurfaceElevated,
                disabledContentColor = AmoledColors.TextMuted
            )
        ) {
            Text(
                text = if (amountPaise > 0L) {
                    if (isRemove) "Remove ${SplitCalculator.formatPaise(amountPaise)}"
                    else "Add ${SplitCalculator.formatPaise(amountPaise)}"
                } else if (isRemove) "Remove Money" else "Add Money",
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(22.dp))
    }
}
