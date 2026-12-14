package com.tripsplit.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.tripsplit.app.MainActivity
import com.tripsplit.app.R
import com.tripsplit.app.data.AppDatabase
import com.tripsplit.app.data.toModel
import com.tripsplit.app.domain.SplitCalculator
import com.tripsplit.app.domain.TripAccountingEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

class TripSplitQuickAddWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val (tripName, balancesLine) = loadWidgetSummary(context)
                for (widgetId in appWidgetIds) {
                    updateSingleWidget(context, appWidgetManager, widgetId, tripName, balancesLine)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun loadWidgetSummary(context: Context): Pair<String, String> {
        val db = AppDatabase.getInstance(context)
        val dao = db.tripDao()
        val prefs = context.getSharedPreferences("tripsplit_prefs", Context.MODE_PRIVATE)
        val trips = dao.observeAllTrips().firstOrNull().orEmpty()
        if (trips.isEmpty()) {
            return "TripSplit" to "Create a trip to start tracking"
        }

        val savedId = prefs.getLong("active_trip_id", -1L)
        val activeTrip = trips.firstOrNull { it.id == savedId } ?: trips.first()
        val tripId = activeTrip.id

        val members = dao.observeMembers(tripId).firstOrNull().orEmpty().map { it.toModel() }
        val pools = dao.observePools(tripId).firstOrNull().orEmpty().map { it.toModel() }
        val topUps = dao.observeTopUps(tripId).firstOrNull().orEmpty().map { it.toModel() }
        val expenses = dao.observeExpenses(tripId).firstOrNull().orEmpty().map { it.toModel() }
        val splits = dao.observeSplitsForTrip(tripId).firstOrNull().orEmpty().map { it.toModel() }
        val adjustments = dao.observePersonalAdjustments(tripId).firstOrNull().orEmpty().map { it.toModel() }

        val summary = TripAccountingEngine.computeTripSummary(
            trip = activeTrip.toModel(),
            members = members,
            pools = pools,
            topUps = topUps,
            expenses = expenses,
            splits = splits,
            personalAdjustments = adjustments
        )

        val onlineLeft = SplitCalculator.formatPaise(summary.onlinePool?.remainingPaise ?: 0L)
        val cashLeft = SplitCalculator.formatPaise(summary.cashPool?.remainingPaise ?: 0L)
        val personalLeft = SplitCalculator.formatPaise(summary.mySummary?.myPersonalBudgetRemainingPaise ?: 0L)

        return activeTrip.name to "Online $onlineLeft · Cash $cashLeft · My $personalLeft"
    }

    companion object {
        const val EXTRA_QUICK_ADD_TYPE = "extra_quick_add_type"
        const val TYPE_COMMON = "COMMON"
        const val TYPE_PERSONAL = "PERSONAL"

        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, TripSplitQuickAddWidget::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return
            val intent = Intent(context, TripSplitQuickAddWidget::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            }
            context.sendBroadcast(intent)
        }

        private fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            widgetId: Int,
            tripName: String,
            balancesLine: String
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_quick_add)
            views.setTextViewText(R.id.widget_trip_name, tripName)
            views.setTextViewText(R.id.widget_balances, balancesLine)

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            views.setOnClickPendingIntent(
                R.id.widget_header,
                PendingIntent.getActivity(
                    context,
                    100,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

            val commonIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_QUICK_ADD_TYPE, TYPE_COMMON)
            }
            views.setOnClickPendingIntent(
                R.id.widget_btn_common,
                PendingIntent.getActivity(
                    context,
                    101,
                    commonIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

            val personalIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_QUICK_ADD_TYPE, TYPE_PERSONAL)
            }
            views.setOnClickPendingIntent(
                R.id.widget_btn_personal,
                PendingIntent.getActivity(
                    context,
                    102,
                    personalIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )

            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }
}
