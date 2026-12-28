package com.example.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppDatabaseInstrumentedTest {
    private lateinit var database: AppDatabase

    @Before
    fun createDatabase() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun lockedAuditRejectsItemUpdate() = runBlocking {
        val auditId = database.auditDao().insertAudit(
            AuditEntity(
                title = "Test",
                category = "General Operations",
                inspectorName = "Inspector",
                companyName = "Company",
                status = "Abgeschlossen"
            )
        )
        val itemId = database.auditDao().insertItem(
            ChecklistItemEntity(
                auditId = auditId,
                question = "Test point",
                category = "General",
                status = "Pending"
            )
        )

        val updated = database.auditDao().updateItemIfUnlocked(
            itemId,
            "Passed",
            "Should not be stored",
            ""
        )

        assertEquals(0, updated)
    }

    @Test
    fun lockStoresSignaturesAndHash() = runBlocking {
        val auditId = database.auditDao().insertAudit(
            AuditEntity(
                title = "Test",
                category = "General Operations",
                inspectorName = "Inspector",
                companyName = "Company"
            )
        )

        val updated = database.auditDao().lockAudit(
            auditId,
            "Abgeschlossen",
            "inspector-signature",
            "manager-signature",
            123456789L,
            "report-hash"
        )

        assertEquals(1, updated)
        val audit = database.auditDao().getAuditById(auditId)
        assertTrue(audit?.isLocked() == true)
        assertEquals("report-hash", audit?.reportHash)
    }
}
