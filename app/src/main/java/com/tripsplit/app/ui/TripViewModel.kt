package com.tripsplit.app.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tripsplit.app.TripSplitApp
import com.tripsplit.app.data.MemberDraft
import com.tripsplit.app.domain.*
import com.tripsplit.app.export.TripReportExporter
import com.tripsplit.app.notifications.BudgetAlertNotifier
import com.tripsplit.app.ocr.ParsedReceipt
import com.tripsplit.app.ocr.UpiReceiptParser
import com.tripsplit.app.widget.TripSplitQuickAddWidget
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class PendingExpenseDraft(
    val existingExpenseId: Long? = null,
    val parsed: ParsedReceipt = ParsedReceipt(),
    val imagePath: String? = null,
    val isScanningOcr: Boolean = false,
    val askPaymentTypeFirst: Boolean = false,
    val expenseType: ExpenseType = ExpenseType.COMMON,
    val splitMode: SplitMode = SplitMode.EQUAL,
    val paymentSource: PaymentSource = PaymentSource.ONLINE_POOL,
    val paidByMemberId: Long? = null,
    val source: ExpenseSource = ExpenseSource.MANUAL,
    val existingSplits: List<ExpenseSplitModel> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
class TripViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as TripSplitApp
    private val repository = app.repository
    private val receiptStorage = app.receiptStorage
    private val ocrEngine = app.ocrEngine
    private val prefs = application.getSharedPreferences("tripsplit_prefs", Context.MODE_PRIVATE)

    val allTrips: StateFlow<List<TripModel>> = repository.observeAllTrips()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allTripOverviews: StateFlow<List<TripAccountingSummary>> = repository.observeAllTripOverviews()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedTripId = MutableStateFlow<Long?>(
        prefs.getLong("active_trip_id", -1L).takeIf { it > 0L }
    )
    val selectedTripId: StateFlow<Long?> = _selectedTripId.asStateFlow()

    val tripSummary: StateFlow<TripAccountingSummary?> = _selectedTripId
        .flatMapLatest { id ->
            if (id == null) flowOf(null) else repository.observeTripSummary(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val expenses: StateFlow<List<ExpenseModel>> = _selectedTripId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else repository.observeExpenses(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val splits: StateFlow<List<ExpenseSplitModel>> = _selectedTripId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else repository.observeSplits(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val topUps: StateFlow<List<PoolTopUpModel>> = _selectedTripId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else repository.observeTopUps(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val personalAdjustments: StateFlow<List<PersonalAdjustmentModel>> = _selectedTripId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList()) else repository.observePersonalAdjustments(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settledMap: StateFlow<Map<String, Boolean>> = _selectedTripId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyMap()) else repository.observeSettledMap(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _activeDraft = MutableStateFlow<PendingExpenseDraft?>(null)
    val activeDraft: StateFlow<PendingExpenseDraft?> = _activeDraft.asStateFlow()

    init {
        viewModelScope.launch {
            allTrips.collect { trips ->
                val current = _selectedTripId.value
                if (trips.isNotEmpty() && (current == null || trips.none { it.id == current })) {
                    selectTrip(trips.first().id)
                } else if (trips.isEmpty()) {
                    _selectedTripId.value = null
                }
            }
        }
        viewModelScope.launch {
            tripSummary.filterNotNull().distinctUntilChanged().collect { activeSummary ->
                BudgetAlertNotifier.checkAndNotify(app, activeSummary)
            }
        }
    }

    private val upiSaveJobs = mutableMapOf<Long, Job>()

    fun selectTrip(tripId: Long) {
        _selectedTripId.value = tripId
        prefs.edit().putLong("active_trip_id", tripId).apply()
        TripSplitQuickAddWidget.refreshAll(app)
    }

    fun createTrip(
        name: String,
        budgetPerPersonPaise: Long,
        onlinePerPersonPaise: Long,
        cashPerPersonPaise: Long,
        members: List<MemberDraft>,
        onlineCustodianIndex: Int,
        cashCustodianIndex: Int
    ) {
        viewModelScope.launch {
            val newId = repository.createTrip(
                name = name,
                budgetPerPersonPaise = budgetPerPersonPaise,
                onlinePerPersonPaise = onlinePerPersonPaise,
                cashPerPersonPaise = cashPerPersonPaise,
                memberDrafts = members,
                onlineCustodianIndex = onlineCustodianIndex,
                cashCustodianIndex = cashCustodianIndex
            )
            selectTrip(newId)
        }
    }

    fun deleteTrip(tripId: Long) {
        viewModelScope.launch {
            repository.deleteTrip(tripId)
            invalidateTripCache(tripId, common = true, personal = true, qrImages = true)
            BudgetAlertNotifier.clearTripAlerts(app, tripId)
            if (_selectedTripId.value == tripId) {
                prefs.edit().remove("active_trip_id").apply()
                _selectedTripId.value = null
            }
            TripSplitQuickAddWidget.refreshAll(app)
        }
    }

    fun addTopUp(poolId: Long, amountPaise: Long, fundedByMemberIds: List<Long>, note: String) {
        val tripId = _selectedTripId.value ?: return
        viewModelScope.launch {
            repository.addPoolTopUp(
                tripId = tripId,
                poolId = poolId,
                amountPaise = amountPaise,
                fundedByMemberIds = fundedByMemberIds,
                note = note
            )
            invalidateTripCache(tripId, common = true, personal = false, qrImages = true)
            TripSplitQuickAddWidget.refreshAll(app)
        }
    }

    fun deleteTopUp(topUpId: Long) {
        viewModelScope.launch {
            repository.deleteTopUp(topUpId)
            _selectedTripId.value?.let { invalidateTripCache(it, common = true, personal = false, qrImages = true) }
            TripSplitQuickAddWidget.refreshAll(app)
        }
    }

    fun addPersonalAdjustment(amountPaise: Long, note: String) {
        val tripId = _selectedTripId.value ?: return
        viewModelScope.launch {
            repository.addPersonalAdjustment(tripId, amountPaise, note)
            invalidateTripCache(tripId, common = false, personal = true, qrImages = false)
            TripSplitQuickAddWidget.refreshAll(app)
        }
    }

    fun deletePersonalAdjustment(adjustmentId: Long) {
        viewModelScope.launch {
            repository.deletePersonalAdjustment(adjustmentId)
            _selectedTripId.value?.let { invalidateTripCache(it, common = false, personal = true, qrImages = false) }
            TripSplitQuickAddWidget.refreshAll(app)
        }
    }

    fun openNewManualExpense(defaultType: ExpenseType) {
        _activeDraft.value = PendingExpenseDraft(
            askPaymentTypeFirst = false,
            expenseType = defaultType,
            splitMode = if (defaultType == ExpenseType.PERSONAL) SplitMode.PERSONAL else SplitMode.EQUAL,
            paymentSource = if (defaultType == ExpenseType.PERSONAL) PaymentSource.DIRECT else PaymentSource.CASH_POOL,
            source = ExpenseSource.MANUAL
        )
    }

    fun startScanFromGalleryUri(uri: Uri) {
        viewModelScope.launch {
            val savedPath = receiptStorage.persistImageFromUri(uri) ?: return@launch
            _activeDraft.value = PendingExpenseDraft(
                imagePath = savedPath,
                isScanningOcr = true,
                askPaymentTypeFirst = true,
                expenseType = ExpenseType.COMMON,
                splitMode = SplitMode.EQUAL,
                paymentSource = PaymentSource.ONLINE_POOL,
                source = ExpenseSource.SHARE
            )
            val scan = ocrEngine.scanReceipt(savedPath)
            val parsed = UpiReceiptParser.parse(
                sharedText = null,
                ocrText = scan.fullText,
                heroAmountCandidate = scan.heroAmountCandidate
            )
            val latest = _activeDraft.value ?: return@launch
            _activeDraft.value = latest.copy(
                isScanningOcr = false,
                parsed = mergeParsedWithExisting(latest.parsed, parsed)
            )
        }
    }

    fun openEditExpense(expense: ExpenseModel) {
        val existingSplits = splits.value.filter { it.expenseId == expense.id }
        _activeDraft.value = PendingExpenseDraft(
            existingExpenseId = expense.id,
            parsed = ParsedReceipt(
                amountPaise = expense.amountPaise,
                occurredAtMillis = expense.occurredAt,
                merchant = expense.merchant,
                note = expense.title,
                upiRefId = expense.upiRefId,
                paymentApp = expense.paymentApp,
                category = expense.category,
                suggestedTitle = expense.title
            ),
            imagePath = expense.imagePath,
            askPaymentTypeFirst = false,
            expenseType = expense.expenseType,
            splitMode = expense.splitMode,
            paymentSource = expense.paymentSource,
            paidByMemberId = expense.paidByMemberId,
            source = expense.source,
            existingSplits = existingSplits
        )
    }

    fun dismissDraft() {
        _activeDraft.value = null
    }

    fun createCameraUri(): Uri = receiptStorage.createTempCameraUri()

    fun attachAndScanImage(uri: Uri, runOcr: Boolean = true) {
        viewModelScope.launch {
            val savedPath = receiptStorage.persistImageFromUri(uri) ?: return@launch
            val current = _activeDraft.value ?: PendingExpenseDraft()
            _activeDraft.value = current.copy(
                imagePath = savedPath,
                isScanningOcr = runOcr
            )
            if (runOcr) {
                val scan = ocrEngine.scanReceipt(savedPath)
                val parsed = UpiReceiptParser.parse(
                    sharedText = null,
                    ocrText = scan.fullText,
                    heroAmountCandidate = scan.heroAmountCandidate
                )
                val latest = _activeDraft.value ?: return@launch
                _activeDraft.value = latest.copy(
                    isScanningOcr = false,
                    parsed = mergeParsedWithExisting(latest.parsed, parsed)
                )
            }
        }
    }

    fun handleLaunchIntent(intent: Intent?) {
        if (intent == null) return

        val quickAddType = intent.getStringExtra(TripSplitQuickAddWidget.EXTRA_QUICK_ADD_TYPE)
        if (quickAddType != null) {
            intent.removeExtra(TripSplitQuickAddWidget.EXTRA_QUICK_ADD_TYPE)
            val targetType = if (quickAddType == TripSplitQuickAddWidget.TYPE_PERSONAL) {
                ExpenseType.PERSONAL
            } else {
                ExpenseType.COMMON
            }
            openNewManualExpense(targetType)
            return
        }

        if (intent.action != Intent.ACTION_SEND) return

        val sharedTextParts = listOfNotNull(
            intent.getStringExtra(Intent.EXTRA_SUBJECT),
            intent.getStringExtra(Intent.EXTRA_TEXT)
        ).map { it.trim() }.filter { it.isNotEmpty() }
        val sharedText = sharedTextParts.joinToString("\n").ifBlank { null }

        val imageUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }

        if (sharedText == null && imageUri == null) return

        intent.action = null

        viewModelScope.launch {
            val savedPath = imageUri?.let { receiptStorage.persistImageFromUri(it) }
            val immediateParse = UpiReceiptParser.parse(sharedText = sharedText, ocrText = null)

            // Ask immediately whether this shared screenshot/payment is Common or Personal
            _activeDraft.value = PendingExpenseDraft(
                parsed = immediateParse,
                imagePath = savedPath,
                isScanningOcr = savedPath != null,
                askPaymentTypeFirst = true,
                expenseType = ExpenseType.COMMON,
                splitMode = SplitMode.EQUAL,
                paymentSource = PaymentSource.ONLINE_POOL,
                source = ExpenseSource.SHARE
            )

            if (savedPath != null) {
                val scan = ocrEngine.scanReceipt(savedPath)
                val mergedParse = UpiReceiptParser.parse(
                    sharedText = sharedText,
                    ocrText = scan.fullText,
                    heroAmountCandidate = scan.heroAmountCandidate
                )
                val latest = _activeDraft.value ?: return@launch
                _activeDraft.value = latest.copy(
                    isScanningOcr = false,
                    parsed = mergedParse
                )
            }
        }
    }

    fun saveExpense(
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
        extraPoolAmountPaise: Long = 0L,
        extraPoolPayerIds: List<Long> = emptyList()
    ) {
        val summary = tripSummary.value ?: return
        val tripId = summary.trip.id
        val poolId = when (paymentSource) {
            PaymentSource.ONLINE_POOL -> summary.onlinePool?.pool?.id
            PaymentSource.CASH_POOL -> summary.cashPool?.pool?.id
            PaymentSource.DIRECT -> null
        }

        viewModelScope.launch {
            repository.saveExpense(
                existingExpenseId = existingExpenseId,
                tripId = tripId,
                expenseType = expenseType,
                splitMode = splitMode,
                amountPaise = amountPaise,
                title = title,
                merchant = merchant,
                upiRefId = upiRefId,
                paymentApp = paymentApp,
                category = category,
                paymentSource = paymentSource,
                paidFromPoolId = poolId,
                paidByMemberId = paidByMemberId,
                imagePath = imagePath,
                occurredAt = occurredAt,
                source = source,
                splits = splitsMap,
                lockedIds = lockedIds,
                extraPoolAmountPaise = extraPoolAmountPaise,
                extraPoolPayerIds = extraPoolPayerIds
            )
            val affectsCommon = existingExpenseId != null || expenseType == ExpenseType.COMMON || paymentSource != PaymentSource.DIRECT
            val affectsPersonal = existingExpenseId != null || expenseType == ExpenseType.PERSONAL
            invalidateTripCache(tripId, common = affectsCommon, personal = affectsPersonal, qrImages = affectsCommon)
            _activeDraft.value = null
            TripSplitQuickAddWidget.refreshAll(app)
        }
    }

    fun deleteExpense(expense: ExpenseModel) {
        viewModelScope.launch {
            repository.deleteExpense(expense)
            val affectsCommon = expense.expenseType == ExpenseType.COMMON || expense.paymentSource != PaymentSource.DIRECT
            val affectsPersonal = expense.expenseType == ExpenseType.PERSONAL
            invalidateTripCache(expense.tripId, common = affectsCommon, personal = affectsPersonal, qrImages = affectsCommon)
            TripSplitQuickAddWidget.refreshAll(app)
        }
    }

    fun updateMemberUpi(memberId: Long, upiId: String) {
        upiSaveJobs[memberId]?.cancel()
        upiSaveJobs[memberId] = viewModelScope.launch {
            delay(280L)
            repository.updateMemberUpi(memberId, upiId)
            _selectedTripId.value?.let { invalidateTripCache(it, common = true, personal = false, qrImages = true) }
        }
    }

    fun toggleTripEnded(isEnded: Boolean) {
        val tripId = _selectedTripId.value ?: return
        viewModelScope.launch {
            repository.setTripStatus(
                tripId,
                if (isEnded) TripStatus.SETTLED else TripStatus.ACTIVE
            )
            invalidateTripCache(tripId, common = true, personal = false, qrImages = true)
        }
    }

    fun markTransferPaid(transfer: SettlementTransfer) {
        val tripId = _selectedTripId.value ?: return
        viewModelScope.launch {
            repository.markTransferSettled(tripId, transfer)
            invalidateTripCache(tripId, common = true, personal = false, qrImages = true)
        }
    }

    fun undoSettledPayment(recordKey: String) {
        val tripId = _selectedTripId.value ?: return
        viewModelScope.launch {
            repository.undoSettledPayment(tripId, recordKey)
            invalidateTripCache(tripId, common = true, personal = false, qrImages = true)
        }
    }

    fun toggleTransferSettled(transferKey: String, settled: Boolean) {
        val tripId = _selectedTripId.value ?: return
        viewModelScope.launch {
            repository.setTransferSettled(tripId, transferKey, settled)
            invalidateTripCache(tripId, common = true, personal = false, qrImages = true)
        }
    }

    private fun invalidateTripCache(tripId: Long, common: Boolean, personal: Boolean, qrImages: Boolean) {
        TripReportExporter.clearTripExports(app, tripId, common = common, personal = personal, qrImages = qrImages)
    }

    private fun mergeParsedWithExisting(old: ParsedReceipt, fresh: ParsedReceipt): ParsedReceipt {
        return ParsedReceipt(
            amountPaise = old.amountPaise ?: fresh.amountPaise,
            occurredAtMillis = old.occurredAtMillis ?: fresh.occurredAtMillis,
            merchant = old.merchant.ifBlank { fresh.merchant },
            note = old.note.ifBlank { fresh.note },
            upiRefId = old.upiRefId.ifBlank { fresh.upiRefId },
            paymentApp = old.paymentApp.ifBlank { fresh.paymentApp },
            category = if (old.category != ExpenseCategory.MISC) old.category else fresh.category,
            suggestedTitle = old.suggestedTitle.ifBlank { fresh.suggestedTitle },
            rawText = fresh.rawText.ifBlank { old.rawText }
        )
    }
}
