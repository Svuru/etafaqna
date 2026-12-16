package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.example.data.AppThemePalette
import com.example.data.ContractRecord
import com.example.ui.ContractFormState
import com.example.ui.components.*
import com.example.ui.screens.AgreementShortcuts
import com.example.ui.theme.EtafaqnaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG")
class InteriorUiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun stagingDeletionRequiresExplicitMailActionAndCanBeCancelled() {
        ui.setContent { EtafaqnaTheme { com.example.ui.screens.StagingPrivacyInfo() } }
        ui.onNodeWithTag("request_deletion").performClick()
        ui.onNodeWithText("miro@outlook.ie").assertExists()
        ui.onNodeWithTag("compose_deletion").assertIsEnabled()
        ui.onNodeWithTag("cancel_deletion").performClick()
        ui.onNodeWithTag("compose_deletion").assertDoesNotExist()
    }

    @Test fun stagingPrivacyOpensAndClosesWithoutSigningIn() {
        ui.setContent { EtafaqnaTheme { com.example.ui.screens.StagingPrivacyInfo() } }
        ui.onNodeWithTag("staging_privacy").performClick()
        ui.onNodeWithText("قبل ما تبدأ التجربة").assertIsDisplayed()
        ui.onNodeWithTag("close_staging_privacy").performClick()
        ui.onNodeWithTag("close_staging_privacy").assertDoesNotExist()
    }

    @Test fun mottoAndNewAgreementAreAccessibleOnNarrowPhones() {
        var opened = false
        ui.setContent {
            EtafaqnaTheme(animationsEnabled = false) {
                HeroSection({ opened = true }, Modifier.width(280.dp))
            }
        }
        ui.onNodeWithContentDescription("الثقة تبدأ باتفاق واضح").assertIsDisplayed()
        ui.onNodeWithTag("new_agreement_cta").assertIsDisplayed().performClick()
        ui.runOnIdle { assertEquals(true, opened) }
    }

    @Test fun shortcutsDispatchDistinctActions() {
        val calls = mutableListOf<String>()
        ui.setContent {
            EtafaqnaTheme(AppThemePalette.BERRY_BLOOM, animationsEnabled = false) {
                Box(Modifier.width(288.dp)) {
                    AgreementShortcuts({ calls.add("invite") }, { calls.add("qr") },
                        { calls.add("security") }, { calls.add("verify") })
                }
            }
        }
        listOf("join_by_code_button", "hero_scan_qr_button", "hero_security_center_button",
            "hero_authenticity_button").forEach { ui.onNodeWithTag(it).assertIsDisplayed().performClick() }
        ui.runOnIdle { assertEquals(listOf("invite", "qr", "security", "verify"), calls) }
    }

    @Test fun longTitleKeepsBackAndActionsAvailable() {
        var back = false
        ui.setContent {
            EtafaqnaTheme(animationsEnabled = false) {
                Box(Modifier.width(300.dp)) {
                    InteriorBar("اتفاق تقديم خدمات التصميم والتطوير لمدة اثني عشر شهرًا",
                        "تفاصيل الاتفاق", "detail_back_button", { back = true }) {
                        androidx.compose.material3.Text("PDF")
                    }
                }
            }
        }
        ui.onNodeWithText("PDF").assertIsDisplayed()
        ui.onNodeWithTag("detail_back_button").assertIsDisplayed().performClick()
        ui.runOnIdle { assertEquals(true, back) }
    }

    @Test fun draftOpensFromContractCard() {
        var opened = false
        ui.setContent {
            EtafaqnaTheme(AppThemePalette.OCEAN_BREEZE, animationsEnabled = false) {
                ContractCard(ContractRecord(id = "sample", creatorId = "local", title = "اتفاق تصميم"),
                    currentUserId = "local", onOpenDetail = { opened = true }, onShareInvite = {},
                    onEditDraft = {}, onDeleteDraft = {})
            }
        }
        ui.onNodeWithTag("contract_card_sample").assertIsDisplayed().performClick()
        ui.runOnIdle { assertEquals(true, opened) }
    }

    @Test fun formTitleAcceptsArabicText() {
        var title = ""
        ui.setContent {
            EtafaqnaTheme(animationsEnabled = false) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ContractFormContent(ContractFormState(), true, onTypeChange = {},
                        onTitleChange = { title = it }, onPartyNameChange = {}, onPartyContactChange = {},
                        onTermsChange = {}, onDueDateChange = {}, onAmountChange = {},
                        onRequireFreshApprovalChange = {}, onSubmit = {}, onCancel = {})
                }
            }
        }
        ui.onNodeWithTag("form_title_input").performScrollTo().performTextReplacement("اتفاق صيانة")
        ui.runOnIdle { assertEquals("اتفاق صيانة", title) }
    }

    @Test fun headerAndStatsFitCompactLayout() {
        val calls = mutableListOf<String>()
        ui.setContent {
            EtafaqnaTheme(animationsEnabled = false) {
                Column(Modifier.width(288.dp)) {
                    BrandHeader({ calls.add("themes") }, { calls.add("settings") })
                    StatsRow(12, 4, 8, compact = true)
                }
            }
        }
        ui.onNodeWithTag("settings_button").assertIsDisplayed().performClick()
        ui.onNodeWithTag("themes_button").assertIsDisplayed().performClick()
        listOf("12", "4", "8").forEach { ui.onNodeWithText(it).assertIsDisplayed() }
        ui.runOnIdle { assertEquals(listOf("settings", "themes"), calls) }
    }
    @Test fun allSixThemesCanBeSelected() {
        val choices = mutableListOf<AppThemePalette>()
        ui.setContent {
            EtafaqnaTheme(animationsEnabled = false) {
                com.example.ui.screens.ThemePicker(AppThemePalette.OLIVE_MEADOW, { choices.add(it) }, {})
            }
        }
        AppThemePalette.entries.forEach { option ->
            ui.onNodeWithTag("theme_option_${option.name.lowercase()}").performScrollTo().performClick()
        }
        ui.runOnIdle { assertEquals(AppThemePalette.entries.toList(), choices) }
    }

    @Test fun backButtonsReturnFromEverySection() {
        val tags = listOf("detail", "settings", "security_center", "space", "verification")
        val visited = mutableListOf<String>()
        ui.setContent {
            EtafaqnaTheme(AppThemePalette.SUNSET_PEACH, animationsEnabled = false) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    tags.forEach { name ->
                        InteriorBar("اتفقنا", "عنوان فرعي", "${name}_back_button", { visited.add(name) })
                    }
                }
            }
        }
        tags.forEach { ui.onNodeWithTag("${it}_back_button").performScrollTo().performClick() }
        ui.runOnIdle { assertEquals(tags, visited) }
    }
}
