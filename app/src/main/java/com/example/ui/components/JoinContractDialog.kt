package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CardWhite
import com.example.ui.theme.DmSansFontFamily
import com.example.ui.theme.FieldBg
import com.example.ui.theme.GreenPrimary
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPlaceholder
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.OverdueColor
import com.example.ui.theme.TajawalFontFamily

@Composable
fun JoinContractDialog(
    inviteCode: String,
    errorMessage: String?,
    isJoining: Boolean,
    onCodeChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onOpenQrScanner: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!isJoining) onDismiss() },
        containerColor = CardWhite,
        title = {
            Text(
                text = "الانضمام لعقد بكود الدعوة",
                fontFamily = TajawalFontFamily,
                fontWeight = FontWeight.Bold,
                color = InkPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "أدخل كود الدعوة السري الذي أرسله لك الطرف الآخر لمراجعة بنود العقد وإضافة توقيعك الرقمي.",
                    fontFamily = TajawalFontFamily,
                    fontSize = 13.sp,
                    color = InkMuted,
                    lineHeight = 19.sp
                )
                Text(
                    text = "يجب تسجيل الدخول بالبريد المدعو الموثق، أو أن يكون رقم الهاتف المدعو موثقًا في حساب Firebase. التحقق من رقم الهاتف غير متاح حاليًا داخل التطبيق.",
                    fontFamily = TajawalFontFamily,
                    fontSize = 12.sp,
                    color = InkMuted,
                    lineHeight = 18.sp,
                    modifier = Modifier.testTag("invite_recipient_verification_notice")
                )
                OutlinedTextField(
                    value = inviteCode,
                    onValueChange = onCodeChange,
                    placeholder = {
                        Text(
                            text = "أدخل كود الدعوة المكوّن من 24 حرفًا",
                            fontFamily = DmSansFontFamily,
                            fontSize = 14.sp,
                            color = InkPlaceholder
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = FieldBg,
                        unfocusedContainerColor = FieldBg,
                        focusedBorderColor = GreenPrimary,
                        unfocusedBorderColor = Color(0xFFE8E9E2)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("invite_code_input")
                )
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        fontFamily = TajawalFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = OverdueColor,
                        modifier = Modifier.testTag("join_error_text")
                    )
                }
                if (onOpenQrScanner != null) {
                    OutlinedButton(
                        onClick = onOpenQrScanner,
                        enabled = !isJoining,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, GreenPrimary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("join_scan_qr_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.QrCodeScanner,
                            contentDescription = "مسح رمز QR",
                            tint = GreenPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "أو مسح رمز QR للدعوة",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = GreenPrimary
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !isJoining,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = GreenPrimary,
                    contentColor = Color.White
                ),
                modifier = Modifier.testTag("confirm_join_button")
            ) {
                if (isJoining) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = "فتح العقد",
                    fontFamily = TajawalFontFamily,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isJoining,
                modifier = Modifier.testTag("cancel_join_button")
            ) {
                Text(
                    text = "إلغاء",
                    fontFamily = TajawalFontFamily,
                    color = InkMuted
                )
            }
        }
    )
}
