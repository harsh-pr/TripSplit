package com.tripsplit.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tripsplit.app.domain.ExpenseType
import com.tripsplit.app.ui.TripViewModel
import com.tripsplit.app.ui.screens.AddExpenseSheet
import com.tripsplit.app.ui.screens.DashboardScreen
import com.tripsplit.app.ui.screens.HomeScreen
import com.tripsplit.app.ui.screens.PersonalExpensesScreen
import com.tripsplit.app.ui.screens.SettleScreen
import com.tripsplit.app.ui.screens.TripSetupScreen
import com.tripsplit.app.ui.theme.AmoledColors
import com.tripsplit.app.ui.theme.TripSplitTheme

private enum class AppRoute {
    HOME,
    SETUP,
    TRIP_WORKSPACE,
    ADD_EXPENSE
}

private enum class TripTab(val label: String, val icon: ImageVector) {
    COMMON("Common", Icons.Rounded.Groups),
    PERSONAL("Personal", Icons.Rounded.Person),
    SETTLE("Summary", Icons.Rounded.SwapHoriz)
}

class MainActivity : ComponentActivity() {

    private val viewModel: TripViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.BLACK),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.BLACK)
        )

        viewModel.handleLaunchIntent(intent)

        setContent {
            TripSplitTheme {
                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { }
                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                val allTrips by viewModel.allTrips.collectAsStateWithLifecycle()
                val allTripOverviews by viewModel.allTripOverviews.collectAsStateWithLifecycle()
                val selectedTripId by viewModel.selectedTripId.collectAsStateWithLifecycle()
                val summary by viewModel.tripSummary.collectAsStateWithLifecycle()
                val expenses by viewModel.expenses.collectAsStateWithLifecycle()
                val splits by viewModel.splits.collectAsStateWithLifecycle()
                val topUps by viewModel.topUps.collectAsStateWithLifecycle()
                val personalAdjustments by viewModel.personalAdjustments.collectAsStateWithLifecycle()
                val settledMap by viewModel.settledMap.collectAsStateWithLifecycle()
                val activeDraft by viewModel.activeDraft.collectAsStateWithLifecycle()

                var isInsideTrip by remember { mutableStateOf(false) }
                var showCreateTrip by remember { mutableStateOf(false) }
                var activeTab by remember { mutableStateOf(TripTab.COMMON) }

                val route = when {
                    showCreateTrip -> AppRoute.SETUP
                    activeDraft != null && summary != null -> AppRoute.ADD_EXPENSE
                    isInsideTrip && summary != null -> AppRoute.TRIP_WORKSPACE
                    else -> AppRoute.HOME
                }

                BackHandler(enabled = route != AppRoute.HOME) {
                    when (route) {
                        AppRoute.ADD_EXPENSE -> viewModel.dismissDraft()
                        AppRoute.SETUP -> showCreateTrip = false
                        AppRoute.TRIP_WORKSPACE -> {
                            if (activeTab != TripTab.COMMON) {
                                activeTab = TripTab.COMMON
                            } else {
                                isInsideTrip = false
                            }
                        }
                        AppRoute.HOME -> Unit
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(AmoledColors.Black)
                        .systemBarsPadding()
                ) {
                    AnimatedContent(
                        targetState = route,
                        transitionSpec = {
                            (fadeIn(tween(220)) + slideInVertically(tween(240)) { it / 20 }) togetherWith
                                (fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 26 })
                        },
                        label = "rootNavigation"
                    ) { currentRoute ->
                        when (currentRoute) {
                            AppRoute.HOME -> {
                                HomeScreen(
                                    tripOverviews = allTripOverviews,
                                    activeTripId = selectedTripId,
                                    onOpenTrip = { tripId ->
                                        viewModel.selectTrip(tripId)
                                        activeTab = TripTab.COMMON
                                        isInsideTrip = true
                                    },
                                    onQuickAddExpense = { tripId, expType ->
                                        viewModel.selectTrip(tripId)
                                        isInsideTrip = true
                                        activeTab = if (expType == ExpenseType.PERSONAL) TripTab.PERSONAL else TripTab.COMMON
                                        viewModel.openNewManualExpense(expType)
                                    },
                                    onCreateTrip = { showCreateTrip = true },
                                    onDeleteTrip = { tripId ->
                                        viewModel.deleteTrip(tripId)
                                        if (selectedTripId == tripId) {
                                            isInsideTrip = false
                                        }
                                    }
                                )
                            }

                            AppRoute.SETUP -> {
                                TripSetupScreen(
                                    isFirstTrip = allTrips.isEmpty(),
                                    onClose = { showCreateTrip = false },
                                    onCreateTrip = { name, budget, online, cash, members, onlineIdx, cashIdx ->
                                        viewModel.createTrip(name, budget, online, cash, members, onlineIdx, cashIdx)
                                        showCreateTrip = false
                                        activeTab = TripTab.COMMON
                                        isInsideTrip = true
                                    }
                                )
                            }

                            AppRoute.ADD_EXPENSE -> {
                                val draft = activeDraft
                                val activeSummary = summary
                                if (draft != null && activeSummary != null) {
                                    AddExpenseSheet(
                                        draft = draft,
                                        members = activeSummary.members,
                                        onlinePoolSummary = activeSummary.onlinePool,
                                        cashPoolSummary = activeSummary.cashPool,
                                        createCameraUri = viewModel::createCameraUri,
                                        onAttachImage = { uri -> viewModel.attachAndScanImage(uri) },
                                        onDismiss = viewModel::dismissDraft,
                                        onDeleteExisting = draft.existingExpenseId?.let { expId ->
                                            {
                                                expenses.firstOrNull { it.id == expId }?.let {
                                                    viewModel.deleteExpense(it)
                                                }
                                                viewModel.dismissDraft()
                                            }
                                        },
                                        onSave = { existingId, type, splitMode, amount, title, merchant, utr, appName, cat, src, paidBy, img, occurred, expSrc, splitMap, locked, extraAmount, extraPayers ->
                                            viewModel.saveExpense(
                                                existingId, type, splitMode, amount, title, merchant,
                                                utr, appName, cat, src, paidBy, img, occurred, expSrc, splitMap, locked,
                                                extraAmount, extraPayers
                                            )
                                            isInsideTrip = true
                                            activeTab = if (type == ExpenseType.PERSONAL) TripTab.PERSONAL else TripTab.COMMON
                                        }
                                    )
                                }
                            }

                            AppRoute.TRIP_WORKSPACE -> {
                                val activeSummary = summary
                                if (activeSummary != null) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        AnimatedContent(
                                            targetState = activeTab,
                                            transitionSpec = {
                                                fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                                            },
                                            label = "tripTabContent",
                                            modifier = Modifier.fillMaxSize()
                                        ) { tab ->
                                            when (tab) {
                                                TripTab.COMMON -> {
                                                    DashboardScreen(
                                                        summary = activeSummary,
                                                        expenses = expenses,
                                                        splits = splits,
                                                        topUps = topUps,
                                                        onBackToHome = { isInsideTrip = false },
                                                        onEditExpense = viewModel::openEditExpense,
                                                        onAddTopUp = viewModel::addTopUp,
                                                        onDeleteTopUp = viewModel::deleteTopUp
                                                    )
                                                }

                                                TripTab.PERSONAL -> {
                                                    PersonalExpensesScreen(
                                                        summary = activeSummary,
                                                        expenses = expenses,
                                                        personalAdjustments = personalAdjustments,
                                                        onBackToHome = { isInsideTrip = false },
                                                        onEditExpense = viewModel::openEditExpense,
                                                        onAddPersonalAdjustment = viewModel::addPersonalAdjustment,
                                                        onDeletePersonalAdjustment = viewModel::deletePersonalAdjustment
                                                    )
                                                }

                                                TripTab.SETTLE -> {
                                                    SettleScreen(
                                                        summary = activeSummary,
                                                        expenses = expenses,
                                                        splits = splits,
                                                        topUps = topUps,
                                                        personalAdjustments = personalAdjustments,
                                                        settledMap = settledMap,
                                                        onBack = { activeTab = TripTab.COMMON },
                                                        onUpdateMemberUpi = viewModel::updateMemberUpi,
                                                        onToggleTripEnded = viewModel::toggleTripEnded,
                                                        onMarkTransferPaid = viewModel::markTransferPaid,
                                                        onUndoSettledPayment = viewModel::undoSettledPayment
                                                    )
                                                }
                                            }
                                        }

                                        // Subtle bottom fade scrim so scrolling content dissolves cleanly under floating capsule
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(100.dp)
                                                .align(Alignment.BottomCenter)
                                                .background(
                                                    Brush.verticalGradient(
                                                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.92f))
                                                    )
                                                )
                                        )

                                        FloatingCapsuleBottomNav(
                                            selectedTab = activeTab,
                                            showAddButton = activeTab != TripTab.SETTLE,
                                            onSelectTab = { activeTab = it },
                                            onAddClick = {
                                                val defaultType = if (activeTab == TripTab.PERSONAL) {
                                                    ExpenseType.PERSONAL
                                                } else {
                                                    ExpenseType.COMMON
                                                }
                                                viewModel.openNewManualExpense(defaultType)
                                            },
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .padding(horizontal = 16.dp, vertical = 14.dp)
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleLaunchIntent(intent)
    }
}

@Composable
private fun FloatingCapsuleBottomNav(
    selectedTab: TripTab,
    showAddButton: Boolean,
    onSelectTab: (TripTab) -> Unit,
    onAddClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedIndex = TripTab.entries.indexOf(selectedTab).coerceAtLeast(0)
    var addPressed by remember { mutableStateOf(false) }
    val addScale by animateFloatAsState(
        targetValue = if (addPressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "addScale"
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Floating capsule (expands smoothly across bottom when '+' is hidden on Summary tab)
        Surface(
            modifier = Modifier
                .weight(1f)
                .height(64.dp),
            shape = RoundedCornerShape(999.dp),
            color = AmoledColors.CapsuleSurface.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, AmoledColors.BorderStrong)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(5.dp)
            ) {
                val tabWidth = maxWidth / TripTab.entries.size
                val indicatorOffset by animateDpAsState(
                    targetValue = tabWidth * selectedIndex,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "capsulePillOffset"
                )

                // Active sliding pill
                Box(
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(tabWidth)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(999.dp))
                        .background(AmoledColors.CapsulePill)
                )

                Row(modifier = Modifier.fillMaxSize()) {
                    TripTab.entries.forEach { tab ->
                        val selected = tab == selectedTab
                        val contentColor by animateColorAsState(
                            targetValue = if (selected) AmoledColors.TextPrimary else AmoledColors.TextSecondary,
                            animationSpec = tween(160),
                            label = "capsuleColor"
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { onSelectTab(tab) }
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = contentColor,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = tab.label,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = contentColor
                            )
                        }
                    }
                }
            }
        }

        // Detached circular '+' button shown only on Common & Personal tabs
        AnimatedVisibility(
            visible = showAddButton,
            enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.7f),
            exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.7f)
        ) {
            Surface(
                modifier = Modifier
                    .size(64.dp)
                    .scale(addScale)
                    .pointerInput(onAddClick) {
                        detectTapGestures(
                            onPress = {
                                addPressed = true
                                val released = tryAwaitRelease()
                                addPressed = false
                                if (released) onAddClick()
                            }
                        )
                    },
                shape = CircleShape,
                color = AmoledColors.CapsuleSurface.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, AmoledColors.BorderStrong)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Add Expense",
                        tint = AmoledColors.TextPrimary,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}
