package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.remote.RssFeedParser
import com.example.data.remote.XauRelevanceFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("XauCore", appName)
  }

  @Test
  fun `rss parser extracts gold news and filters xau relevance`() {
    val xml = """
      <rss version="2.0">
        <channel>
          <item>
            <title>Gold rallies as Fed signals rate cut</title>
            <link>https://example.com/gold-fed</link>
            <description>Spot gold climbed after softer US CPI data.</description>
            <pubDate>Fri, 11 Dec 2026 12:00:00 GMT</pubDate>
          </item>
          <item>
            <title>Local tech startup launches new app</title>
            <link>https://example.com/tech</link>
            <description>Unrelated software launch.</description>
            <pubDate>Fri, 11 Dec 2026 11:00:00 GMT</pubDate>
          </item>
        </channel>
      </rss>
    """.trimIndent()

    val parsed = RssFeedParser.parse(xml, "fxstreet", "FXStreet")
    assertEquals(2, parsed.size)
    assertTrue(XauRelevanceFilter.isRelevantToXauUsd("fxstreet", parsed[0].title, parsed[0].snippet))
    assertFalse(XauRelevanceFilter.isRelevantToXauUsd("fxstreet", parsed[1].title, parsed[1].snippet))
  }
}
