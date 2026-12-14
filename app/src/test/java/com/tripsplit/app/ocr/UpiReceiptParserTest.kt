package com.tripsplit.app.ocr

import com.tripsplit.app.domain.ExpenseCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class UpiReceiptParserTest {

    @Test
    fun `parses GPay with status bar noise, 2-line merchant name, dropped rupee, and note pill`() {
        val ocr = """
            12:38
            5G
            51
            To Zomato Media
            Private Limited
            448.79
            sev puri
            Completed · 3 Dec 2026, 8:50 pm
            Pay again
            Split with friends
            State Bank of India ••••1234
            UPI transaction ID
            435312345678
            Google Pay
        """.trimIndent()

        val parsed = UpiReceiptParser.parse(sharedText = null, ocrText = ocr, heroAmountCandidate = "448.79")
        assertEquals(44_879L, parsed.amountPaise)
        assertEquals("Zomato Media Private Limited", parsed.merchant)
        assertEquals("sev puri", parsed.note)
        assertEquals("sev puri", parsed.suggestedTitle)
        assertEquals("435312345678", parsed.upiRefId)
        assertEquals("GPay", parsed.paymentApp)
        assertEquals(ExpenseCategory.FOOD, parsed.category)
        assertNotNull(parsed.occurredAtMillis)
    }

    @Test
    fun `extracts explicit remarks and multi-line banking name from BHIM and Amazon Pay`() {
        val ocr = """
            Money Sent
            450.00
            Banking name: SHRI BADRINATH
            TOUR AND TRAVELS
            Transaction Remarks  Auto to Haridwar station
            UPI Ref ID: 512345678901
            Amazon Pay
            19 Dec 2026, 11:05 am
        """.trimIndent()

        val parsed = UpiReceiptParser.parse(sharedText = null, ocrText = ocr)
        assertEquals(45_000L, parsed.amountPaise)
        assertEquals("SHRI BADRINATH TOUR AND TRAVELS", parsed.merchant)
        assertEquals("Auto to Haridwar station", parsed.note)
        assertEquals("Auto to Haridwar station", parsed.suggestedTitle)
        assertEquals("512345678901", parsed.upiRefId)
        assertEquals("Amazon Pay", parsed.paymentApp)
        assertEquals(ExpenseCategory.LOCAL_TRANSPORT, parsed.category)
        assertNotNull(parsed.occurredAtMillis)
    }

    @Test
    fun `merges attached EXTRA_TEXT with OCR receipt image`() {
        val sharedText = "Paid ₹450 to Zostel Rishikesh for Stay advance via Google Pay"
        val ocr = """
            UPI transaction ID
            512345678901
            19 Dec 2026, 11:05 am
        """.trimIndent()

        val parsed = UpiReceiptParser.parse(sharedText = sharedText, ocrText = ocr)
        assertEquals(45_000L, parsed.amountPaise)
        assertEquals("Zostel Rishikesh", parsed.merchant)
        assertEquals("Stay advance", parsed.note)
        assertEquals("512345678901", parsed.upiRefId)
        assertEquals("GPay", parsed.paymentApp)
        assertEquals(ExpenseCategory.STAY, parsed.category)
        assertNotNull(parsed.occurredAtMillis)
    }

    @Test
    fun `parses Paytm and paper bill totals and auto-infers category`() {
        val paytm = """
            Paid Successfully
            850
            To: IRCTC Rail
            Note: Varanasi train tickets
            UPI Ref. No: 435398765432
            Paytm
        """.trimIndent()
        val parsedPaytm = UpiReceiptParser.parse(null, paytm, heroAmountCandidate = "850")
        assertEquals(85_000L, parsedPaytm.amountPaise)
        assertEquals("IRCTC Rail", parsedPaytm.merchant)
        assertEquals("Varanasi train tickets", parsedPaytm.note)
        assertEquals("Paytm", parsedPaytm.paymentApp)
        assertEquals("435398765432", parsedPaytm.upiRefId)
        assertEquals(ExpenseCategory.TRAVEL, parsedPaytm.category)

        val bill = """
            Ganga View Dhaba
            Subtotal 720.00
            GST 36.00
            Grand Total: Rs. 756.00
        """.trimIndent()
        val parsedBill = UpiReceiptParser.parse(null, bill)
        assertEquals(75_600L, parsedBill.amountPaise)
        assertEquals(ExpenseCategory.FOOD, parsedBill.category)

        assertEquals(
            ExpenseCategory.FOOD,
            UpiReceiptParser.inferCategoryWithPriority(
                note = "water & snacks",
                merchant = "Ramesh General Store",
                rawText = ""
            )
        )
    }
}
