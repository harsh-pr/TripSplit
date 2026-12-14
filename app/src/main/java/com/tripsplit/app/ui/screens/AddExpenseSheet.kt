package com.tripsplit.app.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tripsplit.app.domain.*
import com.tripsplit.app.ocr.UpiReceiptParser
import com.tripsplit.app.ui.PendingExpenseDraft
import com.tripsplit.app.ui.components.BouncyCard
import com.tripsplit.app.ui.components.FullScreenReceiptDialog
import com.tripsplit.app.ui.components.LocalReceiptThumbnail
import com.tripsplit.app.ui.components.SlidingPillTabs
import com.tripsplit.app.ui.theme.AmoledColors
import com.tripsplit.app.ui.theme.accentColor
import com.tripsplit.app.ui.theme.icon
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddExpenseSheet(
    draft: PendingExpenseDraft,
    members: List<MemberModel>,
    onlinePoolSummary: PoolSummary?,
    cashPoolSummary: PoolSummary?,
    createCameraUri: () -> Uri,
    onAttachImage: (Uri) -> Unit,
    onDismiss: () -> Unit,
    onDeleteExisting: (() -> Unit)?,
    onSave: (
        existingExpenseId: Long?,
        expenseType: ExpenseType,
        splitMode: SplitMode,
        amountPaise: Long,
        title: String,
        merchant: String,
        upiRefId: String,
        paymentApp: String,
        category: ExpenseCategory,
        paymentSource: PaymentSource,
        paidByMemberId: Long?,
        imagePath: String?,
        occurredAt: Long,
        source: ExpenseSource,
        splitsMap: Map<Long, Long>,
        lockedIds: Set<Long>,
        extraPoolAmountPaise: Long,
        extraPoolPayerIds: List<Long>
    ) -> Unit
) {
    val context = LocalContext.current
    val primaryMemberId = remember(members) {
        members.firstOrNull { it.isPrimaryUser }?.id ?: members.firstOrNull()?.id
    }

    var amountText by remember(draft.existingExpenseId) {
        mutableStateOf(
            draft.parsed.amountPaise?.let { SplitCalculator.paiseToEditableRupees(it) } ?: ""
        )
    }
    var titleText by remember(draft.existingExpenseId) {
        mutableStateOf(draft.parsed.note.ifBlank { draft.parsed.suggestedTitle })
    }
    var merchantText by remember(draft.existingExpenseId) {
        mutableStateOf(draft.parsed.merchant)
    }
    var upiRefText by remember(draft.existingExpenseId) {
        mutableStateOf(draft.parsed.upiRefId)
    }
    var paymentAppText by remember(draft.existingExpenseId) {
        mutableStateOf(draft.parsed.paymentApp)
    }
    var category by remember(draft.existingExpenseId) {
        mutableStateOf(draft.parsed.category)
    }
    var occurredAt by remember(draft.existingExpenseId) {
        mutableLongStateOf(draft.parsed.occurredAtMillis ?: System.currentTimeMillis())
    }
    var expenseType by remember(draft.existingExpenseId) {
        mutableStateOf(draft.expenseType)
    }
    var paymentTypePicked by remember(draft.existingExpenseId) {
        mutableStateOf(!draft.askPaymentTypeFirst)
    }
    var splitMode by remember(draft.existingExpenseId) {
        mutableStateOf(draft.splitMode)
    }
    var paymentSource by remember(draft.existingExpenseId) {
        mutableStateOf(draft.paymentSource)
    }
    var personalIsCash by remember(draft.existingExpenseId) {
        mutableStateOf(
            draft.existingExpenseId != null &&
                draft.expenseType == ExpenseType.PERSONAL &&
                draft.parsed.paymentApp.equals("Cash", ignoreCase = true)
        )
    }
    var directPayerId by remember(draft.existingExpenseId) {
        mutableStateOf(draft.paidByMemberId ?: primaryMemberId)
    }
    var categoryManuallyPicked by remember(draft.existingExpenseId) {
        mutableStateOf(draft.existingExpenseId != null)
    }
    var showRawOcr by remember { mutableStateOf(false) }

    LaunchedEffect(draft.parsed) {
        if (amountText.isBlank() && draft.parsed.amountPaise != null) {
            amountText = SplitCalculator.paiseToEditableRupees(draft.parsed.amountPaise)
        }
        val preferredNote = draft.parsed.note.ifBlank { draft.parsed.suggestedTitle }
        if (titleText.isBlank() && preferredNote.isNotBlank()) {
            titleText = preferredNote
        } else if (draft.parsed.note.isNotBlank() && titleText == draft.parsed.merchant) {
            titleText = draft.parsed.note
        }
        if (merchantText.isBlank() && draft.parsed.merchant.isNotBlank()) {
            merchantText = draft.parsed.merchant
        }
        if (upiRefText.isBlank() && draft.parsed.upiRefId.isNotBlank()) {
            upiRefText = draft.parsed.upiRefId
        }
        if (paymentAppText.isBlank() && draft.parsed.paymentApp.isNotBlank()) {
            paymentAppText = draft.parsed.paymentApp
            personalIsCash = false
        }
        if (!categoryManuallyPicked) {
            val inferred = if (draft.parsed.category != ExpenseCategory.MISC) {
                draft.parsed.category
            } else {
                UpiReceiptParser.inferCategoryWithPriority(titleText, merchantText, draft.parsed.rawText)
            }
            if (inferred != ExpenseCategory.MISC) {
                category = inferred
            }
        }
        if (draft.parsed.occurredAtMillis != null && draft.existingExpenseId == null) {
            occurredAt = draft.parsed.occurredAtMillis
        }
    }

    LaunchedEffect(titleText, merchantText, categoryManuallyPicked) {
        if (!categoryManuallyPicked) {
            val inferred = UpiReceiptParser.inferCategoryWithPriority(titleText, merchantText, draft.parsed.rawText)
            if (inferred != ExpenseCategory.MISC) {
                category = inferred
            }
        }
    }

    val includedMap = remember(members, draft.existingExpenseId) {
        mutableStateMapOf<Long, Boolean>().apply {
            val existingIds = draft.existingSplits.map { it.memberId }.toSet()
            members.forEach { m ->
                this[m.id] = if (draft.existingSplits.isEmpty()) true else m.id in existingIds
            }
        }
    }
    val customInputsMap = remember(members, draft.existingExpenseId) {
        mutableStateMapOf<Long, String>().apply {
            val splitByMember = draft.existingSplits.associateBy { it.memberId }
            members.forEach { m ->
                val split = splitByMember[m.id]
                this[m.id] = if (split != null && split.isLocked) {
                    SplitCalculator.paiseToEditableRupees(split.shareAmountPaise)
                } else {
                    ""
                }
            }
        }
    }

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var showFullImage by remember { mutableStateOf(false) }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) onAttachImage(uri)
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            onAttachImage(uri)
        }
    }

    val amountPaise = SplitCalculator.rupeesToPaise(amountText) ?: 0L

    val activePoolSummary = when {
        expenseType != ExpenseType.COMMON -> null
        paymentSource == PaymentSource.ONLINE_POOL -> onlinePoolSummary
        paymentSource == PaymentSource.CASH_POOL -> cashPoolSummary
        else -> null
    }
    val existingSamePoolPaise = if (
        draft.existingExpenseId != null &&
        draft.expenseType == ExpenseType.COMMON &&
        draft.paymentSource == paymentSource
    ) (draft.parsed.amountPaise ?: 0L) else 0L
    val availablePoolPaise = activePoolSummary?.let { it.remainingPaise + existingSamePoolPaise }
    val usablePoolPaise = (availablePoolPaise ?: 0L).coerceAtLeast(0L)
    val poolShortfallPaise = if (activePoolSummary != null && amountPaise > usablePoolPaise) {
        amountPaise - usablePoolPaise
    } else 0L

    val extraPayersMap = remember(draft.existingExpenseId, members) {
        mutableStateMapOf<Long, Boolean>().apply {
            members.forEach { put(it.id, false) }
        }
    }
    LaunchedEffect(poolShortfallPaise > 0L, paymentSource, activePoolSummary?.pool?.custodianMemberId) {
        if (poolShortfallPaise > 0L && extraPayersMap.values.none { it }) {
            val defaultPayer = activePoolSummary?.pool?.custodianMemberId ?: primaryMemberId
            if (defaultPayer != null) {
                extraPayersMap[defaultPayer] = true
            }
        }
    }
    val selectedExtraPayerIds = members.map { it.id }.filter { extraPayersMap[it] == true }

    val splitPreviewResult = remember(
        amountPaise,
        expenseType,
        splitMode,
        primaryMemberId,
        includedMap.toMap(),
        customInputsMap.toMap()
    ) {
        if (expenseType == ExpenseType.PERSONAL) {
            val owner = primaryMemberId
            if (owner == null || amountPaise <= 0L) {
                SplitCalculationResult.Error("Enter an amount")
            } else {
                SplitCalculationResult.Success(mapOf(owner to amountPaise), setOf(owner))
            }
        } else if (splitMode == SplitMode.EQUAL) {
            val selected = members.map { it.id }.filter { includedMap[it] == true }
            if (selected.isEmpty()) {
                SplitCalculationResult.Error("Select at least 1 person")
            } else {
                SplitCalculationResult.Success(
                    SplitCalculator.calculateEqualSplits(amountPaise, selected),
                    emptySet()
                )
            }
        } else {
            val entries = members.map { m ->
                val raw = customInputsMap[m.id].orEmpty().trim()
                val locked = if (raw.isEmpty()) null else SplitCalculator.rupeesToPaise(raw)
                CustomSplitEntry(
                    memberId = m.id,
                    included = includedMap[m.id] == true,
                    lockedAmountPaise = locked
                )
            }
            SplitCalculator.calculateCustomSplits(amountPaise, entries)
        }
    }

    if (showFullImage && draft.imagePath != null) {
        FullScreenReceiptDialog(
            imagePath = draft.imagePath,
            title = titleText.ifBlank { "Payment Receipt" },
            onDismiss = { showFullImage = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledColors.Black)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (draft.existingExpenseId != null) "Edit Expense"
                    else if (draft.source == ExpenseSource.SHARE) "Shared Receipt"
                    else if (expenseType == ExpenseType.PERSONAL) "Add Personal Expense"
                    else "Add Common Expense",
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Bold,
                    color = AmoledColors.TextPrimary
                )
                val metaLine = listOfNotNull(
                    paymentAppText.takeIf { it.isNotBlank() && it != "Cash" && it != "Online" },
                    upiRefText.takeIf { it.isNotBlank() }?.let { "UTR $it" }
                ).joinToString(" · ")
                if (metaLine.isNotBlank()) {
                    Text(
                        text = metaLine,
                        fontSize = 11.sp,
                        color = AmoledColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row {
                if (onDeleteExisting != null) {
                    IconButton(onClick = onDeleteExisting) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = AmoledColors.Coral)
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = AmoledColors.TextSecondary)
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Receipt Preview & Quick-Action Card
        BouncyCard(
            backgroundBrush = if (draft.imagePath != null) AmoledColors.HeroCardBrush else null,
            borderColor = if (draft.imagePath != null) AmoledColors.BorderStrong else AmoledColors.Border
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LocalReceiptThumbnail(
                        imagePath = draft.imagePath,
                        size = 54.dp,
                        onClick = if (draft.imagePath != null) ({ showFullImage = true }) else null
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        if (draft.isScanningOcr) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = AmoledColors.AccentWhite
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Scanning receipt offline...", fontSize = 13.sp, color = AmoledColors.TextPrimary)
                            }
                        } else if (draft.imagePath != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = AmoledColors.TextPrimary, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (amountPaise > 0L) "Detected ${SplitCalculator.formatPaise(amountPaise)}" else "Receipt attached",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AmoledColors.TextPrimary
                                )
                            }
                            val sub = listOfNotNull(
                                merchantText.takeIf { it.isNotBlank() },
                                titleText.takeIf { it.isNotBlank() && it != merchantText }
                            ).joinToString(" · ")
                            Text(
                                text = sub.ifBlank { "Offline OCR ready" },
                                fontSize = 11.sp,
                                color = AmoledColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        } else {
                            Text("Attach receipt or bill", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = AmoledColors.TextPrimary)
                            Text("Scans offline with ML Kit OCR", fontSize = 11.sp, color = AmoledColors.TextSecondary)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(
                            onClick = {
                                val uri = createCameraUri()
                                pendingCameraUri = uri
                                cameraLauncher.launch(uri)
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Rounded.CameraAlt, contentDescription = "Camera", tint = AmoledColors.TextPrimary, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { galleryLauncher.launch("image/*") },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Gallery", tint = AmoledColors.TextPrimary, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                if (draft.imagePath != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallActionPill(
                            icon = Icons.Rounded.ZoomIn,
                            label = "Zoom Receipt",
                            onClick = { showFullImage = true }
                        )
                        if (draft.parsed.rawText.isNotBlank()) {
                            SmallActionPill(
                                icon = Icons.Rounded.Visibility,
                                label = if (showRawOcr) "Hide OCR" else "View OCR",
                                active = showRawOcr,
                                onClick = { showRawOcr = !showRawOcr }
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = showRawOcr && draft.parsed.rawText.isNotBlank(),
                    enter = fadeIn(tween(150)) + expandVertically(tween(200, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(100)) + shrinkVertically(tween(180, easing = FastOutSlowInEasing))
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = AmoledColors.SurfaceElevated,
                        border = BorderStroke(1.dp, AmoledColors.BorderSoft),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                    ) {
                        Text(
                            text = draft.parsed.rawText,
                            fontSize = 10.sp,
                            color = AmoledColors.TextSecondary,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Common vs Personal Selector
        BouncyCard(
            borderColor = if (!paymentTypePicked) AmoledColors.BorderStrong else AmoledColors.Border
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = if (!paymentTypePicked) "Where should this payment go?" else "Payment Type",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (!paymentTypePicked) AmoledColors.TextPrimary else AmoledColors.TextSecondary
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val commonSelected = paymentTypePicked && expenseType == ExpenseType.COMMON
                    BouncyCard(
                        onClick = {
                            paymentTypePicked = true
                            expenseType = ExpenseType.COMMON
                            if (draft.existingExpenseId == null && paymentSource == PaymentSource.DIRECT) {
                                paymentSource = if (draft.source == ExpenseSource.SHARE) PaymentSource.ONLINE_POOL else PaymentSource.CASH_POOL
                            }
                        },
                        containerColor = if (commonSelected) AmoledColors.AccentWhite else AmoledColors.SurfaceElevated,
                        borderColor = if (commonSelected) AmoledColors.AccentWhite else AmoledColors.Border,
                        cornerRadius = 16.dp,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.Groups,
                                    contentDescription = null,
                                    tint = if (commonSelected) Color.Black else AmoledColors.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Common",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = if (commonSelected) Color.Black else AmoledColors.TextPrimary
                                )
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = "Group pool & split",
                                fontSize = 11.sp,
                                color = if (commonSelected) Color.Black.copy(alpha = 0.7f) else AmoledColors.TextSecondary
                            )
                        }
                    }

                    val personalSelected = paymentTypePicked && expenseType == ExpenseType.PERSONAL
                    BouncyCard(
                        onClick = {
                            paymentTypePicked = true
                            expenseType = ExpenseType.PERSONAL
                            paymentSource = PaymentSource.DIRECT
                            if (draft.source == ExpenseSource.SHARE) {
                                personalIsCash = false
                            }
                        },
                        containerColor = if (personalSelected) AmoledColors.AccentWhite else AmoledColors.SurfaceElevated,
                        borderColor = if (personalSelected) AmoledColors.AccentWhite else AmoledColors.Border,
                        cornerRadius = 16.dp,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = if (personalSelected) Color.Black else AmoledColors.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Personal",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    color = if (personalSelected) Color.Black else AmoledColors.TextPrimary
                                )
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = "My personal wallet",
                                fontSize = 11.sp,
                                color = if (personalSelected) Color.Black.copy(alpha = 0.7f) else AmoledColors.TextSecondary
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = !paymentTypePicked,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(120))
        ) {
            Column {
                Spacer(Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = AmoledColors.Surface,
                    border = BorderStroke(1.dp, AmoledColors.Border)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "EXTRACTED DETAILS",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = AmoledColors.TextMuted
                        )
                        Spacer(Modifier.height(10.dp))
                        DetailRow("Amount", if (amountPaise > 0L) SplitCalculator.formatPaise(amountPaise) else "Waiting / Enter manually")
                        DetailRow("Paid To", merchantText.ifBlank { "Not detected" })
                        DetailRow("Note / Why", titleText.ifBlank { "Not detected" })
                        DetailRow("Auto Category", category.label)
                        DetailRow(
                            "When",
                            SimpleDateFormat("dd MMM yyyy, h:mm a", Locale.ENGLISH).format(Date(occurredAt))
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Tap Common or Personal above to edit & save.",
                            fontSize = 11.sp,
                            color = AmoledColors.TextSecondary
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = paymentTypePicked,
            enter = fadeIn(tween(180)) + expandVertically(tween(220, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(200, easing = FastOutSlowInEasing))
        ) {
            Column {
                Spacer(Modifier.height(14.dp))

                AmoledTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = "Amount (₹)",
                    placeholder = "0",
                    keyboardType = KeyboardType.Decimal
                )
                Spacer(Modifier.height(8.dp))
                AmoledTextField(
                    value = titleText,
                    onValueChange = { titleText = it },
                    label = "Note / What you paid for",
                    placeholder = "e.g. Maggi & chai, Auto to station",
                    capitalization = KeyboardCapitalization.Sentences
                )
                Spacer(Modifier.height(8.dp))
                AmoledTextField(
                    value = merchantText,
                    onValueChange = { merchantText = it },
                    label = "Paid To / Payer Name",
                    placeholder = "e.g. Ramesh Kumar, Zomato",
                    capitalization = KeyboardCapitalization.Words
                )

                // Visually equal gap matching OutlinedTextField's floating label inset
                Spacer(Modifier.height(14.dp))

                val dateLabel = remember(occurredAt) {
                    SimpleDateFormat("dd MMM yyyy, h:mm a", Locale.ENGLISH).format(Date(occurredAt))
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AmoledColors.SurfaceElevated,
                    border = BorderStroke(1.dp, AmoledColors.Border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val cal = Calendar.getInstance().apply { timeInMillis = occurredAt }
                            DatePickerDialog(
                                context,
                                { _, year, month, day ->
                                    cal.set(year, month, day)
                                    TimePickerDialog(
                                        context,
                                        { _, hour, minute ->
                                            cal.set(Calendar.HOUR_OF_DAY, hour)
                                            cal.set(Calendar.MINUTE, minute)
                                            occurredAt = cal.timeInMillis
                                        },
                                        cal.get(Calendar.HOUR_OF_DAY),
                                        cal.get(Calendar.MINUTE),
                                        false
                                    ).show()
                                },
                                cal.get(Calendar.YEAR),
                                cal.get(Calendar.MONTH),
                                cal.get(Calendar.DAY_OF_MONTH)
                            ).show()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Schedule, contentDescription = null, tint = AmoledColors.TextSecondary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(dateLabel, fontSize = 13.sp, color = AmoledColors.TextPrimary)
                        Spacer(Modifier.weight(1f))
                        Text("Change", fontSize = 12.sp, color = AmoledColors.TextPrimary, fontWeight = FontWeight.Medium)
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Context-aware Payment Method:
                // - PERSONAL: Online Payment vs Cash Payment ONLY (no group pools or pocket clutter)
                // - COMMON: Online Pool vs Cash Pool vs Direct Paid
                if (expenseType == ExpenseType.PERSONAL) {
                    Text("Payment Method", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = AmoledColors.TextSecondary)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PersonalMethodCard(
                            icon = Icons.Rounded.AccountBalanceWallet,
                            title = "Online Payment",
                            dotColor = AmoledColors.Emerald,
                            selected = !personalIsCash,
                            onClick = {
                                personalIsCash = false
                                paymentSource = PaymentSource.DIRECT
                            },
                            modifier = Modifier.weight(1f)
                        )
                        PersonalMethodCard(
                            icon = Icons.Rounded.Payments,
                            title = "Cash Payment",
                            dotColor = AmoledColors.Amber,
                            selected = personalIsCash,
                            onClick = {
                                personalIsCash = true
                                paymentSource = PaymentSource.DIRECT
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Text("Paid From", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = AmoledColors.TextSecondary)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val sources = listOf(
                            PaymentSource.ONLINE_POOL to "Online Pool",
                            PaymentSource.CASH_POOL to "Cash Pool",
                            PaymentSource.DIRECT to "Direct Paid"
                        )
                        sources.forEach { (src, label) ->
                            val selected = paymentSource == src
                            val dotColor = when (src) {
                                PaymentSource.ONLINE_POOL -> AmoledColors.Emerald
                                PaymentSource.CASH_POOL -> AmoledColors.Amber
                                PaymentSource.DIRECT -> AmoledColors.TextPrimary
                            }
                            FilterChip(
                                selected = selected,
                                onClick = { paymentSource = src },
                                label = { Text(label, fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AmoledColors.CapsulePill,
                                    selectedLabelColor = dotColor,
                                    containerColor = AmoledColors.SurfaceElevated,
                                    labelColor = AmoledColors.TextSecondary
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = AmoledColors.Border,
                                    selectedBorderColor = AmoledColors.BorderStrong
                                )
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = paymentSource == PaymentSource.DIRECT,
                        enter = fadeIn(tween(160)) + expandVertically(tween(200)),
                        exit = fadeOut(tween(120)) + shrinkVertically(tween(180))
                    ) {
                        Column(modifier = Modifier.padding(top = 8.dp)) {
                            Text("Who paid directly?", fontSize = 12.sp, color = AmoledColors.TextSecondary)
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                members.forEach { member ->
                                    FilterChip(
                                        selected = directPayerId == member.id,
                                        onClick = { directPayerId = member.id },
                                        label = { Text(member.name, fontSize = 12.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = AmoledColors.CapsulePill,
                                            selectedLabelColor = AmoledColors.TextPrimary,
                                            containerColor = AmoledColors.SurfaceElevated,
                                            labelColor = AmoledColors.TextSecondary
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Category", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = AmoledColors.TextSecondary)
                    if (!categoryManuallyPicked && category != ExpenseCategory.MISC) {
                        Text("Auto-selected", fontSize = 10.sp, color = AmoledColors.TextSecondary)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExpenseCategory.entries.forEach { cat ->
                        val selected = category == cat
                        val accent = cat.accentColor()
                        FilterChip(
                            selected = selected,
                            onClick = {
                                category = cat
                                categoryManuallyPicked = true
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = cat.icon(),
                                    contentDescription = null,
                                    tint = if (selected) accent else AmoledColors.TextMuted,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            label = { Text(cat.label, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AmoledColors.CapsulePill,
                                selectedLabelColor = AmoledColors.TextPrimary,
                                containerColor = AmoledColors.SurfaceElevated,
                                labelColor = AmoledColors.TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = AmoledColors.Border,
                                selectedBorderColor = AmoledColors.BorderStrong
                            )
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Redesigned "Split Among" Card (for Common) vs Clean Personal Note
                AnimatedContent(targetState = expenseType, label = "splitSection") { type ->
                    if (type == ExpenseType.PERSONAL) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = AmoledColors.Surface,
                            border = BorderStroke(1.dp, AmoledColors.Border)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = AmoledColors.TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = "For You only — saved under your Personal Wallet (₹10k budget) without affecting friends or pools.",
                                    fontSize = 12.sp,
                                    color = AmoledColors.TextSecondary
                                )
                            }
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = AmoledColors.Surface,
                            border = BorderStroke(1.dp, AmoledColors.Border)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Split Among",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        color = AmoledColors.TextPrimary
                                    )
                                    val splitCount = (splitPreviewResult as? SplitCalculationResult.Success)?.splits?.size ?: 0
                                    Text(
                                        text = "$splitCount/${members.size} selected",
                                        fontSize = 11.sp,
                                        color = AmoledColors.TextSecondary
                                    )
                                }

                                Spacer(Modifier.height(10.dp))

                                SlidingPillTabs(
                                    items = listOf("Equal Split", "Custom / Pin"),
                                    selectedIndex = if (splitMode == SplitMode.EQUAL) 0 else 1,
                                    labelProvider = { it },
                                    onSelect = { idx ->
                                        splitMode = if (idx == 0) SplitMode.EQUAL else SplitMode.CUSTOM
                                    }
                                )

                                Spacer(Modifier.height(12.dp))

                                if (splitMode == SplitMode.EQUAL) {
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        members.forEach { member ->
                                            val isSelected = includedMap[member.id] == true
                                            FilterChip(
                                                selected = isSelected,
                                                onClick = { includedMap[member.id] = !isSelected },
                                                label = { Text(member.name, fontSize = 12.sp) },
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = AmoledColors.CapsulePill,
                                                    selectedLabelColor = AmoledColors.TextPrimary,
                                                    containerColor = AmoledColors.SurfaceElevated,
                                                    labelColor = AmoledColors.TextMuted
                                                ),
                                                border = FilterChipDefaults.filterChipBorder(
                                                    enabled = true,
                                                    selected = isSelected,
                                                    borderColor = AmoledColors.BorderSoft,
                                                    selectedBorderColor = AmoledColors.BorderStrong
                                                )
                                            )
                                        }
                                    }
                                    if (splitPreviewResult is SplitCalculationResult.Success && amountPaise > 0L) {
                                        val count = splitPreviewResult.splits.size
                                        val each = splitPreviewResult.splits.values.firstOrNull() ?: 0L
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = "$count of ${members.size} included · ~${SplitCalculator.formatPaise(each)} each",
                                            fontSize = 12.sp,
                                            color = AmoledColors.TextSecondary
                                        )
                                    }
                                } else {
                                    Text(
                                        text = "Pin an exact ₹ amount for someone, or leave blank to auto-split the rest equally.",
                                        fontSize = 11.sp,
                                        color = AmoledColors.TextSecondary
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    val customSplits = (splitPreviewResult as? SplitCalculationResult.Success)?.splits.orEmpty()
                                    members.forEach { member ->
                                        val isIncluded = includedMap[member.id] == true
                                        val autoPreview = customSplits[member.id]
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = AmoledColors.SurfaceElevated,
                                            border = BorderStroke(
                                                1.dp,
                                                if (isIncluded) AmoledColors.Border else AmoledColors.BorderSoft
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 4.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clickable { includedMap[member.id] = !isIncluded },
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(20.dp)
                                                            .clip(CircleShape)
                                                            .background(if (isIncluded) AmoledColors.AccentWhite else AmoledColors.SurfaceHighlight),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        if (isIncluded) {
                                                            Icon(
                                                                Icons.Rounded.Check,
                                                                contentDescription = null,
                                                                tint = Color.Black,
                                                                modifier = Modifier.size(13.dp)
                                                            )
                                                        }
                                                    }
                                                    Spacer(Modifier.width(10.dp))
                                                    Column {
                                                        Text(
                                                            text = member.name,
                                                            fontSize = 13.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            color = if (isIncluded) AmoledColors.TextPrimary else AmoledColors.TextMuted
                                                        )
                                                        if (!isIncluded) {
                                                            Text("Excluded (₹0)", fontSize = 10.sp, color = AmoledColors.TextMuted)
                                                        } else {
                                                            val pinned = customInputsMap[member.id].orEmpty().isNotBlank()
                                                            Text(
                                                                text = if (pinned) "Pinned" else "Auto remainder",
                                                                fontSize = 10.sp,
                                                                color = if (pinned) AmoledColors.TextPrimary else AmoledColors.TextMuted
                                                            )
                                                        }
                                                    }
                                                }

                                                if (isIncluded) {
                                                    OutlinedTextField(
                                                        value = customInputsMap[member.id].orEmpty(),
                                                        onValueChange = { customInputsMap[member.id] = it },
                                                        placeholder = {
                                                            Text(
                                                                text = if (autoPreview != null && amountPaise > 0L)
                                                                    SplitCalculator.formatPaise(autoPreview)
                                                                else "Auto",
                                                                fontSize = 12.sp,
                                                                color = AmoledColors.TextSecondary
                                                            )
                                                        },
                                                        singleLine = true,
                                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                        shape = RoundedCornerShape(12.dp),
                                                        colors = OutlinedTextFieldDefaults.colors(
                                                            focusedBorderColor = AmoledColors.AccentWhite,
                                                            unfocusedBorderColor = AmoledColors.Border,
                                                            focusedContainerColor = AmoledColors.Surface,
                                                            unfocusedContainerColor = AmoledColors.Surface,
                                                            focusedTextColor = AmoledColors.TextPrimary,
                                                            unfocusedTextColor = AmoledColors.TextPrimary
                                                        ),
                                                        modifier = Modifier.width(136.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (splitPreviewResult is SplitCalculationResult.Error && amountPaise > 0L) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = splitPreviewResult.message,
                                        fontSize = 12.sp,
                                        color = AmoledColors.Coral
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = expenseType == ExpenseType.COMMON && poolShortfallPaise > 0L && activePoolSummary != null,
                    enter = fadeIn(tween(160)) + expandVertically(tween(200)),
                    exit = fadeOut(tween(120)) + shrinkVertically(tween(180))
                ) {
                    val poolLabel = if (paymentSource == PaymentSource.ONLINE_POOL) "Online Pool" else "Cash Pool"
                    val accentColor = if (paymentSource == PaymentSource.ONLINE_POOL) AmoledColors.Emerald else AmoledColors.Amber
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = AmoledColors.Surface,
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "Who paid ${SplitCalculator.formatPaise(poolShortfallPaise)} extra?",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = AmoledColors.TextPrimary
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "$poolLabel only has ${SplitCalculator.formatPaise(usablePoolPaise)} left · ${SplitCalculator.formatPaise(poolShortfallPaise)} will be credited to who covered it",
                                fontSize = 11.sp,
                                color = AmoledColors.TextSecondary
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                members.forEach { member ->
                                    val picked = extraPayersMap[member.id] == true
                                    FilterChip(
                                        selected = picked,
                                        onClick = { extraPayersMap[member.id] = !picked },
                                        label = { Text(member.name, fontSize = 12.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = AmoledColors.CapsulePill,
                                            selectedLabelColor = accentColor,
                                            containerColor = AmoledColors.SurfaceElevated,
                                            labelColor = AmoledColors.TextSecondary
                                        ),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = picked,
                                            borderColor = AmoledColors.Border,
                                            selectedBorderColor = accentColor.copy(alpha = 0.7f)
                                        )
                                    )
                                }
                            }
                            if (selectedExtraPayerIds.isEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Select at least 1 person who paid the extra amount",
                                    fontSize = 11.sp,
                                    color = AmoledColors.Coral
                                )
                            } else if (selectedExtraPayerIds.size > 1) {
                                Spacer(Modifier.height(4.dp))
                                val perPayer = poolShortfallPaise / selectedExtraPayerIds.size
                                Text(
                                    text = "~${SplitCalculator.formatPaise(perPayer)} each across ${selectedExtraPayerIds.size} people",
                                    fontSize = 11.sp,
                                    color = AmoledColors.TextMuted
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                val canSave = amountPaise > 0L &&
                    splitPreviewResult is SplitCalculationResult.Success &&
                    !draft.isScanningOcr &&
                    (poolShortfallPaise == 0L || selectedExtraPayerIds.isNotEmpty())

                Button(
                    enabled = canSave,
                    onClick = {
                        val success = splitPreviewResult as? SplitCalculationResult.Success ?: return@Button
                        val resolvedPaidBy = when {
                            expenseType == ExpenseType.PERSONAL -> primaryMemberId
                            paymentSource == PaymentSource.DIRECT -> directPayerId ?: primaryMemberId
                            else -> null
                        }
                        val resolvedPaymentApp = if (expenseType == ExpenseType.PERSONAL) {
                            if (personalIsCash) "Cash"
                            else paymentAppText.takeIf { it.isNotBlank() && !it.equals("Cash", ignoreCase = true) } ?: "Online"
                        } else {
                            paymentAppText
                        }
                        val resolvedSplitMode = if (expenseType == ExpenseType.PERSONAL) SplitMode.PERSONAL else splitMode
                        onSave(
                            draft.existingExpenseId,
                            expenseType,
                            resolvedSplitMode,
                            amountPaise,
                            titleText,
                            merchantText,
                            upiRefText,
                            resolvedPaymentApp,
                            category,
                            if (expenseType == ExpenseType.PERSONAL) PaymentSource.DIRECT else paymentSource,
                            resolvedPaidBy,
                            draft.imagePath,
                            occurredAt,
                            draft.source,
                            success.splits,
                            success.lockedIds,
                            if (expenseType == ExpenseType.COMMON) poolShortfallPaise else 0L,
                            if (expenseType == ExpenseType.COMMON && poolShortfallPaise > 0L) selectedExtraPayerIds else emptyList()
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
                        text = if (draft.existingExpenseId != null) "Update Expense"
                        else if (expenseType == ExpenseType.PERSONAL) "Save to Personal Wallet"
                        else "Save to Common Pool",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }

                Spacer(Modifier.height(26.dp))
            }
        }
    }
}

@Composable
private fun PersonalMethodCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    dotColor: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) AmoledColors.CapsulePill else AmoledColors.SurfaceElevated,
        border = BorderStroke(1.dp, if (selected) AmoledColors.BorderStrong else AmoledColors.BorderSoft),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (selected) dotColor else AmoledColors.TextMuted)
            )
            Spacer(Modifier.width(7.dp))
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) AmoledColors.TextPrimary else AmoledColors.TextSecondary,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) AmoledColors.TextPrimary else AmoledColors.TextSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SmallActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (active) AmoledColors.CapsulePill else AmoledColors.SurfaceElevated,
        border = BorderStroke(1.dp, if (active) AmoledColors.BorderStrong else AmoledColors.Border),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) AmoledColors.TextPrimary else AmoledColors.TextSecondary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = AmoledColors.TextPrimary,
                maxLines = 1
            )
        }
    }
}
