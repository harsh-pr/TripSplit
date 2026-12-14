package com.tripsplit.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tripsplit.app.data.MemberDraft
import com.tripsplit.app.domain.SplitCalculator
import com.tripsplit.app.ui.components.BouncyCard
import com.tripsplit.app.ui.theme.AmoledColors

@Composable
fun TripSetupScreen(
    isFirstTrip: Boolean,
    onClose: (() -> Unit)?,
    onCreateTrip: (
        name: String,
        budgetPerPersonPaise: Long,
        onlinePerPersonPaise: Long,
        cashPerPersonPaise: Long,
        members: List<MemberDraft>,
        onlineCustodianIndex: Int,
        cashCustodianIndex: Int
    ) -> Unit
) {
    var tripName by remember { mutableStateOf("") }
    var memberCount by remember { mutableStateOf<Int?>(null) }
    var budgetText by remember { mutableStateOf("") }
    var myOnlineText by remember { mutableStateOf("") }
    var myCashText by remember { mutableStateOf("") }

    val memberNames = remember { mutableStateListOf<String>() }
    val memberUpis = remember { mutableStateListOf<String>() }
    val memberOnlineAmounts = remember { mutableStateListOf<String>() }
    val memberCashAmounts = remember { mutableStateListOf<String>() }
    var onlineCustodianIdx by remember { mutableIntStateOf(0) }
    var cashCustodianIdx by remember { mutableIntStateOf(0) }
    var showOptionalUpis by remember { mutableStateOf(false) }

    val focusManager = LocalFocusManager.current
    val budgetFocus = remember { FocusRequester() }
    val myOnlineFocus = remember { FocusRequester() }
    val myCashFocus = remember { FocusRequester() }
    val memberFocusNodes = remember { List(20) { Triple(FocusRequester(), FocusRequester(), FocusRequester()) } }
    val memberUpiFocusNodes = remember { List(20) { FocusRequester() } }

    fun focusFieldSafely(requester: FocusRequester) {
        runCatching { requester.requestFocus() }
    }

    fun setMemberCount(newCount: Int) {
        val clamped = newCount.coerceIn(1, 20)
        val wasUnset = memberCount == null
        memberCount = clamped
        while (memberNames.size < clamped) {
            val idx = memberNames.size
            memberNames.add(if (idx == 0) "You" else "")
            memberUpis.add("")
            memberOnlineAmounts.add("")
            memberCashAmounts.add("")
        }
        if (wasUnset) {
            onlineCustodianIdx = 0
            cashCustodianIdx = if (clamped > 1) 1 else 0
        } else {
            if (onlineCustodianIdx >= clamped) onlineCustodianIdx = 0
            if (cashCustodianIdx >= clamped) cashCustodianIdx = (clamped - 1).coerceAtLeast(0)
        }
    }

    val activeCount = memberCount ?: 0
    val budgetPaise = SplitCalculator.rupeesToPaise(budgetText) ?: 0L
    val myOnlinePaise = SplitCalculator.rupeesToPaise(myOnlineText) ?: 0L
    val myCashPaise = SplitCalculator.rupeesToPaise(myCashText) ?: 0L

    val memberOnlinePaiseList = (0 until activeCount).map { idx ->
        if (idx == 0) {
            myOnlinePaise
        } else {
            val str = memberOnlineAmounts[idx].trim()
            if (str.isEmpty()) myOnlinePaise else (SplitCalculator.rupeesToPaise(str) ?: 0L)
        }
    }
    val memberCashPaiseList = (0 until activeCount).map { idx ->
        if (idx == 0) {
            myCashPaise
        } else {
            val str = memberCashAmounts[idx].trim()
            if (str.isEmpty()) myCashPaise else (SplitCalculator.rupeesToPaise(str) ?: 0L)
        }
    }

    val totalOnlinePool = memberOnlinePaiseList.sum()
    val totalCashPool = memberCashPaiseList.sum()
    val personalRemainingPaise = (budgetPaise - myOnlinePaise - myCashPaise).coerceAtLeast(0L)

    val canCreate = tripName.trim().isNotEmpty() && activeCount >= 1 && budgetPaise > 0L

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledColors.Black)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onClose != null) {
                IconButton(onClick = onClose) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = AmoledColors.TextPrimary
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
            Column {
                Text(
                    text = "Create Trip",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.5).sp,
                    color = AmoledColors.TextPrimary
                )
                Text(
                    text = if (isFirstTrip) "Set up your trip name, group size & budget"
                    else "Starts a fresh Common & Personal ledger",
                    fontSize = 12.sp,
                    color = AmoledColors.TextSecondary
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        // 1. Trip Name
        BouncyCard(backgroundBrush = AmoledColors.HeroCardBrush) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "TRIP DETAILS",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    color = AmoledColors.TextSecondary
                )
                Spacer(Modifier.height(8.dp))
                AmoledTextField(
                    value = tripName,
                    onValueChange = { tripName = it },
                    label = "Trip Name",
                    placeholder = "e.g. Rishikesh & Varanasi",
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Next,
                    keyboardActions = KeyboardActions(onNext = { focusFieldSafely(budgetFocus) })
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // 2. Trip Size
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
                            .padding(end = 12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = AmoledColors.SurfaceHighlight,
                            border = BorderStroke(1.dp, AmoledColors.Border),
                            modifier = Modifier.requiredSize(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.Groups,
                                    contentDescription = null,
                                    tint = AmoledColors.TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Trip Size",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = AmoledColors.TextPrimary
                            )
                            Text(
                                text = if (memberCount == null) "People including you"
                                else "$activeCount ${if (activeCount == 1) "person" else "people"} in trip",
                                fontSize = 11.sp,
                                color = AmoledColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SmallRoundButton(Icons.Rounded.Remove) {
                            val current = memberCount ?: 2
                            setMemberCount((current - 1).coerceAtLeast(1))
                        }
                        AnimatedContent(targetState = memberCount, label = "memberCountBadge") { count ->
                            Text(
                                text = count?.toString() ?: "—",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (count != null) AmoledColors.TextPrimary else AmoledColors.TextMuted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(34.dp)
                            )
                        }
                        SmallRoundButton(Icons.Rounded.Add) {
                            val current = memberCount ?: 0
                            setMemberCount(current + 1)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(2, 3, 4, 5, 6, 8).forEach { countOption ->
                        val selected = memberCount == countOption
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) AmoledColors.AccentWhite else AmoledColors.SurfaceElevated,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selected) AmoledColors.AccentWhite else AmoledColors.Border
                            ),
                            modifier = Modifier
                                .height(40.dp)
                                .clickable { setMemberCount(countOption) }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            ) {
                                Text(
                                    text = "$countOption",
                                    fontSize = 14.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) Color.Black else AmoledColors.TextSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // 3. Budget & Pools Box (Symmetrical member contribution cards)
        BouncyCard {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Budget & Pools",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = AmoledColors.TextPrimary
                )
                Spacer(Modifier.height(12.dp))

                AmoledTextField(
                    value = budgetText,
                    onValueChange = { budgetText = it },
                    label = "Your Total Budget (₹)",
                    placeholder = "e.g. 15000",
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Next,
                    keyboardActions = KeyboardActions(onNext = { focusFieldSafely(myOnlineFocus) }),
                    modifier = Modifier.focusRequester(budgetFocus)
                )
                Spacer(Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(modifier = Modifier.weight(1f)) {
                        AmoledTextField(
                            value = myOnlineText,
                            onValueChange = { myOnlineText = it },
                            label = "Common Online (₹)",
                            placeholder = "e.g. 2500",
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next,
                            keyboardActions = KeyboardActions(onNext = { focusFieldSafely(myCashFocus) }),
                            modifier = Modifier.focusRequester(myOnlineFocus)
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        AmoledTextField(
                            value = myCashText,
                            onValueChange = { myCashText = it },
                            label = "Common Cash (₹)",
                            placeholder = "e.g. 2500",
                            keyboardType = KeyboardType.Number,
                            imeAction = if (activeCount > 0) ImeAction.Next else ImeAction.Done,
                            keyboardActions = KeyboardActions(
                                onNext = {
                                    if (activeCount > 0) focusFieldSafely(memberFocusNodes[0].first)
                                    else focusManager.clearFocus()
                                },
                                onDone = { focusManager.clearFocus() }
                            ),
                            modifier = Modifier.focusRequester(myCashFocus)
                        )
                    }
                }

                // Symmetrical Member Name + Common Share boxes (instant mount without heavy relayout jank)
                if (activeCount > 0) {
                    Column(modifier = Modifier.padding(top = 14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Member Names & Common Share",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = AmoledColors.TextSecondary
                            )
                            if (activeCount > 1) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = AmoledColors.SurfaceHighlight,
                                    border = BorderStroke(1.dp, AmoledColors.BorderStrong),
                                    modifier = Modifier.clickable {
                                        for (idx in 1 until activeCount) {
                                            memberOnlineAmounts[idx] = myOnlineText
                                            memberCashAmounts[idx] = myCashText
                                        }
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Rounded.ContentCopy,
                                            contentDescription = null,
                                            tint = AmoledColors.TextPrimary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "Same as me",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = AmoledColors.TextPrimary
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        for (i in 0 until activeCount) {
                            val (nameFocus, onlineFocus, cashFocus) = memberFocusNodes[i]
                            val hasNextMember = i < activeCount - 1

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = AmoledColors.SurfaceElevated,
                                border = BorderStroke(1.dp, AmoledColors.BorderSoft),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(26.dp)
                                                .clip(CircleShape)
                                                .background(if (i == 0) AmoledColors.CapsulePill else AmoledColors.SurfaceHighlight),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "${i + 1}",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = AmoledColors.TextPrimary
                                            )
                                        }
                                        Box(modifier = Modifier.weight(1f)) {
                                            AmoledTextField(
                                                value = memberNames[i],
                                                onValueChange = { memberNames[i] = it },
                                                label = if (i == 0) "You" else "Friend ${i + 1}",
                                                placeholder = "Name",
                                                capitalization = KeyboardCapitalization.Words,
                                                imeAction = if (i == 0 && !hasNextMember) ImeAction.Done else ImeAction.Next,
                                                keyboardActions = KeyboardActions(
                                                    onNext = {
                                                        if (i == 0) {
                                                            if (hasNextMember) focusFieldSafely(memberFocusNodes[1].first)
                                                            else focusManager.clearFocus()
                                                        } else {
                                                            focusFieldSafely(onlineFocus)
                                                        }
                                                    },
                                                    onDone = { focusManager.clearFocus() }
                                                ),
                                                modifier = Modifier.focusRequester(nameFocus)
                                            )
                                        }
                                    }

                                    Spacer(Modifier.height(8.dp))

                                    if (i == 0) {
                                        // Matches exact 2-column geometry of Friend 2..N boxes
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            ReadOnlyPoolValueBox(
                                                label = "Online",
                                                value = SplitCalculator.formatPaise(myOnlinePaise),
                                                valueColor = AmoledColors.Emerald,
                                                modifier = Modifier.weight(1f)
                                            )
                                            ReadOnlyPoolValueBox(
                                                label = "Cash",
                                                value = SplitCalculator.formatPaise(myCashPaise),
                                                valueColor = AmoledColors.Amber,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    } else {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Box(modifier = Modifier.weight(1f)) {
                                                AmoledTextField(
                                                    value = memberOnlineAmounts[i],
                                                    onValueChange = { memberOnlineAmounts[i] = it },
                                                    label = "Online (₹)",
                                                    placeholder = myOnlineText.ifBlank { "0" },
                                                    keyboardType = KeyboardType.Number,
                                                    imeAction = ImeAction.Next,
                                                    keyboardActions = KeyboardActions(onNext = { focusFieldSafely(cashFocus) }),
                                                    modifier = Modifier.focusRequester(onlineFocus)
                                                )
                                            }
                                            Box(modifier = Modifier.weight(1f)) {
                                                AmoledTextField(
                                                    value = memberCashAmounts[i],
                                                    onValueChange = { memberCashAmounts[i] = it },
                                                    label = "Cash (₹)",
                                                    placeholder = myCashText.ifBlank { "0" },
                                                    keyboardType = KeyboardType.Number,
                                                    imeAction = if (hasNextMember) ImeAction.Next else ImeAction.Done,
                                                    keyboardActions = KeyboardActions(
                                                        onNext = {
                                                            if (hasNextMember) focusFieldSafely(memberFocusNodes[i + 1].first)
                                                            else focusManager.clearFocus()
                                                        },
                                                        onDone = { focusManager.clearFocus() }
                                                    ),
                                                    modifier = Modifier.focusRequester(cashFocus)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = AmoledColors.BorderSoft)
                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PoolPreviewBadge(
                        title = "Common Online Pool",
                        value = if (activeCount > 0) SplitCalculator.formatPaise(totalOnlinePool) else "—",
                        color = AmoledColors.Emerald,
                        icon = Icons.Rounded.AccountBalanceWallet,
                        modifier = Modifier.weight(1f)
                    )
                    PoolPreviewBadge(
                        title = "Common Cash Pool",
                        value = if (activeCount > 0) SplitCalculator.formatPaise(totalCashPool) else "—",
                        color = AmoledColors.Amber,
                        icon = Icons.Rounded.Payments,
                        modifier = Modifier.weight(1f)
                    )
                    PoolPreviewBadge(
                        title = "Your Personal",
                        value = SplitCalculator.formatPaise(personalRemainingPaise),
                        color = AmoledColors.TextPrimary,
                        icon = Icons.Rounded.Person,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 4. Pool Holders & Optional UPI IDs (UPI inputs expand on tap to keep Trip Size instant)
        AnimatedVisibility(
            visible = activeCount > 0,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(100))
        ) {
            Column {
                Spacer(Modifier.height(14.dp))
                BouncyCard {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = "Pool Holders ($activeCount)",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                    color = AmoledColors.TextPrimary
                                )
                                Text(
                                    text = "Assign who holds Common Online & Common Cash pools",
                                    fontSize = 11.sp,
                                    color = AmoledColors.TextSecondary
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = AmoledColors.SurfaceHighlight,
                                border = BorderStroke(1.dp, AmoledColors.BorderSoft),
                                modifier = Modifier.clickable { showOptionalUpis = !showOptionalUpis }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (showOptionalUpis) "Hide UPIs" else "UPI IDs",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = AmoledColors.TextPrimary
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    Icon(
                                        imageVector = if (showOptionalUpis) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = AmoledColors.TextSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))

                        for (i in 0 until activeCount) {
                            val displayName = memberNames[i].ifBlank { if (i == 0) "You" else "Friend ${i + 1}" }
                            val hasNextUpi = i < activeCount - 1
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = AmoledColors.SurfaceElevated,
                                border = BorderStroke(1.dp, AmoledColors.BorderSoft),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = displayName,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AmoledColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                                    ) {
                                        RoleBadgeChip(
                                            label = "Online Pool Holder",
                                            selected = onlineCustodianIdx == i,
                                            dotColor = AmoledColors.Emerald,
                                            onClick = { onlineCustodianIdx = i },
                                            modifier = Modifier.weight(1f)
                                        )
                                        RoleBadgeChip(
                                            label = "Cash Pool Holder",
                                            selected = cashCustodianIdx == i,
                                            dotColor = AmoledColors.Amber,
                                            onClick = { cashCustodianIdx = i },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (showOptionalUpis) {
                                        Spacer(Modifier.height(8.dp))
                                        AmoledTextField(
                                            value = memberUpis[i],
                                            onValueChange = { memberUpis[i] = it },
                                            label = "UPI ID (optional)",
                                            placeholder = "name@okicici",
                                            capitalization = KeyboardCapitalization.None,
                                            imeAction = if (hasNextUpi) ImeAction.Next else ImeAction.Done,
                                            keyboardActions = KeyboardActions(
                                                onNext = {
                                                    if (hasNextUpi) focusFieldSafely(memberUpiFocusNodes[i + 1])
                                                    else focusManager.clearFocus()
                                                },
                                                onDone = { focusManager.clearFocus() }
                                            ),
                                            modifier = Modifier.focusRequester(memberUpiFocusNodes[i])
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        Button(
            enabled = canCreate,
            onClick = {
                val drafts = (0 until activeCount).map { idx ->
                    MemberDraft(
                        name = memberNames[idx].ifBlank { if (idx == 0) "You" else "Friend ${idx + 1}" },
                        upiId = memberUpis[idx],
                        isPrimaryUser = idx == 0,
                        initialOnlineContributionPaise = memberOnlinePaiseList[idx],
                        initialCashContributionPaise = memberCashPaiseList[idx]
                    )
                }
                onCreateTrip(
                    tripName.trim(),
                    budgetPaise,
                    myOnlinePaise,
                    myCashPaise,
                    drafts,
                    onlineCustodianIdx,
                    cashCustodianIdx
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = AmoledColors.AccentWhite,
                contentColor = Color.Black,
                disabledContainerColor = AmoledColors.SurfaceElevated,
                disabledContentColor = AmoledColors.TextMuted
            )
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = when {
                    tripName.trim().isEmpty() -> "Enter Trip Name"
                    activeCount == 0 -> "Select Trip Size"
                    budgetPaise <= 0L -> "Enter Budget"
                    else -> "Start Trip"
                },
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }

        Spacer(Modifier.height(28.dp))
    }
}

@Composable
fun AmoledTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = if (keyboardType == KeyboardType.Text) {
        KeyboardCapitalization.Sentences
    } else {
        KeyboardCapitalization.None
    },
    imeAction: ImeAction = ImeAction.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        placeholder = if (placeholder.isNotEmpty()) ({ Text(placeholder, fontSize = 13.sp, color = AmoledColors.TextMuted) }) else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            capitalization = capitalization,
            imeAction = imeAction
        ),
        keyboardActions = keyboardActions,
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AmoledColors.AccentWhite,
            unfocusedBorderColor = AmoledColors.Border,
            focusedContainerColor = AmoledColors.SurfaceElevated,
            unfocusedContainerColor = AmoledColors.SurfaceElevated,
            focusedTextColor = AmoledColors.TextPrimary,
            unfocusedTextColor = AmoledColors.TextPrimary,
            focusedLabelColor = AmoledColors.TextPrimary,
            unfocusedLabelColor = AmoledColors.TextSecondary,
            cursorColor = AmoledColors.AccentWhite
        ),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
private fun ReadOnlyPoolValueBox(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = AmoledColors.Surface,
        border = BorderStroke(1.dp, AmoledColors.BorderSoft),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                fontSize = 11.sp,
                color = AmoledColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SmallRoundButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(11.dp),
        color = AmoledColors.SurfaceElevated,
        border = BorderStroke(1.dp, AmoledColors.Border),
        modifier = Modifier
            .requiredSize(34.dp)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = AmoledColors.TextPrimary, modifier = Modifier.size(17.dp))
        }
    }
}

@Composable
private fun PoolPreviewBadge(
    title: String,
    value: String,
    color: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = AmoledColors.SurfaceElevated,
        border = BorderStroke(1.dp, AmoledColors.BorderSoft),
        modifier = modifier.heightIn(min = 78.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(15.dp))
                Spacer(Modifier.height(6.dp))
                Text(
                    text = title,
                    fontSize = 10.sp,
                    color = AmoledColors.TextMuted,
                    minLines = 2,
                    maxLines = 2,
                    lineHeight = 12.sp
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = value,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RoleBadgeChip(
    label: String,
    selected: Boolean,
    dotColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) AmoledColors.CapsulePill else AmoledColors.SurfaceHighlight,
        border = BorderStroke(1.dp, if (selected) AmoledColors.BorderStrong else AmoledColors.BorderSoft),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (selected) dotColor else AmoledColors.TextMuted.copy(alpha = 0.45f))
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) AmoledColors.TextPrimary else AmoledColors.TextSecondary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
