package com.example.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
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
    var deleting by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    fun launch(action: String, uri: Uri) {
        try {
            context.startActivity(Intent(action, uri))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "تعذّر فتح الرابط. راسلنا على miro@outlook.ie", Toast.LENGTH_LONG).show()
        }
    }
    val palette = LocalAppPalette.current
    Column {
        TextButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().testTag("staging_privacy")) {
            Text("الخصوصية في النسخة التجريبية", color = palette.primaryDark, fontFamily = TajawalFontFamily)
        }
        TextButton(onClick = { deleting = true }, modifier = Modifier.fillMaxWidth().testTag("request_deletion")) {
            Text("طلب حذف الحساب والبيانات", color = MaterialTheme.colorScheme.error, fontFamily = TajawalFontFamily)
        }
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("حذف حساب اتفقنا التجريبي", fontFamily = TajawalFontFamily) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("سيُفتح تطبيق البريد لتراجع الطلب وترسله بنفسك من بريد الحساب. لن يُحذف شيء بمجرد فتح الرسالة.")
                    Text("نراجع ملكية الحساب ثم نحذف الحساب وبياناته المرتبطة. نراجع كل عقد مشترك لحماية حقوق الطرف الآخر، ونوضّح لك ما يلزم الاحتفاظ به وسببه ومدته.")
                    Text("لو تعذّر فتح البريد، أرسل طلب حذف حساب اتفقنا التجريبي إلى العنوان التالي. لا ترفق مستندات أو كلمات مرور.")
                    androidx.compose.foundation.text.selection.SelectionContainer { Text("miro@outlook.ie") }
                    TextButton(onClick = { launch(Intent.ACTION_VIEW, Uri.parse("${com.example.BuildConfig.SECURE_ID_RP_BASE_URL.trimEnd('/')}/delete-account")) }) {
                        Text("التفاصيل على الويب")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val subject = Uri.encode("طلب حذف حساب اتفقنا التجريبي")
                    val body = Uri.encode("أطلب حذف حسابي في تجربة اتفقنا وبياناتي المرتبطة به. أرجو تأكيد التنفيذ وتوضيح أي بيانات محتفظ بها وسبب ذلك ومدته.")
                    launch(Intent.ACTION_SENDTO, Uri.parse("mailto:miro@outlook.ie?subject=$subject&body=$body"))
                }, modifier = Modifier.testTag("compose_deletion")) { Text("فتح البريد") }
            },
            dismissButton = {
                TextButton(onClick = { deleting = false }, modifier = Modifier.testTag("cancel_deletion")) { Text("إلغاء") }
            }
        )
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
                    Text("تسجيل الخروج لا يحذف الحساب أو العقود. يمكنك طلب الحذف من شاشة الدخول أو الإعدادات.")
                    TextButton(onClick = { launch(Intent.ACTION_VIEW, Uri.parse("${com.example.BuildConfig.SECURE_ID_RP_BASE_URL.trimEnd('/')}/privacy")) }, modifier = Modifier.testTag("privacy_web")) {
                        Text("سياسة الخصوصية الكاملة")
                    }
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
