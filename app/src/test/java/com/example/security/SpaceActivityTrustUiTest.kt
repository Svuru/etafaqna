package com.example.security

import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.example.data.SpaceActivityLog
import com.example.ui.screens.SharedSpaceActivityLogSection
import com.example.ui.screens.SpaceActivityFilter
import com.example.ui.screens.SpaceActivityLogCard
import com.example.ui.theme.EtafaqnaTheme
import java.text.SimpleDateFormat
import java.util.Locale
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG")
class SpaceActivityTrustUiTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun `legacy signature activity is clearly shown as unverified`() {
        val legacy = SpaceActivityLog(id = "legacy", eventType = "SIGNATURE_ADDED", summary = "قديم")
        composeRule.setContent {
            EtafaqnaTheme(animationsEnabled = false) {
                SpaceActivityLogCard(legacy, "member", SimpleDateFormat("yyyy-MM-dd", Locale.ROOT))
            }
        }
        composeRule.onNodeWithText("توقيع مبلّغ سابقًا (غير موثق)").assertExists()
        composeRule.onNodeWithText("مبلّغ من الجهاز · غير موثق").assertExists()
        composeRule.onNodeWithText("الوقت غير متاح").assertExists()
        composeRule.onNodeWithText("توقيع رقمي موثق").assertDoesNotExist()
    }

    @Test
    fun `space activity banner does not describe client logs as verified`() {
        composeRule.setContent {
            EtafaqnaTheme(animationsEnabled = false) {
                SharedSpaceActivityLogSection(emptyList(), "member", SpaceActivityFilter.ALL, "", {}, {})
            }
        }
        composeRule.onNodeWithText("سجل نشاط مبلّغ من الأجهزة").assertExists()
        composeRule.onNodeWithText("الأحداث وأوقاتها قد يبلّغ عنها أحد الطرفين، ولا تثبت التوقيع أو السداد. راجع سجل العقد الموثق للتحقق من التوقيع.").assertExists()
    }
}
