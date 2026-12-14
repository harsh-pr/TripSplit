package com.tripsplit.app.ocr

import com.tripsplit.app.domain.ExpenseCategory
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

data class ParsedReceipt(
    val amountPaise: Long? = null,
    val occurredAtMillis: Long? = null,
    val merchant: String = "",
    val note: String = "",
    val upiRefId: String = "",
    val paymentApp: String = "",
    val category: ExpenseCategory = ExpenseCategory.MISC,
    val suggestedTitle: String = "",
    val rawText: String = ""
)

/**
 * Pure Kotlin offline parser that merges attached Share Intent text ([sharedText]),
 * ML Kit OCR text ([ocrText]), and ML Kit's largest-font numeric line ([heroAmountCandidate])
 * for GPay, Paytm, BHIM, Amazon Pay, PhonePe, and printed bills.
 */
object UpiReceiptParser {

    private val currencyAmountRegex = Regex(
        """(?i)(?:₹|rs\.?|inr)\s*([0-9]{1,3}(?:,[0-9]{2,3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)"""
    )

    // ML Kit often reads ₹ as '?', 'F', 'R', 't', '=', '*', '•', or '2 ' (with space)
    private val mlKitSymbolFallbackRegex = Regex(
        """(?m)^(?:[?FtR=*•·]|2\s)\s*([0-9]{1,3}(?:,[0-9]{2,3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)$"""
    )

    private val standaloneNumericLineRegex = Regex(
        """^\s*([1-9][0-9]{0,2}(?:,[0-9]{2,3})*(?:\.[0-9]{1,2})?|[1-9][0-9]{0,5}(?:\.[0-9]{1,2})?)\s*$"""
    )

    private val billTotalRegex = Regex(
        """(?i)\b(?:grand\s*total|total\s*payable|net\s*amount|amount\s*paid|you\s*paid|paid\s*amount|total\s*amount|bill\s*total|total)\s*[:\-]?\s*(?:₹|rs\.?|inr)?\s*([0-9]{1,3}(?:,[0-9]{2,3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)"""
    )

    private val utrRegex = Regex(
        """(?i)(?:upi\s*(?:transaction|txn|ref(?:erence)?)\s*(?:id|no\.?)?|utr|ref(?:erence)?\s*(?:id|no\.?))\s*[:#\-]?\s*([A-Z0-9]{10,22})"""
    )

    private val standalone12DigitUtrRegex = Regex("""\b([3-9][0-9]{11})\b""")

    private val partyLineRegex = Regex(
        """(?i)^(?:paid\s+to|payment\s+to|sent\s+to|money\s+sent\s+to|received\s+from|paid\s+by|banking\s+name|payee|payer|to|from)\s*[:\-]\s*(.+)$"""
    )

    private val inlinePaidToRegex = Regex(
        """(?i)^(?:paid\s+to|payment\s+to|sent\s+to|money\s+sent\s+to|received\s+from|paid\s+by)\s+(.+)$"""
    )

    private val lineStartToFromRegex = Regex(
        """(?i)^(?:to|from)\s+(.+)$"""
    )

    private val explicitNoteRegex = Regex(
        """(?i)^(?:note|notes|remark|remarks|transaction\s*remarks?|txn\s*remarks?|message|msg|comment|comments|description|desc|payment\s*note|added\s*note|purpose|narration|reason|paid\s*for|for)\s*(?:[:\-]\s*|\s{2,}|\s+)(.+)$"""
    )

    private val noteHeaders = setOf(
        "note", "notes", "remark", "remarks", "transaction remark", "transaction remarks",
        "txn remark", "txn remarks", "message", "msg", "comment", "comments",
        "description", "desc", "payment note", "added note", "purpose", "narration",
        "reason", "paid for"
    )

    private val dateTimePatterns = listOf(
        "d MMM yyyy, h:mm a",
        "d MMM yyyy h:mm a",
        "d MMM yyyy, hh:mm a",
        "dd MMM yyyy, HH:mm",
        "dd MMM yyyy HH:mm",
        "d MMM, h:mm a",
        "d MMM h:mm a",
        "dd/MM/yyyy, HH:mm",
        "dd/MM/yyyy HH:mm",
        "dd/MM/yyyy h:mm a",
        "dd-MM-yyyy HH:mm",
        "dd-MM-yyyy h:mm a",
        "d MMM yyyy",
        "dd/MM/yyyy",
        "dd-MM-yyyy"
    )

    private val dateCandidateRegex = Regex(
        """(?i)(\d{1,2}\s+(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*(?:\s+\d{4})?(?:[,\s]+\d{1,2}:\d{2}(?:\s*[ap]m)?)?|\d{1,2}[/-]\d{1,2}[/-]\d{2,4}(?:[,\s]+\d{1,2}:\d{2}(?:\s*[ap]m)?)?)"""
    )

    private val noisePhrases = setOf(
        "completed", "paid", "paid successfully", "payment successful", "transaction successful",
        "money sent", "pay again", "split with friends", "split expense", "share receipt",
        "view details", "done", "verified", "upi", "google pay", "gpay", "paytm", "bhim",
        "amazon pay", "phonepe", "powered by upi", "debited from", "paid from", "banking name",
        "having issues?", "check balance", "view history", "repeat", "send again", "split",
        "pay", "home", "back", "receipt", "transaction details", "upi lite", "fastag"
    )

    private val bankOrDetailStopKeywords = listOf(
        "upi transaction id", "google transaction id", "transaction id", "upi ref",
        "utr", "pay again", "split with", "split expense", "state bank", "hdfc",
        "icici", "axis bank", "kotak", "punjab national", "bank of baroda", "canara",
        "union bank", "indusind", "yes bank", "idfc", "airtel payments", "paytm payments",
        "debited from", "credited to", "having issues", "powered by", "paid from"
    )

    fun parse(
        sharedText: String?,
        ocrText: String?,
        heroAmountCandidate: String? = null
    ): ParsedReceipt {
        val cleanShared = sharedText?.trim().orEmpty()
        val cleanOcr = stripStatusBarLines(ocrText?.trim().orEmpty())
        val combined = listOf(cleanShared, cleanOcr).filter { it.isNotEmpty() }.joinToString("\n")

        if (combined.isBlank() && heroAmountCandidate.isNullOrBlank()) {
            return ParsedReceipt()
        }

        val paymentApp = detectPaymentApp(combined)

        // Priority: sharedText explicit -> OCR explicit -> OCR hero bounding-box -> contextual standalone line
        val amountPaise = extractAmountPaise(cleanShared)
            ?: extractAmountPaise(cleanOcr)
            ?: heroAmountCandidate?.let { parseNumberToPaise(it) }?.takeIf { isReasonableAmount(it) }
            ?: extractContextualStandaloneAmount(cleanOcr)
            ?: extractAmountPaise(combined)

        val merchant = extractMerchant(cleanShared, paymentApp)
            .ifEmpty { extractMerchant(cleanOcr, paymentApp) }

        val note = extractNote(cleanShared, merchant, paymentApp, amountPaise)
            .ifEmpty { extractNote(cleanOcr, merchant, paymentApp, amountPaise) }

        val upiRefId = extractUpiRef(combined)
        val occurredAtMillis = extractTimestamp(cleanShared) ?: extractTimestamp(cleanOcr)
        val category = inferCategoryWithPriority(note = note, merchant = merchant, rawText = combined)
        val suggestedTitle = buildTitle(note, merchant, paymentApp, category)

        return ParsedReceipt(
            amountPaise = amountPaise,
            occurredAtMillis = occurredAtMillis,
            merchant = merchant,
            note = note,
            upiRefId = upiRefId,
            paymentApp = paymentApp,
            category = category,
            suggestedTitle = suggestedTitle,
            rawText = combined
        )
    }

    private fun stripStatusBarLines(text: String): String {
        if (text.isBlank()) return ""
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val timeOnlyRegex = Regex("""^\d{1,2}:\d{2}(?:\s*[ap]m)?$""", RegexOption.IGNORE_CASE)
        val batteryOrSignalRegex = Regex("""^(?:5G|4G|VoLTE|LTE|WiFi|\d{1,3}%?)$""", RegexOption.IGNORE_CASE)

        var startIdx = 0
        while (startIdx < lines.size && startIdx < 3) {
            val l = lines[startIdx]
            if (timeOnlyRegex.matches(l) || batteryOrSignalRegex.matches(l)) {
                startIdx++
            } else {
                break
            }
        }
        return lines.drop(startIdx).joinToString("\n")
    }

    internal fun detectPaymentApp(text: String): String {
        val lower = text.lowercase(Locale.ROOT)
        return when {
            "google pay" in lower || "gpay" in lower || "google transaction id" in lower ||
                "@okicici" in lower || "@oksbi" in lower || "@okhdfcbank" in lower || "@okaxis" in lower -> "GPay"
            "paytm" in lower -> "Paytm"
            "amazon pay" in lower || "@apl" in lower -> "Amazon Pay"
            "bhim" in lower || "@upi" in lower -> "BHIM"
            "phonepe" in lower || "@ybl" in lower || "@ibl" in lower || "@axl" in lower -> "PhonePe"
            else -> ""
        }
    }

    internal fun extractAmountPaise(text: String): Long? {
        if (text.isBlank()) return null

        billTotalRegex.findAll(text).forEach { match ->
            val paise = parseNumberToPaise(match.groupValues[1])
            if (isReasonableAmount(paise)) return paise
        }

        val currencyMatches = currencyAmountRegex.findAll(text)
            .mapNotNull { parseNumberToPaise(it.groupValues[1]) }
            .filter { isReasonableAmount(it) }
            .toList()
        if (currencyMatches.isNotEmpty()) {
            return currencyMatches.first()
        }

        mlKitSymbolFallbackRegex.findAll(text).forEach { match ->
            val paise = parseNumberToPaise(match.groupValues[1])
            if (isReasonableAmount(paise)) return paise
        }

        return null
    }

    internal fun extractContextualStandaloneAmount(text: String): Long? {
        if (text.isBlank()) return null
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val contextKeywords = listOf(
            "paid", "completed", "successful", "sent", "to ", "from ", "pay again", "upi", "amount"
        )

        val candidates = mutableListOf<Pair<Long, Int>>()
        lines.forEachIndexed { index, line ->
            val match = standaloneNumericLineRegex.matchEntire(line) ?: return@forEachIndexed
            val numStr = match.groupValues[1].replace(",", "")
            val paise = parseNumberToPaise(numStr) ?: return@forEachIndexed
            if (!isReasonableAmount(paise)) return@forEachIndexed

            val asInt = numStr.toDoubleOrNull()?.toInt()
            val window = lines.subList((index - 2).coerceAtLeast(0), (index + 3).coerceAtMost(lines.size))
                .joinToString(" ")
                .lowercase(Locale.ROOT)
            val hasContext = contextKeywords.any { it in window }
            if (asInt != null && asInt in 2020..2035 && !hasContext) return@forEachIndexed

            val score = (if (hasContext) 10 else 0) + (if ('.' in numStr) 3 else 0) + (if (index < 6) 2 else 0)
            candidates.add(paise to score)
        }
        return candidates.maxByOrNull { it.second }?.first
    }

    /**
     * Extracts Payee/Payer name and safely merges wrapped 2-line (or 3-line) names
     * such as:
     *   To Zomato Media
     *   Private Limited
     */
    internal fun extractMerchant(text: String, paymentApp: String): String {
        if (text.isBlank()) return ""
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }

        // Handle shared sentences like "Paid ₹450 to Zostel Rishikesh for Stay advance via Google Pay"
        val sharedSentenceRegex = Regex(
            """(?i)\b(?:paid|sent)\s+(?:₹|rs\.?|inr)?\s*[0-9,]+(?:\.[0-9]{1,2})?\s+to\s+([A-Za-z0-9 &.'_-]{2,60}?)(?:\s+for\b|\s+(?:via|on|using)\s+(?:google\s+pay|gpay|paytm|bhim|amazon\s+pay|phonepe)|$)"""
        )
        sharedSentenceRegex.find(text)?.let { match ->
            val candidate = sanitizeParty(match.groupValues[1])
            if (candidate.isNotEmpty() && !isNoiseParty(candidate, paymentApp)) return candidate
        }

        // Line-by-line scan supporting multi-line continuation
        for (i in lines.indices) {
            val line = lines[i]
            val lineLower = line.lowercase(Locale.ROOT).trimEnd(':', '-')

            // Case 1: Header-only line ("Paid to", "Banking name", "To:", "From:")
            if (lineLower in setOf("paid to", "to", "from", "payment to", "money sent to", "banking name", "paid by", "received from", "payee")) {
                val merged = collectContinuationName(lines, startIndex = i + 1, initialPart = "", paymentApp = paymentApp)
                if (merged.isNotEmpty()) return merged
            }

            // Case 2: "Paid to <Name>", "Banking name: <Name>", "To: <Name>"
            val directMatch = partyLineRegex.matchEntire(line)
                ?: inlinePaidToRegex.matchEntire(line)
                ?: lineStartToFromRegex.matchEntire(line)

            if (directMatch != null) {
                val firstPart = sanitizeParty(directMatch.groupValues[1])
                if (firstPart.isNotEmpty() && !isNoiseParty(firstPart, paymentApp)) {
                    val merged = collectContinuationName(
                        lines = lines,
                        startIndex = i + 1,
                        initialPart = firstPart,
                        paymentApp = paymentApp
                    )
                    if (merged.isNotEmpty()) return merged
                }
            }
        }

        return ""
    }

    private fun collectContinuationName(
        lines: List<String>,
        startIndex: Int,
        initialPart: String,
        paymentApp: String
    ): String {
        val parts = mutableListOf<String>()
        if (initialPart.isNotBlank()) parts.add(initialPart)

        var idx = startIndex
        val maxExtraLines = if (initialPart.isBlank()) 3 else 2
        var consumed = 0

        while (idx < lines.size && consumed < maxExtraLines) {
            val candidateRaw = lines[idx]
            if (!isValidPartyContinuation(candidateRaw, paymentApp)) break
            val cleaned = sanitizeParty(candidateRaw)
            if (cleaned.isEmpty() || isNoiseParty(cleaned, paymentApp)) break
            parts.add(cleaned)
            idx++
            consumed++
        }

        return parts.joinToString(" ").trim().take(80)
    }

    private fun isValidPartyContinuation(line: String, paymentApp: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.length > 48) return false
        val lower = trimmed.lowercase(Locale.ROOT)
        if (lower in noisePhrases) return false
        if (paymentApp.isNotBlank() && lower == paymentApp.lowercase(Locale.ROOT)) return false
        if (bankOrDetailStopKeywords.any { it in lower }) return false
        if (explicitNoteRegex.matches(trimmed)) return false
        if (lower.trimEnd(':', '-') in noteHeaders) return false
        if (partyLineRegex.matches(trimmed) || inlinePaidToRegex.matches(trimmed) || lineStartToFromRegex.matches(trimmed)) return false
        if (currencyAmountRegex.containsMatchIn(trimmed) || standaloneNumericLineRegex.matches(trimmed) || mlKitSymbolFallbackRegex.matches(trimmed)) return false
        if (dateCandidateRegex.containsMatchIn(trimmed)) return false
        if (trimmed.contains('@')) return false // UPI ID
        if (trimmed.startsWith("+91") || trimmed.count { it.isDigit() } >= 6) return false
        return true
    }

    internal fun extractNote(
        text: String,
        merchant: String,
        paymentApp: String,
        parsedAmountPaise: Long? = null
    ): String {
        if (text.isBlank()) return ""
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }

        // 1. Explicit label on same line ("Note: Auto to station", "Remarks: Maggi & chai", "Transaction Remarks  Food")
        for (line in lines) {
            explicitNoteRegex.matchEntire(line)?.let { match ->
                val cleaned = sanitizeNote(match.groupValues[1], merchant, paymentApp)
                if (cleaned.isNotEmpty()) return cleaned
            }
        }

        // 2. Label on one line, remark text on the next line ("Remarks\nAuto fare")
        for (i in 0 until lines.lastIndex) {
            val header = lines[i].lowercase(Locale.ROOT).trimEnd(':', '-')
            if (header in noteHeaders) {
                val cleaned = sanitizeNote(lines[i + 1], merchant, paymentApp)
                if (cleaned.isNotEmpty()) return cleaned
            }
        }

        // 3. Shared sentence with "for <note>" (e.g., "Paid ₹450 to Ramesh for Maggi and chai")
        val sharedForRegex = Regex(
            """(?i)\bfor\s+([A-Za-z0-9 &,'._-]{2,60}?)(?:\s+(?:via|on|using)\s+(?:google\s+pay|gpay|paytm|bhim|amazon\s+pay|phonepe))?$"""
        )
        sharedForRegex.find(text)?.let { match ->
            val cleaned = sanitizeNote(match.groupValues[1], merchant, paymentApp)
            if (cleaned.isNotEmpty()) return cleaned
        }

        // 4. GPay / Paytm / BHIM contextual pill note right after the REAL payment amount line
        val amountIdx = findActualAmountLineIndex(lines, parsedAmountPaise)
        if (amountIdx >= 0) {
            val searchLimit = (amountIdx + 6).coerceAtMost(lines.size)
            for (i in (amountIdx + 1) until searchLimit) {
                val line = lines[i]
                val lower = line.lowercase(Locale.ROOT)
                // Stop once we enter the bottom payment metadata card or action buttons
                if (bankOrDetailStopKeywords.any { it in lower }) break
                if (lower.startsWith("to:") || lower.startsWith("from:") || lower.startsWith("banking name")) break

                // Skip status / date / payee lines inside the window
                if (lower in noisePhrases || lower.startsWith("completed") || lower.startsWith("paid")) continue
                if (dateCandidateRegex.containsMatchIn(line)) continue

                val cleaned = sanitizeNote(line, merchant, paymentApp)
                if (cleaned.isNotEmpty()) return cleaned
            }
        }

        return ""
    }

    private fun findActualAmountLineIndex(lines: List<String>, parsedAmountPaise: Long?): Int {
        if (parsedAmountPaise != null) {
            val idx = lines.indexOfFirst { line ->
                val linePaise = extractAmountPaise(line)
                    ?: standaloneNumericLineRegex.matchEntire(line)?.let { parseNumberToPaise(it.groupValues[1]) }
                linePaise == parsedAmountPaise
            }
            if (idx >= 0) return idx
        }
        return lines.indexOfFirst {
            currencyAmountRegex.containsMatchIn(it) || mlKitSymbolFallbackRegex.matches(it)
        }
    }

    internal fun extractUpiRef(text: String): String {
        if (text.isBlank()) return ""
        utrRegex.find(text)?.let { match ->
            val candidate = match.groupValues[1].trim()
            if (candidate.length >= 10) return candidate
        }
        standalone12DigitUtrRegex.find(text)?.let { match ->
            return match.groupValues[1]
        }
        return ""
    }

    internal fun extractTimestamp(text: String): Long? {
        if (text.isBlank()) return null
        val match = dateCandidateRegex.find(text) ?: return null
        val raw = match.groupValues[1]
            .replace(Regex("""\s+"""), " ")
            .trim()

        val currentYear = Calendar.getInstance().get(Calendar.YEAR)

        for (pattern in dateTimePatterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.ENGLISH).apply {
                    isLenient = false
                }
                val parsed = sdf.parse(raw) ?: continue
                val cal = Calendar.getInstance().apply { time = parsed }
                if (!pattern.contains("yyyy") && !pattern.contains("yy")) {
                    cal.set(Calendar.YEAR, currentYear)
                }
                return cal.timeInMillis
            } catch (_: Exception) {
                // try next pattern
            }
        }
        return null
    }

    fun inferCategoryWithPriority(
        note: String,
        merchant: String = "",
        rawText: String = ""
    ): ExpenseCategory {
        val fromNote = inferCategory(note)
        if (fromNote != ExpenseCategory.MISC) return fromNote
        val fromMerchant = inferCategory(merchant)
        if (fromMerchant != ExpenseCategory.MISC) return fromMerchant
        return inferCategory(rawText)
    }

    internal fun inferCategory(text: String): ExpenseCategory {
        if (text.isBlank()) return ExpenseCategory.MISC
        val lower = text.lowercase(Locale.ROOT)
        return when {
            listOf(
                "irctc", "rail", "railway", "train", "uts", "pnr", "tatkal", "sleeper",
                "shatabdi", "vande bharat", "rajdhani", "express", "junction", "platform",
                "ticket", "metro", "dmrc", "flight", "indigo", "air india", "airindia",
                "spicejet", "vistara", "akasa", "bus", "redbus", "abhibus", "zingbus",
                "intrcity", "upsrtc", "uttarakhand", "roadways", "isbt", "volvo",
                "makemytrip", "goibibo", "ixigo", "confirmtkt", "yatra", "toll", "fastag"
            ).any { it in lower } -> ExpenseCategory.TRAVEL

            listOf(
                "auto", "rikshaw", "rickshaw", "e-rickshaw", "erickshaw", "tuktuk", "vikram",
                "tempo", "shared auto", "cab", "taxi", "uber", "ola", "rapido", "indrive",
                "blablacar", "scooty", "scooter", "bike rent", "petrol", "diesel", "fuel",
                "cng", "pump", "hpcl", "bpcl", "iocl", "indian oil", "bharat petroleum",
                "nayara", "parking", "ferry"
            ).any { it in lower } -> ExpenseCategory.LOCAL_TRANSPORT

            listOf(
                "hotel", "hostel", "zostel", "hosteller", "gostops", "moustache", "oyo",
                "treebo", "fabhotel", "airbnb", "stay", "resort", "lodge", "dharamshala",
                "ashram", "guesthouse", "guest house", "homestay", "camp", "camping",
                "tent", "dorm", "dormitory", "bunk", "room", "agoda", "trivago", "booking.com"
            ).any { it in lower } -> ExpenseCategory.STAY

            listOf(
                "zomato", "swiggy", "eatclub", "restaurant", "dhaba", "cafe", "chai",
                "tea", "coffee", "maggi", "puri", "bhel", "sev", "chaat", "dabeli",
                "vada pav", "pav bhaji", "samosa", "kachori", "pakora", "pakoda", "paratha",
                "roti", "sabji", "dal", "chawal", "rice", "thali", "dosa", "idli", "vada",
                "biryani", "pulao", "momos", "momo", "chowmein", "noodles", "pizza",
                "burger", "sandwich", "roll", "frankie", "wrap", "paneer", "tandoor",
                "kebab", "shawarma", "food", "khana", "nashta", "lunch", "dinner",
                "breakfast", "snacks", "namkeen", "chips", "lays", "kurkure", "biscuit",
                "meal", "tiffin", "canteen", "mess", "rasoi", "kitchen", "bakery", "bistro",
                "lassi", "chaas", "buttermilk", "shikanji", "juice", "shake", "falooda",
                "sweet", "mithai", "halwai", "jalebi", "rasmalai", "gulab jamun", "peda",
                "haldiram", "bikaner", "dominos", "kfc", "mcdonald", "subway", "starbucks",
                "chaayos", "water", "paani", "pani", "bisleri", "kinley", "ice cream",
                "kulfi", "blinkit", "zepto", "instamart", "amul", "milk", "curd", "dahi",
                "chotiwala", "bhojnalaya", "mishthan", "chocolate", "cake", "pastry"
            ).any { it in lower } -> ExpenseCategory.FOOD

            listOf(
                "rafting", "river rafting", "kayak", "kayaking", "boat", "boating",
                "shikara", "cruise", "ganga", "aarti", "arti", "temple", "mandir",
                "darshan", "prasad", "pooja", "puja", "entry", "bungee", "bungy",
                "jumpin", "giant swing", "flying fox", "zipline", "zip line", "cliff",
                "trek", "trekking", "waterfall", "safari", "tour", "guide", "museum",
                "ghat", "dashashwamedh", "assi", "kashi", "vishwanath", "sarnath",
                "parmarth", "triveni", "yoga"
            ).any { it in lower } -> ExpenseCategory.ACTIVITIES

            listOf(
                "mart", "supermarket", "kirana", "general store", "store", "shop",
                "emporium", "bazaar", "market", "mall", "dmart", "reliance", "decathlon",
                "medical", "pharmacy", "apollo", "chemist", "medplus", "1mg", "pharmeasy",
                "medicine", "tablet", "ors", "sunscreen", "souvenir", "gift", "cloth",
                "kurta", "saree", "silk", "banarasi", "shoes", "slipper", "chappal",
                "sandal", "jacket", "hoodie", "sweater", "gloves", "bag", "backpack",
                "shawl", "stole", "rudraksha", "powerbank", "charger", "cable", "recharge"
            ).any { it in lower } -> ExpenseCategory.SHOPPING

            else -> ExpenseCategory.MISC
        }
    }

    private fun buildTitle(note: String, merchant: String, paymentApp: String, category: ExpenseCategory): String {
        return when {
            note.isNotBlank() -> note
            merchant.isNotBlank() -> merchant
            paymentApp.isNotBlank() -> "$paymentApp ${category.label}"
            else -> ""
        }
    }

    private fun sanitizeParty(raw: String): String {
        val cleaned = raw
            .replace(Regex("""(?i)\b(?:completed|successful|success|paid|verified|banking name|for\s+.*)\b.*"""), "")
            .replace(Regex("""[\r\n]+"""), " ")
            .trim(' ', ':', '-', '.', ',', '"', '\'')
        if (cleaned.length < 2) return ""
        if (cleaned.all { it.isDigit() || it == ' ' || it == '+' }) return ""
        return cleaned.take(80)
    }

    private fun isNoiseParty(candidate: String, paymentApp: String): Boolean {
        val lower = candidate.lowercase(Locale.ROOT)
        return lower in noisePhrases ||
            (paymentApp.isNotBlank() && lower == paymentApp.lowercase(Locale.ROOT)) ||
            lower.startsWith("+91")
    }

    private fun sanitizeNote(raw: String, merchant: String, paymentApp: String): String {
        val cleaned = raw.trim(' ', ':', '-', '.', '"', '\'', '“', '”', '•', '·')
        if (cleaned.length < 2 || cleaned.length > 75) return ""
        val lower = cleaned.lowercase(Locale.ROOT)
        if (lower in noisePhrases) return ""
        if (paymentApp.isNotBlank() && lower == paymentApp.lowercase(Locale.ROOT)) return ""
        if (merchant.isNotBlank() && (lower == merchant.lowercase(Locale.ROOT) || merchant.lowercase(Locale.ROOT).contains(lower))) return ""
        if (cleaned.contains('@')) return ""
        if (cleaned.matches(Regex("""^[+\d\s*xX•-]{4,}$"""))) return ""
        if (dateCandidateRegex.matches(cleaned)) return ""
        if (bankOrDetailStopKeywords.any { it in lower }) return ""
        return cleaned
    }

    private fun parseNumberToPaise(numberStr: String): Long? {
        val clean = numberStr.replace(",", "").trim()
        val value = clean.toDoubleOrNull() ?: return null
        return Math.round(value * 100.0)
    }

    private fun isReasonableAmount(paise: Long?): Boolean {
        return paise != null && paise in 100L..20_000_000L
    }
}
