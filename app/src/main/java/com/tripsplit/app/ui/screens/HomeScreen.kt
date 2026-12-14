package com.tripsplit.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Luggage
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tripsplit.app.domain.*
import com.tripsplit.app.ui.components.AnimatedBudgetBar
import com.tripsplit.app.ui.components.BouncyCard
import com.tripsplit.app.ui.components.PulsingDot
import com.tripsplit.app.ui.components.SlidingPillTabs
import com.tripsplit.app.ui.theme.AmoledColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class HomeTripFilter(val label: String) {
    ALL("All Trips"),
    ACTIVE("Active"),
    SETTLED("Settled")
}

@Composable
fun HomeScreen(
    tripOverviews: List<TripAccountingSummary>,
    activeTripId: Long?,
    onOpenTrip: (Long) -> Unit,
    onQuickAddExpense: (Long, ExpenseType) -> Unit,
    onCreateTrip: () -> Unit,
    onDeleteTrip: (Long) -> Unit
) {
    var tripPendingDelete by remember { mutableStateOf<TripModel?>(null) }
    var selectedFilterIdx by remember { mutableIntStateOf(0) }

    val activeTripsCount = remember(tripOverviews) {
        tripOverviews.count { it.trip.status == TripStatus.ACTIVE }
    }
    val spotlightOverview = remember(tripOverviews, activeTripId) {
        tripOverviews.firstOrNull { it.trip.id == activeTripId }
            ?: tripOverviews.firstOrNull { it.trip.status == TripStatus.ACTIVE }
            ?: tripOverviews.firstOrNull()
    }
    val currentFilter = HomeTripFilter.entries[selectedFilterIdx]
    val filteredOverviews = remember(tripOverviews, currentFilter) {
        when (currentFilter) {
            HomeTripFilter.ALL -> tripOverviews
            HomeTripFilter.ACTIVE -> tripOverviews.filter { it.trip.status == TripStatus.ACTIVE }
            HomeTripFilter.SETTLED -> tripOverviews.filter { it.trip.status == TripStatus.SETTLED }
        }
    }

    tripPendingDelete?.let { trip ->
        AlertDialog(
            onDismissRequest = { tripPendingDelete = null },
            containerColor = AmoledColors.SurfaceElevated,
            title = { Text("Delete \"${trip.name}\"?", color = AmoledColors.TextPrimary) },
            text = {
                Text(
                    "All common expenses, personal expenses, pools, and receipt images in this trip will be permanently deleted.",
                    color = AmoledColors.TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteTrip(trip.id)
                        tripPendingDelete = null
                    }
                ) {
                    Text("Delete", color = AmoledColors.Coral, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { tripPendingDelete = null }) {
                    Text("Cancel", color = AmoledColors.TextSecondary)
                }
            }
        )
    }

    Scaffold(
        containerColor = AmoledColors.Black
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(AmoledColors.Black)
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Minimal Header Bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(
                            text = "TripSplit",
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.8).sp,
                            color = AmoledColors.TextPrimary
                        )
                        Text(
                            text = when {
                                tripOverviews.isEmpty() -> "Offline trip & pool ledger"
                                activeTripsCount > 0 -> "$activeTripsCount active trip${if (activeTripsCount == 1) "" else "s"}"
                                else -> "${tripOverviews.size} trip${if (tripOverviews.size == 1) "" else "s"}"
                            },
                            fontSize = 12.sp,
                            color = AmoledColors.TextSecondary
                        )
                    }

                    if (tripOverviews.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = AmoledColors.AccentWhite,
                            modifier = Modifier.clickable(onClick = onCreateTrip)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Add,
                                    contentDescription = "New Trip",
                                    tint = Color.Black,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "New Trip",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.Black
                                )
                            }
                        }
                    }
                }
            }

            if (tripOverviews.isEmpty()) {
                // Sleek Minimalist Empty State when no trips exist
                item {
                    EmptyTripsWelcomeHero(onCreateTrip = onCreateTrip)
                }
            } else {
                // Clean Active / Selected Trip Card (clutter-free)
                if (spotlightOverview != null) {
                    item {
                        CleanActiveTripCard(
                            overview = spotlightOverview,
                            onOpenTrip = { onOpenTrip(spotlightOverview.trip.id) },
                            onQuickCommon = { onQuickAddExpense(spotlightOverview.trip.id, ExpenseType.COMMON) },
                            onQuickPersonal = { onQuickAddExpense(spotlightOverview.trip.id, ExpenseType.PERSONAL) },
                            onDeleteTrip = { tripPendingDelete = spotlightOverview.trip }
                        )
                    }
                }

                // Multi-trip switcher & filters shown cleanly only when 2+ trips exist
                if (tripOverviews.size > 1) {
                    item {
                        SlidingPillTabs(
                            items = HomeTripFilter.entries,
                            selectedIndex = selectedFilterIdx,
                            labelProvider = { filter ->
                                when (filter) {
                                    HomeTripFilter.ALL -> "All (${tripOverviews.size})"
                                    HomeTripFilter.ACTIVE -> "Active ($activeTripsCount)"
                                    HomeTripFilter.SETTLED -> "Settled (${tripOverviews.size - activeTripsCount})"
                                }
                            },
                            onSelect = { selectedFilterIdx = it }
                        )
                    }

                    val otherOrFilteredTrips = if (currentFilter == HomeTripFilter.ALL) {
                        filteredOverviews.filter { it.trip.id != spotlightOverview?.trip?.id }
                    } else {
                        filteredOverviews
                    }

                    if (otherOrFilteredTrips.isEmpty()) {
                        item {
                            AnimatedContent(targetState = currentFilter, label = "homeEmptyFilter") { filter ->
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = AmoledColors.Surface,
                                    border = BorderStroke(1.dp, AmoledColors.Border),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = "No ${filter.label.lowercase()} trips",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = AmoledColors.TextPrimary,
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = "Tap New Trip above or switch filters.",
                                            fontSize = 12.sp,
                                            color = AmoledColors.TextSecondary,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        item {
                            Text(
                                text = if (currentFilter == HomeTripFilter.ALL) "Other Trips (${otherOrFilteredTrips.size})"
                                else "${currentFilter.label} Trips (${otherOrFilteredTrips.size})",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AmoledColors.TextSecondary
                            )
                        }

                        items(otherOrFilteredTrips, key = { it.trip.id }) { overview ->
                            CompactTripSwitcherCard(
                                overview = overview,
                                isSelected = overview.trip.id == activeTripId,
                                onOpen = { onOpenTrip(overview.trip.id) },
                                onDelete = { tripPendingDelete = overview.trip }
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun EmptyTripsWelcomeHero(onCreateTrip: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        BouncyCard(
            backgroundBrush = AmoledColors.HeroCardBrush,
            borderColor = AmoledColors.BorderStrong,
            cornerRadius = 26.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = AmoledColors.SurfaceHighlight,
                    border = BorderStroke(1.dp, AmoledColors.Border),
                    modifier = Modifier.size(62.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Luggage,
                            contentDescription = null,
                            tint = AmoledColors.TextPrimary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Plan your next trip cleanly",
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = AmoledColors.TextPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Split shared expenses from group Online & Cash pools while keeping your personal wallet completely separate.",
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = AmoledColors.TextSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(20.dp))
                HorizontalDivider(color = AmoledColors.BorderSoft)
                Spacer(Modifier.height(16.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    EmptyFeatureLine(
                        icon = Icons.Rounded.AccountBalanceWallet,
                        accent = AmoledColors.Emerald,
                        title = "Common Pools & Personal Wallet",
                        subtitle = "Dedicated tracking for Online, Cash, and solo spends"
                    )
                    EmptyFeatureLine(
                        icon = Icons.AutoMirrored.Rounded.ReceiptLong,
                        accent = AmoledColors.Amber,
                        title = "Share-to-Scan Offline OCR",
                        subtitle = "Share GPay, Paytm, BHIM or Amazon Pay screenshots directly"
                    )
                    EmptyFeatureLine(
                        icon = Icons.Rounded.QrCode2,
                        accent = AmoledColors.TextPrimary,
                        title = "Daily PDFs & UPI Settlement QRs",
                        subtitle = "Custom splits, day-wise PDFs & instant settle QR codes"
                    )
                }

                Spacer(Modifier.height(22.dp))

                Button(
                    onClick = onCreateTrip,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AmoledColors.AccentWhite,
                        contentColor = Color.Black
                    )
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Create New Trip", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
    }
}

@Composable
private fun EmptyFeatureLine(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(11.dp),
            color = AmoledColors.SurfaceElevated,
            border = BorderStroke(1.dp, AmoledColors.BorderSoft),
            modifier = Modifier.size(36.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = AmoledColors.TextPrimary)
            Text(subtitle, fontSize = 11.sp, color = AmoledColors.TextMuted)
        }
    }
}

@Composable
private fun CleanActiveTripCard(
    overview: TripAccountingSummary,
    onOpenTrip: () -> Unit,
    onQuickCommon: () -> Unit,
    onQuickPersonal: () -> Unit,
    onDeleteTrip: () -> Unit
) {
    val trip = overview.trip
    val my = overview.mySummary
    val dateStr = remember(trip.createdAt) {
        SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(Date(trip.createdAt))
    }

    val onlineLeft = overview.onlinePool?.remainingPaise ?: 0L
    val cashLeft = overview.cashPool?.remainingPaise ?: 0L
    val totalMySpend = my?.myTotalLoggedSpendPaise ?: 0L
    val totalBudget = my?.totalBudgetPaise ?: trip.budgetPerPersonPaise
    val budgetLeft = totalBudget - totalMySpend
    val overBudget = (totalMySpend - totalBudget).coerceAtLeast(0L)
    val spendRatio = if (totalBudget > 0L) (totalMySpend.toFloat() / totalBudget.toFloat()) else 0f

    BouncyCard(
        onClick = onOpenTrip,
        backgroundBrush = AmoledColors.HeroCardBrush,
        borderColor = AmoledColors.BorderStrong,
        cornerRadius = 24.dp
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (trip.status == TripStatus.ACTIVE) {
                        PulsingDot(color = AmoledColors.Emerald, size = 7.dp)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = if (trip.status == TripStatus.ACTIVE) "ACTIVE · $dateStr" else "SETTLED · $dateStr",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (trip.status == TripStatus.ACTIVE) AmoledColors.Emerald else AmoledColors.TextMuted
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MemberAvatarStrip(members = overview.members)
                    Spacer(Modifier.width(6.dp))
                    IconButton(onClick = onDeleteTrip, modifier = Modifier.size(28.dp)) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete trip",
                            tint = AmoledColors.Coral.copy(alpha = 0.8f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = trip.name,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                color = AmoledColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${overview.members.size} ${if (overview.members.size == 1) "member" else "members"}",
                fontSize = 12.sp,
                color = AmoledColors.TextSecondary
            )

            Spacer(Modifier.height(18.dp))

            // 3 Clean Key Metrics inside subtle recessed pill container
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = AmoledColors.SurfaceElevated,
                border = BorderStroke(1.dp, AmoledColors.BorderSoft),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    HomeMetricTile(
                        label = "Online Left",
                        value = SplitCalculator.formatPaise(onlineLeft),
                        color = if (onlineLeft >= 0L) AmoledColors.Emerald else AmoledColors.Coral,
                        modifier = Modifier.weight(1f)
                    )
                    HomeMetricTile(
                        label = "Cash Left",
                        value = SplitCalculator.formatPaise(cashLeft),
                        color = if (cashLeft >= 0L) AmoledColors.Amber else AmoledColors.Coral,
                        modifier = Modifier.weight(1f)
                    )
                    HomeMetricTile(
                        label = "Your Left",
                        value = if (budgetLeft >= 0L) SplitCalculator.formatPaise(budgetLeft)
                        else "−${SplitCalculator.formatPaise(-budgetLeft)}",
                        color = if (budgetLeft >= 0L) AmoledColors.TextPrimary else AmoledColors.Coral,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Your Spend ${SplitCalculator.formatPaise(totalMySpend)}${if (overBudget > 0L) " (+${SplitCalculator.formatPaise(overBudget)})" else ""}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (overBudget > 0L) AmoledColors.Coral else AmoledColors.TextSecondary
                )
                Text(
                    text = "Budget ${SplitCalculator.formatPaise(totalBudget)}",
                    fontSize = 11.sp,
                    color = AmoledColors.TextMuted
                )
            }
            Spacer(Modifier.height(7.dp))
            AnimatedBudgetBar(
                fraction = spendRatio,
                fillColor = if (spendRatio > 1f) AmoledColors.Coral else AmoledColors.AccentWhite,
                height = 6.dp
            )

            Spacer(Modifier.height(18.dp))

            // Clean Action Row: + Common, + Personal, Open Trip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CompactQuickChip(
                    icon = Icons.Rounded.Groups,
                    label = "+ Common",
                    accent = AmoledColors.Emerald,
                    onClick = onQuickCommon,
                    modifier = Modifier.weight(1f)
                )
                CompactQuickChip(
                    icon = Icons.Rounded.Person,
                    label = "+ Personal",
                    accent = AmoledColors.TextPrimary,
                    onClick = onQuickPersonal,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AmoledColors.AccentWhite,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onOpenTrip)
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 11.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Open",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.Black
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactQuickChip(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = AmoledColors.SurfaceHighlight,
        border = BorderStroke(1.dp, AmoledColors.Border),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = AmoledColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CompactTripSwitcherCard(
    overview: TripAccountingSummary,
    isSelected: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val trip = overview.trip
    val dateStr = remember(trip.createdAt) {
        SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(Date(trip.createdAt))
    }

    BouncyCard(
        onClick = onOpen,
        containerColor = AmoledColors.Surface,
        borderColor = if (isSelected) AmoledColors.BorderStrong else AmoledColors.Border,
        cornerRadius = 18.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (trip.status == TripStatus.ACTIVE) AmoledColors.Emerald else AmoledColors.TextMuted)
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = trip.name,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AmoledColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$dateStr · ${overview.members.size} people · Spent ${SplitCalculator.formatPaise(overview.totalCommonSpentPaise)}",
                        fontSize = 11.sp,
                        color = AmoledColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete trip",
                        tint = AmoledColors.Coral.copy(alpha = 0.8f),
                        modifier = Modifier.size(16.dp)
                    )
                }
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = "Open trip",
                    tint = AmoledColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun HomeMetricTile(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(label, fontSize = 10.sp, color = AmoledColors.TextMuted)
        Spacer(Modifier.height(3.dp))
        Text(
            text = value,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MemberAvatarStrip(members: List<MemberModel>) {
    val shown = members.take(4)
    val extra = (members.size - 4).coerceAtLeast(0)
    Row(verticalAlignment = Alignment.CenterVertically) {
        shown.forEachIndexed { idx, m ->
            val initial = m.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
            Box(
                modifier = Modifier
                    .offset(x = (-6 * idx).dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (m.isPrimaryUser) AmoledColors.CapsulePill else AmoledColors.SurfaceHighlight)
                    .border(1.dp, AmoledColors.Black, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initial,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = AmoledColors.TextPrimary
                )
            }
        }
        if (extra > 0) {
            Text(
                text = "+$extra",
                fontSize = 10.sp,
                color = AmoledColors.TextSecondary
            )
        }
    }
}
