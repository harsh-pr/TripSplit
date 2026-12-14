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
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.tripsplit.app.ui.components.SlidingPillTabs
import com.tripsplit.app.ui.theme.AmoledColors
import com.tripsplit.app.ui.theme.accentColor
import com.tripsplit.app.ui.theme.icon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonalExpensesScreen(
    summary: TripAccountingSummary,
    expenses: List<ExpenseModel>,
    personalAdjustments: List<PersonalAdjustmentModel>,
    onBackToHome: () -> Unit,
    onEditExpense: (ExpenseModel) -> Unit,
    onAddPersonalAdjustment: (amountPaise: Long, note: String) -> Unit,
    onDeletePersonalAdjustment: (Long) -> Unit
) {
    val personalExpenses = remember(expenses) {
        expenses.filter { it.expenseType == ExpenseType.PERSONAL }
    }
    var personalFilterIdx by remember { mutableIntStateOf(0) }
    val filteredPersonal = remember(personalExpenses, personalFilterIdx) {
        when (personalFilterIdx) {
            1 -> personalExpenses.filter { !it.paymentApp.equals("Cash", ignoreCase = true) && it.paymentSource != PaymentSource.CASH_POOL }
            2 -> personalExpenses.filter { it.paymentApp.equals("Cash", ignoreCase = true) || it.paymentSource == PaymentSource.CASH_POOL }
            else -> personalExpenses
        }
    }
    var expandedExpenseId by remember { mutableStateOf<Long?>(null) }
    var zoomedExpense by remember { mutableStateOf<ExpenseModel?>(null) }
    var showAdjustments by remember { mutableStateOf(false) }
    var adjustModeInitialRemove by remember { mutableStateOf<Boolean?>(null) }

    zoomedExpense?.let { exp ->
        if (exp.imagePath != null) {
            FullScreenReceiptDialog(
                imagePath = exp.imagePath,
                title = "${exp.title} · ${SplitCalculator.formatPaise(exp.amountPaise)}",
                onDismiss = { zoomedExpense = null }
            )
        }
    }

    adjustModeInitialRemove?.let { isRemove ->
        val currentCap = summary.mySummary?.myPersonalBudgetRemainingPaise ?: 0L
        ModalBottomSheet(
            onDismissRequest = { adjustModeInitialRemove = null },
            containerColor = AmoledColors.Surface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = AmoledColors.BorderStrong) },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            AdjustPersonalPoolSheet(
                currentRemainingPaise = currentCap,
                initialIsRemove = isRemove,
                onSave = { signedPaise, note ->
                    onAddPersonalAdjustment(signedPaise, note)
                    adjustModeInitialRemove = null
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
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBackToHome) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "All Trips",
                        tint = AmoledColors.TextPrimary
                    )
                }
                Column {
                    Text(
                        text = "Personal Wallet",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = AmoledColors.TextPrimary
                    )
                    Text(
                        text = "${summary.trip.name} · For You only",
                        fontSize = 12.sp,
                        color = AmoledColors.TextSecondary
                    )
                }
            }
        }

        // Shifted Your Common Share box to top of Personal Wallet + Divider below
        item {
            summary.mySummary?.let { my ->
                val myRatio = if (my.myTotalPoolFundedPaise > 0L) {
                    my.myCommonTotalSharePaise.toFloat() / my.myTotalPoolFundedPaise.toFloat()
                } else 0f

                Column {
                    BouncyCard(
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
                                        text = "Your Common Share",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AmoledColors.TextPrimary
                                    )
                                }
                                Text(
                                    text = "Funded ${SplitCalculator.formatPaise(my.myTotalPoolFundedPaise)}",
                                    fontSize = 11.sp,
                                    color = AmoledColors.TextMuted
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom
                            ) {
                                AnimatedRupeeText(
                                    paise = my.myCommonTotalSharePaise,
                                    style = androidx.compose.material3.MaterialTheme.typography.headlineMedium,
                                    color = AmoledColors.TextPrimary
                                )
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Your Left in Pool", fontSize = 10.sp, color = AmoledColors.TextMuted)
                                    AnimatedRupeeText(
                                        paise = my.myTotalLeftInPoolPaise,
                                        style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                                        color = if (my.myTotalLeftInPoolPaise >= 0L) AmoledColors.Emerald else AmoledColors.Coral
                                    )
                                }
                            }

                            Spacer(Modifier.height(10.dp))
                            AnimatedBudgetBar(
                                fraction = myRatio,
                                fillColor = if (myRatio > 1f) AmoledColors.Coral else AmoledColors.AccentWhite
                            )
                            Spacer(Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                PersonalMiniStat(
                                    label = "Online Share",
                                    value = SplitCalculator.formatPaise(my.myCommonOnlineSharePaise),
                                    subLabel = "Left ${SplitCalculator.formatPaise(my.myOnlineLeftInPoolPaise)}",
                                    color = AmoledColors.Emerald
                                )
                                PersonalMiniStat(
                                    label = "Cash Share",
                                    value = if (my.hasCashExpenseData) SplitCalculator.formatPaise(my.myCommonCashSharePaise) else "No data",
                                    subLabel = "Left ${SplitCalculator.formatPaise(my.myCashLeftInPoolPaise)}",
                                    color = AmoledColors.Amber
                                )
                                PersonalMiniStat(
                                    label = "Total Left",
                                    value = SplitCalculator.formatPaise(my.myTotalLeftInPoolPaise),
                                    subLabel = "Online + Cash",
                                    color = AmoledColors.TextPrimary
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(color = AmoledColors.Border)
                }
            }
        }

        // Personal Wallet Hero Card with + Add and - Remove buttons
        item {
            summary.mySummary?.let { my ->
                BouncyCard(
                    backgroundBrush = AmoledColors.PersonalHeroBrush,
                    borderColor = AmoledColors.Border
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Person, contentDescription = null, tint = AmoledColors.TextPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Personal Pool (${SplitCalculator.formatPaise(my.myPersonalBudgetCapPaise)})",
                                    fontSize = 12.sp,
                                    color = AmoledColors.TextSecondary
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column {
                                Text("Remaining", fontSize = 11.sp, color = AmoledColors.TextMuted)
                                AnimatedRupeeText(
                                    paise = my.myPersonalBudgetRemainingPaise,
                                    style = androidx.compose.material3.MaterialTheme.typography.headlineLarge,
                                    color = if (my.myPersonalBudgetRemainingPaise >= 0) AmoledColors.TextPrimary else AmoledColors.Coral
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Personal Spent", fontSize = 11.sp, color = AmoledColors.TextMuted)
                                AnimatedRupeeText(
                                    paise = my.myPersonalSpendPaise,
                                    style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                                    color = AmoledColors.TextSecondary
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        val ratio = if (my.myPersonalBudgetCapPaise > 0) {
                            my.myPersonalSpendPaise.toFloat() / my.myPersonalBudgetCapPaise.toFloat()
                        } else 0f
                        AnimatedBudgetBar(
                            fraction = ratio,
                            fillColor = if (ratio > 1f) AmoledColors.Coral else AmoledColors.AccentWhite
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PoolMiniActionPill(
                                icon = Icons.Rounded.Add,
                                label = "Add Money",
                                onClick = { adjustModeInitialRemove = false },
                                modifier = Modifier.weight(1f)
                            )
                            PoolMiniActionPill(
                                icon = Icons.Rounded.Remove,
                                label = "Remove Money",
                                onClick = { adjustModeInitialRemove = true },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // Collapsible Personal Pool Adjustments
        if (personalAdjustments.isNotEmpty()) {
            item {
                val netAdj = personalAdjustments.sumOf { it.amountPaise }
                BouncyCard(onClick = { showAdjustments = !showAdjustments }) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Personal Pool Adjustments (${personalAdjustments.size}) · ${SplitCalculator.formatPaise(netAdj, includeSign = true)}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AmoledColors.TextPrimary
                            )
                            Icon(
                                imageVector = if (showAdjustments) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = AmoledColors.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        AnimatedVisibility(
                            visible = showAdjustments,
                            enter = fadeIn(tween(180)) + expandVertically(tween(220, easing = FastOutSlowInEasing)),
                            exit = fadeOut(tween(120)) + shrinkVertically(tween(200, easing = FastOutSlowInEasing))
                        ) {
                            Column(modifier = Modifier.padding(top = 8.dp)) {
                                HorizontalDivider(color = AmoledColors.BorderSoft)
                                Spacer(Modifier.height(6.dp))
                                personalAdjustments.forEach { adj ->
                                    val isNeg = adj.amountPaise < 0L
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = SplitCalculator.formatPaise(adj.amountPaise, includeSign = true),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = if (isNeg) AmoledColors.Coral else AmoledColors.Emerald
                                            )
                                            if (adj.note.isNotBlank()) {
                                                Text(adj.note, fontSize = 11.sp, color = AmoledColors.TextMuted)
                                            }
                                        }
                                        IconButton(
                                            onClick = { onDeletePersonalAdjustment(adj.id) },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = "Undo adjustment",
                                                tint = AmoledColors.Coral.copy(alpha = 0.8f),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (personalExpenses.isNotEmpty()) {
            item {
                SlidingPillTabs(
                    items = listOf("All", "Online", "Cash"),
                    selectedIndex = personalFilterIdx,
                    labelProvider = { it },
                    onSelect = { personalFilterIdx = it }
                )
            }
        }

        if (filteredPersonal.isEmpty()) {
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
                            text = "No personal expenses yet",
                            fontWeight = FontWeight.SemiBold,
                            color = AmoledColors.TextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Solo snacks, shopping, or personal spends go here—completely separate from friends.",
                            fontSize = 12.sp,
                            color = AmoledColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(filteredPersonal, key = { it.id }) { exp ->
                val isExpanded = expandedExpenseId == exp.id
                val shortDate = remember(exp.occurredAt) {
                    SimpleDateFormat("dd MMM, h:mm a", Locale.ENGLISH).format(Date(exp.occurredAt))
                }
                val fullDate = remember(exp.occurredAt) {
                    SimpleDateFormat("EEE, dd MMM yyyy · h:mm a", Locale.ENGLISH).format(Date(exp.occurredAt))
                }
                val isCashPersonal = exp.paymentApp.equals("Cash", ignoreCase = true) || exp.paymentSource == PaymentSource.CASH_POOL
                val sourceLabel = if (isCashPersonal) "Cash" else exp.paymentApp.ifBlank { "Online" }
                val amountColor = if (isCashPersonal) AmoledColors.Amber else AmoledColors.Emerald
                val subtitle = buildString {
                    if (exp.merchant.isNotBlank() && !exp.title.equals(exp.merchant, ignoreCase = true)) {
                        append("To ").append(exp.merchant).append(" · ")
                    }
                    append(sourceLabel).append(" · ").append(shortDate)
                }

                BouncyCard(
                    onClick = { expandedExpenseId = if (isExpanded) null else exp.id }
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LocalReceiptThumbnail(
                                imagePath = exp.imagePath,
                                size = 46.dp,
                                onClick = {
                                    if (exp.imagePath != null) zoomedExpense = exp
                                    else expandedExpenseId = if (isExpanded) null else exp.id
                                }
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = exp.title,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AmoledColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = subtitle,
                                    fontSize = 11.sp,
                                    color = AmoledColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = SplitCalculator.formatPaise(exp.amountPaise),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = amountColor
                                )
                                Spacer(Modifier.height(2.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = exp.category.icon(),
                                        contentDescription = null,
                                        tint = exp.category.accentColor(),
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = exp.category.label,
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
                                DetailRow("Paid To", exp.merchant.ifBlank { "Not specified" })
                                DetailRow("Why / Note", exp.title)
                                DetailRow("When", fullDate)
                                DetailRow(
                                    "Payment Info",
                                    listOfNotNull(
                                        sourceLabel,
                                        exp.upiRefId.takeIf { it.isNotBlank() }?.let { "UTR $it" }
                                    ).joinToString(" · ")
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (exp.imagePath != null) {
                                        OutlinedButton(
                                            onClick = { zoomedExpense = exp },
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
                                        onClick = { onEditExpense(exp) },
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
        }

        item { Spacer(Modifier.height(100.dp)) }
    }
}

@Composable
private fun PersonalMiniStat(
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
private fun AdjustPersonalPoolSheet(
    currentRemainingPaise: Long,
    initialIsRemove: Boolean,
    onSave: (signedAmountPaise: Long, note: String) -> Unit
) {
    var modeIndex by remember { mutableIntStateOf(if (initialIsRemove) 1 else 0) }
    var amountText by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }

    val isRemove = modeIndex == 1
    val amountPaise = SplitCalculator.rupeesToPaise(amountText) ?: 0L

    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.78f).dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Text(
            text = if (isRemove) "Remove from Personal Pool" else "Add to Personal Pool",
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = AmoledColors.TextPrimary
        )
        Text(
            text = "Personal remaining: ${SplitCalculator.formatPaise(currentRemainingPaise)}",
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
            placeholder = if (isRemove) "e.g. Kept aside for later" else "e.g. Added extra shopping budget"
        )
        Spacer(Modifier.height(14.dp))

        Button(
            enabled = amountPaise > 0L,
            onClick = {
                val signed = if (isRemove) -amountPaise else amountPaise
                onSave(signed, noteText)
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
