package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.example.ui.components.SignatureData
import com.example.ui.components.SignaturePoint
import com.example.ui.components.SignatureStroke

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertTrue("Expected non-blank app_name", appName.isNotBlank())
  }

  @Test
  fun `signature data can be base64 encoded`() {
    val signature = SignatureData(
      listOf(
        SignatureStroke(
          listOf(SignaturePoint(10f, 20f), SignaturePoint(30f, 40f))
        )
      )
    )

    assertTrue(signature.encode().isNotBlank())
  }
}
