package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalAppPalette
import com.example.ui.theme.TajawalFontFamily

@Composable
internal fun StagingPrivacyInfo() {
    var open by rememberSaveable { mutableStateOf(false) }
    val palette = LocalAppPalette.current
    TextButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().testTag("staging_privacy")) {
        Text("الخصوصية في النسخة التجريبية", color = palette.primaryDark, fontFamily = TajawalFontFamily)
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("قبل ما تبدأ التجربة", fontFamily = TajawalFontFamily) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("استخدم حساب اختبار وبيانات وهمية. تجنّب إدخال أرقام هوية أو توقيعات حقيقية.")
                    Text("نستخدم حساب Google لتسجيل الدخول. تُحفظ بيانات العقود والدعوات وسجلات النشاط في خدمات التجربة، وقد يطّلع أطراف العقد على بياناته.")
                    Text("تستخدم الكاميرا لمسح الرموز وتصوير المستندات. فحص الهوية يعالج الصور محليًا، وقد يرسل نتيجة الفحص وبيانات إثبات إلى الخادم.")
                    Text("عند طلب التحليل بالذكاء الاصطناعي، قد يُرسل نص العقد أو صورة معاينة إلى Gemini. مزامنة ملفات PDF مع التخزين السحابي متوقفة هنا.")
                    Text("تسجيل الخروج لا يحذف الحساب أو العقود. هذه معلومات للتجربة وليست سياسة الخصوصية النهائية.")
                }
            },
            confirmButton = {
                TextButton(onClick = { open = false }, modifier = Modifier.testTag("close_staging_privacy")) {
                    Text("إغلاق", color = palette.primaryDark)
                }
            }
        )
    }
}
