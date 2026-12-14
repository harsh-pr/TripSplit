package com.tripsplit.app

import android.app.Application
import com.tripsplit.app.data.AppDatabase
import com.tripsplit.app.data.ReceiptStorage
import com.tripsplit.app.data.TripRepository
import com.tripsplit.app.notifications.BudgetAlertNotifier
import com.tripsplit.app.ocr.ReceiptOcrEngine

class TripSplitApp : Application() {

    lateinit var database: AppDatabase
        private set
    lateinit var receiptStorage: ReceiptStorage
        private set
    lateinit var repository: TripRepository
        private set
    lateinit var ocrEngine: ReceiptOcrEngine
        private set

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        receiptStorage = ReceiptStorage(this)
        repository = TripRepository(database, database.tripDao(), receiptStorage)
        ocrEngine = ReceiptOcrEngine(this)
        BudgetAlertNotifier.ensureChannel(this)
    }
}
