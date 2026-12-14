package com.tripsplit.app.domain

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

sealed class SplitCalculationResult {
    data class Success(val splits: Map<Long, Long>, val lockedIds: Set<Long>) : SplitCalculationResult()
    data class Error(val message: String) : SplitCalculationResult()
}

object SplitCalculator {

    /**
     * Splits [totalPaise] equally among [participantIds], distributing any leftover 1-paise
     * remainder deterministically to the first participants so the sum matches [totalPaise] exactly.
     */
    fun calculateEqualSplits(totalPaise: Long, participantIds: List<Long>): Map<Long, Long> {
        require(totalPaise >= 0L) { "Total amount cannot be negative" }
        require(participantIds.isNotEmpty()) { "Select at least one person" }

        val uniqueIds = participantIds.distinct()
        val count = uniqueIds.size.toLong()
        val base = totalPaise / count
        val remainder = (totalPaise % count).toInt()

        val result = linkedMapOf<Long, Long>()
        uniqueIds.forEachIndexed { index, id ->
            result[id] = base + if (index < remainder) 1L else 0L
        }
        return result
    }

    /**
     * Supports both full custom amounts and "pin one or more members, auto-split remaining equally".
     */
    fun calculateCustomSplits(totalPaise: Long, entries: List<CustomSplitEntry>): SplitCalculationResult {
        if (totalPaise < 0L) {
            return SplitCalculationResult.Error("Amount cannot be negative")
        }
        val included = entries.filter { it.included }
        if (included.isEmpty()) {
            return SplitCalculationResult.Error("Select at least one person")
        }

        val lockedEntries = included.filter { it.lockedAmountPaise != null }
        val unlockedEntries = included.filter { it.lockedAmountPaise == null }

        for (entry in lockedEntries) {
            if ((entry.lockedAmountPaise ?: 0L) < 0L) {
                return SplitCalculationResult.Error("Individual share cannot be negative")
            }
        }

        val lockedSum = lockedEntries.sumOf { it.lockedAmountPaise ?: 0L }
        if (lockedSum > totalPaise) {
            return SplitCalculationResult.Error(
                "Pinned amounts exceed total by ${formatPaise(lockedSum - totalPaise)}"
            )
        }

        val remaining = totalPaise - lockedSum
        if (unlockedEntries.isEmpty() && remaining != 0L) {
            return SplitCalculationResult.Error(
                "Remaining ${formatPaise(remaining)} must be assigned or unlock a person"
            )
        }

        val result = linkedMapOf<Long, Long>()
        lockedEntries.forEach { result[it.memberId] = it.lockedAmountPaise ?: 0L }

        if (unlockedEntries.isNotEmpty()) {
            val autoSplits = calculateEqualSplits(remaining, unlockedEntries.map { it.memberId })
            autoSplits.forEach { (id, share) -> result[id] = share }
        }

        return SplitCalculationResult.Success(
            splits = result,
            lockedIds = lockedEntries.map { it.memberId }.toSet()
        )
    }

    fun rupeesToPaise(rupeesText: String): Long? {
        val cleaned = rupeesText.replace(",", "").trim()
        if (cleaned.isEmpty()) return null
        val value = cleaned.toDoubleOrNull() ?: return null
        if (value < 0) return null
        return Math.round(value * 100.0)
    }

    fun paiseToEditableRupees(paise: Long): String {
        val absPaise = abs(paise)
        val rupees = absPaise / 100L
        val rem = absPaise % 100L
        return if (rem == 0L) rupees.toString() else String.format(Locale.US, "%d.%02d", rupees, rem)
    }

    /**
     * Formats paise into Indian Rupee format (e.g., ₹10,000 or ₹266.67).
     */
    fun formatPaise(paise: Long, includeSign: Boolean = false): String {
        val sign = when {
            paise < 0L -> "-"
            includeSign && paise > 0L -> "+"
            else -> ""
        }
        val absPaise = abs(paise)
        val whole = absPaise / 100L
        val fraction = (absPaise % 100L).toInt()
        val formattedWhole = formatIndianNumber(whole)
        return if (fraction == 0) {
            "${sign}₹$formattedWhole"
        } else {
            val dec = DecimalFormat("00", DecimalFormatSymbols(Locale.US)).format(fraction)
            "${sign}₹$formattedWhole.$dec"
        }
    }

    private fun formatIndianNumber(number: Long): String {
        val str = number.toString()
        if (str.length <= 3) return str
        val lastThree = str.takeLast(3)
        val rest = str.dropLast(3)
        val grouped = rest.reversed().chunked(2).joinToString(",").reversed()
        return "$grouped,$lastThree"
    }
}
