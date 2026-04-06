package com.sump.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.sump.db.dao.*
import com.sump.db.entities.*

@Database(
    entities = [
        RunEntity::class,
        MetricEventEntity::class,
        PerOpEventEntity::class,
        DeviceEntity::class,
        ModelEntity::class,
        EvalResultEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class SumpDatabase : RoomDatabase() {

    abstract fun runDao(): RunDao
    abstract fun metricEventDao(): MetricEventDao
    abstract fun perOpEventDao(): PerOpEventDao
    abstract fun deviceDao(): DeviceDao
    abstract fun modelDao(): ModelDao
    abstract fun evalResultDao(): EvalResultDao

    companion object {
        private const val DB_NAME = "sump.db"

        @Volatile
        private var INSTANCE: SumpDatabase? = null

        fun getInstance(context: Context): SumpDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    SumpDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(MIGRATION_1_2)
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .build()
                INSTANCE = instance
                instance
            }
        }

        fun getInstanceForPath(context: Context, dbPath: String): SumpDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                SumpDatabase::class.java,
                dbPath
            )
                .addMigrations(MIGRATION_1_2)
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS eval_results (
                        eval_id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        run_id TEXT NOT NULL,
                        eval_name TEXT NOT NULL,
                        score REAL NOT NULL,
                        score_unit TEXT NOT NULL,
                        config_json TEXT NOT NULL DEFAULT '{}',
                        FOREIGN KEY (run_id) REFERENCES runs(run_id) ON DELETE CASCADE
                    )
                """)
                db.execSQL("CREATE INDEX IF NOT EXISTS index_eval_results_run_id ON eval_results(run_id)")
            }
        }
    }
}
