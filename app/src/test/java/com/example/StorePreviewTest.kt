package com.example

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.example.data.*
import com.example.ui.ContractFormState
import com.example.ui.components.*
import com.example.ui.screens.AgreementShortcuts
import com.example.ui.theme.EtafaqnaTheme
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Offline promotional previews. No account, contract write or network request. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h640dp-port-xxhdpi")
class StorePreviewTest {
    @get:Rule val ui = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun save(name: String) {
        val output = System.getenv("ETAFAQNA_STORE_PREVIEWS") ?: return
        ui.waitForIdle()
        val image = ui.runOnIdle {
            val view = ui.activity.findViewById<android.view.View>(android.R.id.content)
            Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also {
                view.draw(android.graphics.Canvas(it))
            }
        }
        File(output, "$name.png").outputStream().use {
            check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    @Test fun overview() {
        ui.setContent {
            EtafaqnaTheme(AppThemePalette.OCEAN_BREEZE, animationsEnabled = false) {
                AnimatedThemeBackground(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        HeroSection(onNewAgreementClick = {})
                        AgreementShortcuts({}, {}, {}, {})
                        StatsRow(3, 1, 1, true)
                        ContractCard(ContractRecord(id = "sample", creatorId = "demo", title = "تصميم هوية بصرية",
                            contractType = ContractType.WORK.name), "demo",
                            onOpenDetail = {}, onShareInvite = {}, onEditDraft = {}, onDeleteDraft = {})
                    }
                }
            }
        }
        save("01-overview")
    }

    @Test fun form() {
        ui.setContent {
            EtafaqnaTheme(animationsEnabled = false) {
                AnimatedThemeBackground(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                        ContractFormContent(
                            ContractFormState(contractType = ContractType.WORK, title = "تصميم هوية بصرية",
                                invitedPartyName = "فريق التصميم", terms = "تسليم الشعار ودليل الألوان خلال أسبوعين."),
                            true, {}, {}, {}, {}, {}, {}, {}, {}, onSubmit = {}, onCancel = {})
                    }
                }
            }
        }
        save("02-form")
    }

    @Test fun shortcutsAndThemes() {
        ui.setContent {
            EtafaqnaTheme(AppThemePalette.BERRY_BLOOM, animationsEnabled = false) {
                AnimatedThemeBackground(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        InteriorBar("اتفاقاتي", "مسودات", "preview_back", {}) {}
                        for ((index, title) in listOf("تجهيز مساحة العمل", "تصميم هوية بصرية", "إيجار مكتب").withIndex()) {
                            ContractCard(ContractRecord(id = "draft$index", creatorId = "demo", title = title,
                                contractType = listOf(ContractType.GENERAL, ContractType.WORK, ContractType.RENTAL)[index].name),
                                "demo", onOpenDetail = {}, onShareInvite = {}, onEditDraft = {}, onDeleteDraft = {})
                        }
                    }
                }
            }
        }
        save("03-drafts")
    }
}
