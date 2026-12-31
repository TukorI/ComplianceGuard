package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [AuditEntity::class, ChecklistItemEntity::class], version = 6, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun auditDao(): AuditDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE audits ADD COLUMN inspectorSignature TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE audits ADD COLUMN managerSignature TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE audits ADD COLUMN signedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE audits ADD COLUMN reportHash TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE audits ADD COLUMN executiveReport TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS checklist_items_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        auditId INTEGER NOT NULL,
                        question TEXT NOT NULL,
                        category TEXT NOT NULL,
                        status TEXT NOT NULL,
                        notes TEXT NOT NULL,
                        severity TEXT NOT NULL,
                        deadlineDays INTEGER NOT NULL,
                        photoUri TEXT NOT NULL,
                        createdAt INTEGER NOT NULL,
                        FOREIGN KEY(auditId) REFERENCES audits(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO checklist_items_new (id, auditId, question, category, status, notes, severity, deadlineDays, photoUri, createdAt)
                    SELECT ci.id, ci.auditId, ci.question, ci.category, ci.status, ci.notes, ci.severity, ci.deadlineDays, ci.photoUri,
                           COALESCE((SELECT a.createdAt FROM audits a WHERE a.id = ci.auditId), 0)
                    FROM checklist_items ci
                    WHERE EXISTS (SELECT 1 FROM audits a WHERE a.id = ci.auditId)
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE checklist_items")
                db.execSQL("ALTER TABLE checklist_items_new RENAME TO checklist_items")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_checklist_items_auditId ON checklist_items(auditId)")
                db.execSQL(
                    """
                    UPDATE audits SET complianceScore = -1
                    WHERE status != 'Abgeschlossen'
                      AND NOT EXISTS (
                          SELECT 1 FROM checklist_items ci
                          WHERE ci.auditId = audits.id AND ci.status IN ('Passed', 'Failed')
                      )
                    """.trimIndent()
                )
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "complianceguard_database"
                ).addMigrations(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()
                INSTANCE = instance
                instance
            }
        }
    }
}
