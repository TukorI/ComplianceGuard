package com.example

import org.junit.Assert.*
import org.junit.Test
import com.example.ui.screens.escapeCsv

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
}
