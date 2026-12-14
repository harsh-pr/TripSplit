package com.tripsplit.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.tripsplit.app.domain.*

class EnumConverters {
    @TypeConverter fun toTripStatus(value: String): TripStatus = TripStatus.valueOf(value)
    @TypeConverter fun fromTripStatus(value: TripStatus): String = value.name

    @TypeConverter fun toMemberRole(value: String): MemberRole = MemberRole.valueOf(value)
    @TypeConverter fun fromMemberRole(value: MemberRole): String = value.name

    @TypeConverter fun toPoolType(value: String): PoolType = PoolType.valueOf(value)
    @TypeConverter fun fromPoolType(value: PoolType): String = value.name

    @TypeConverter fun toExpenseType(value: String): ExpenseType = ExpenseType.valueOf(value)
    @TypeConverter fun fromExpenseType(value: ExpenseType): String = value.name

    @TypeConverter fun toSplitMode(value: String): SplitMode = SplitMode.valueOf(value)
    @TypeConverter fun fromSplitMode(value: SplitMode): String = value.name

    @TypeConverter fun toExpenseCategory(value: String): ExpenseCategory = ExpenseCategory.valueOf(value)
    @TypeConverter fun fromExpenseCategory(value: ExpenseCategory): String = value.name

    @TypeConverter fun toPaymentSource(value: String): PaymentSource = PaymentSource.valueOf(value)
    @TypeConverter fun fromPaymentSource(value: PaymentSource): String = value.name

    @TypeConverter fun toExpenseSource(value: String): ExpenseSource = ExpenseSource.valueOf(value)
    @TypeConverter fun fromExpenseSource(value: ExpenseSource): String = value.name
}

@Database(
    entities = [
        TripEntity::class,
        MemberEntity::class,
        PoolEntity::class,
        PoolTopUpEntity::class,
        ExpenseEntity::class,
        ExpenseSplitEntity::class,
        SettlementRecordEntity::class,
        PersonalAdjustmentEntity::class
    ],
    version = 4,
    exportSchema = false
)
@TypeConverters(EnumConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun tripDao(): TripDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE members ADD COLUMN initialOnlineContributionPaise INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE members ADD COLUMN initialCashContributionPaise INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `personal_adjustments` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `tripId` INTEGER NOT NULL,
                        `amountPaise` INTEGER NOT NULL,
                        `note` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`tripId`) REFERENCES `trips`(`id`) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_personal_adjustments_tripId` ON `personal_adjustments` (`tripId`)"
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE pool_topups ADD COLUMN fundedByMemberIds TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE settlement_records ADD COLUMN channel TEXT NOT NULL DEFAULT ''"
                )
                db.execSQL(
                    "ALTER TABLE settlement_records ADD COLUMN fromMemberId INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE settlement_records ADD COLUMN toMemberId INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL(
                    "ALTER TABLE settlement_records ADD COLUMN amountPaise INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "tripsplit.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
