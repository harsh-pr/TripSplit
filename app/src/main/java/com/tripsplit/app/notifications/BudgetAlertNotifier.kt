package com.tripsplit.app.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.tripsplit.app.MainActivity
import com.tripsplit.app.R
import com.tripsplit.app.domain.SplitCalculator
import com.tripsplit.app.domain.TripAccountingSummary
import com.tripsplit.app.domain.TripStatus

internal data class LowBalanceCandidate(
    val key: String,
    val label: String,
    val remainingPaise: Long,
    val shouldMonitor: Boolean
)

object BudgetAlertNotifier {

    const val LOW_BALANCE_THRESHOLD_PAISE = 50_000L // ₹500
    private const val CHANNEL_ID = "tripsplit_low_balance"
    private const val PREFS_NAME = "tripsplit_low_balance_alerts"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Low Balance & Pool Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when Total Budget, Online Pool, or Cash Pool drops below ₹500"
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun checkAndNotify(context: Context, summary: TripAccountingSummary) {
        if (summary.trip.status != TripStatus.ACTIVE) return
        val candidates = collectCandidates(summary)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val tripId = summary.trip.id
        val editor = prefs.edit()

        val triggered = evaluateLowBalanceAlerts(
            candidates = candidates,
            wasAlreadyAlerted = { key -> prefs.getBoolean("trip_${tripId}_$key", false) },
            setAlerted = { key, alerted -> editor.putBoolean("trip_${tripId}_$key", alerted) }
        )
        editor.apply()

        if (triggered.isEmpty()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        ensureChannel(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val (title, body) = formatAlertNotification(summary.trip.name, triggered)
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            tripId.toInt(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        manager.notify(("low_${tripId}_" + triggered.joinToString("_") { it.key }).hashCode(), notification)
    }

    fun clearTripAlerts(context: Context, tripId: Long) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove("trip_${tripId}_online_pool")
            .remove("trip_${tripId}_cash_pool")
            .remove("trip_${tripId}_total_budget")
            .apply()
    }

    internal fun collectCandidates(summary: TripAccountingSummary): List<LowBalanceCandidate> {
        val list = mutableListOf<LowBalanceCandidate>()
        summary.onlinePool?.let { online ->
            list.add(
                LowBalanceCandidate(
                    key = "online_pool",
                    label = "Online Pool",
                    remainingPaise = online.remainingPaise,
                    shouldMonitor = online.totalFundedPaise >= LOW_BALANCE_THRESHOLD_PAISE || online.totalSpentPaise > 0L
                )
            )
        }
        summary.cashPool?.let { cash ->
            list.add(
                LowBalanceCandidate(
                    key = "cash_pool",
                    label = "Cash Pool",
                    remainingPaise = cash.remainingPaise,
                    shouldMonitor = cash.totalFundedPaise >= LOW_BALANCE_THRESHOLD_PAISE || cash.totalSpentPaise > 0L
                )
            )
        }
        summary.mySummary?.let { my ->
            val budgetLeft = my.totalBudgetPaise - my.myTotalLoggedSpendPaise
            list.add(
                LowBalanceCandidate(
                    key = "total_budget",
                    label = "Your Total Budget",
                    remainingPaise = budgetLeft,
                    shouldMonitor = my.totalBudgetPaise > 0L && my.myTotalLoggedSpendPaise > 0L
                )
            )
        }
        return list
    }

    internal fun evaluateLowBalanceAlerts(
        candidates: List<LowBalanceCandidate>,
        wasAlreadyAlerted: (String) -> Boolean,
        setAlerted: (String, Boolean) -> Unit
    ): List<LowBalanceCandidate> {
        val newlyTriggered = mutableListOf<LowBalanceCandidate>()
        candidates.forEach { item ->
            if (!item.shouldMonitor) return@forEach
            if (item.remainingPaise < LOW_BALANCE_THRESHOLD_PAISE) {
                if (!wasAlreadyAlerted(item.key)) {
                    setAlerted(item.key, true)
                    newlyTriggered.add(item)
                }
            } else {
                setAlerted(item.key, false)
            }
        }
        return newlyTriggered
    }

    internal fun formatAlertNotification(
        tripName: String,
        triggered: List<LowBalanceCandidate>
    ): Pair<String, String> {
        return if (triggered.size == 1) {
            val item = triggered.first()
            val leftText = "${SplitCalculator.formatPaise(item.remainingPaise)} left"
            val title = if (item.remainingPaise > 0L) {
                "${item.label} under ₹500 ($leftText)"
            } else {
                "${item.label} depleted ($leftText)"
            }
            val body = "$tripName: Be careful and top up before your next big payment."
            title to body
        } else {
            val summary = triggered.joinToString(", ") {
                "${it.label} (${SplitCalculator.formatPaise(it.remainingPaise)} left)"
            }
            val title = "Low Balance Alert · $tripName"
            val body = "$summary went under ₹500. Be careful and top up before your next big payment."
            title to body
        }
    }
}
