package com.example

import org.junit.Assert.*
import org.junit.Test
import com.example.ui.screens.escapeCsv
import com.example.data.AuditEntity

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun csv_export_neutralizes_formula_prefixes() {
    assertEquals("\"'=SUM(1+1)\"", escapeCsv("=SUM(1+1)"))
    assertEquals("\"\"\"quoted\"\"\"", escapeCsv("\"quoted\""))
  }

  @Test
  fun csv_export_neutralizes_all_formula_prefixes() {
    assertEquals("\"'-1\"", escapeCsv("-1"))
    assertEquals("\"'+1\"", escapeCsv("+1"))
    assertEquals("\"'@SUM(A1)\"", escapeCsv("@SUM(A1)"))
  }

  @Test
  fun csv_export_escapes_embedded_quotes() {
    assertEquals("\"\"\"first\"\" and \"\"second\"\"\"", escapeCsv("\"first\" and \"second\""))
  }

  @Test
  fun audit_lock_requires_completed_status() {
    assertFalse(AuditEntity(title = "", category = "", inspectorName = "", companyName = "").isLocked())
    assertTrue(
      AuditEntity(
        title = "",
        category = "",
        inspectorName = "",
        companyName = "",
        status = "Abgeschlossen"
      ).isLocked()
    )
  }
}
