package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.ui.theme.BorderLine
import com.example.ui.theme.DmSansFontFamily
import com.example.ui.theme.FieldBg
import com.example.ui.theme.InkDetails
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPlaceholder
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.LocalAppPalette
import com.example.ui.theme.NoticeAmberBg
import com.example.ui.theme.NoticeAmberBorder
import com.example.ui.theme.NoticeAmberText
import com.example.ui.theme.OverdueColor
import com.example.ui.theme.TajawalFontFamily

/**
 * Prompts the user for a server-verifiable strong credential (FIDO2 Passkey, server-backed TOTP,
 * or server-backed single-use Recovery Code) to obtain an ephemeral single-use `StrongAuthGrant`
 * before executing production-sensitive remote operations.
 *
 * Fails closed when `isRpConfigured == false` — local-only `BiometricPrompt` never authorizes
 * remote security-sensitive actions.
 */
@Composable
fun StrongAuthVerificationDialog(
    title: String,
    subtitle: String,
    isRpConfigured: Boolean,
    hasFido2Passkey: Boolean,
    hasServerTotp: Boolean,
    hasServerRecovery: Boolean,
    allowRecoveryCode: Boolean = true,
    isBusy: Boolean,
    errorMessage: String?,
    onVerifyPasskey: () -> Unit,
    onVerifyTotp: (String) -> Unit,
    onVerifyRecoveryCode: (String) -> Unit,
    onOpenSecurityCenter: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAppPalette.current
    var totpCode by remember { mutableStateOf("") }
    var recoveryCode by remember { mutableStateOf("") }
    var showRecoveryInput by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = { if (!isBusy) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("strong_auth_verification_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        tint = palette.primary
                    )
                    Text(
                        text = title,
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                        color = InkPrimary
                    )
                }

                Text(
                    text = subtitle,
                    fontFamily = TajawalFontFamily,
                    fontSize = 12.sp,
                    color = InkDetails,
                    lineHeight = 18.sp
                )

                if (!isRpConfigured) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = NoticeAmberBg,
                        border = BorderStroke(1.dp, NoticeAmberBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = NoticeAmberText,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "خادم الأمان الموثق غير مهيأ (وضع عدم الاعتماد)",
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = NoticeAmberText
                                )
                            }
                            Text(
                                text = "لضمان الأمان الصارم، لا تسمح التطبيقات الإنتاجية بالمصادقة المحلية وحدها لاعتماد أو توقيع الاتفاقيات عن بُعد. يلزم ربط خادم Egy Cloud Secure ID (SECURE_ID_RP_BASE_URL).",
                                fontFamily = TajawalFontFamily,
                                fontSize = 11.sp,
                                color = NoticeAmberText,
                                lineHeight = 17.sp
                            )
                        }
                    }
                } else {
                    if (hasFido2Passkey) {
                        Button(
                            onClick = onVerifyPasskey,
                            enabled = !isBusy,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.primary,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("strong_auth_passkey_button")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Key,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Text(
                                text = "تحقق بمفتاح المرور FIDO2 Passkey",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (hasServerTotp) {
                        if (hasFido2Passkey) HorizontalDivider(color = BorderLine)
                        Text(
                            text = "أو أدخل رمز المصادقة الثنائية TOTP من تطبيقك:",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = InkPrimary
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = totpCode,
                                onValueChange = { totpCode = it.filter(Char::isDigit).take(6) },
                                placeholder = {
                                    Text(
                                        text = "6 أرقام",
                                        fontFamily = TajawalFontFamily,
                                        fontSize = 12.sp,
                                        color = InkPlaceholder
                                    )
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = FieldBg,
                                    unfocusedContainerColor = FieldBg,
                                    focusedBorderColor = palette.primary,
                                    unfocusedBorderColor = BorderLine
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("strong_auth_totp_input")
                            )
                            Button(
                                onClick = { onVerifyTotp(totpCode) },
                                enabled = !isBusy && totpCode.length == 6,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.primary,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("strong_auth_totp_submit")
                            ) {
                                Text("تأكيد", fontFamily = TajawalFontFamily, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    if (hasServerRecovery && allowRecoveryCode) {
                        if (!showRecoveryInput) {
                            TextButton(
                                onClick = { showRecoveryInput = true },
                                enabled = !isBusy,
                                modifier = Modifier.testTag("strong_auth_show_recovery_button")
                            ) {
                                Text(
                                    text = "استخدام رمز استرداد أحادي بدلاً من ذلك",
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 12.sp,
                                    color = palette.primaryDark
                                )
                            }
                        } else {
                            HorizontalDivider(color = BorderLine)
                            OutlinedTextField(
                                value = recoveryCode,
                                onValueChange = { recoveryCode = it.trim().take(24) },
                                label = {
                                    Text(
                                        text = "رمز الاسترداد الأحادي (مثال: EGY-XXXX-XXXX)",
                                        fontFamily = TajawalFontFamily,
                                        fontSize = 11.sp
                                    )
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = FieldBg,
                                    unfocusedContainerColor = FieldBg,
                                    focusedBorderColor = palette.primary,
                                    unfocusedBorderColor = BorderLine
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("strong_auth_recovery_input")
                            )
                            Button(
                                onClick = { onVerifyRecoveryCode(recoveryCode) },
                                enabled = !isBusy && recoveryCode.length >= 8,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.primary,
                                    contentColor = Color.White
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("strong_auth_recovery_submit")
                            ) {
                                Text(
                                    text = "تحقق برمز الاسترداد",
                                    fontFamily = TajawalFontFamily,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    } else if (!allowRecoveryCode) {
                        Text(
                            text = "لأسباب أمنية، تتطلب الموافقات والتوقيعات وتأكيدات الأطراف Passkey (FIDO2) أو TOTP ولا يُسمح برموز الاسترداد.",
                            fontFamily = TajawalFontFamily,
                            fontSize = 11.sp,
                            color = InkDetails,
                            lineHeight = 16.sp
                        )
                    }

                    if (!hasFido2Passkey && !hasServerTotp && (!hasServerRecovery || !allowRecoveryCode)) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = NoticeAmberBg,
                            border = BorderStroke(1.dp, NoticeAmberBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (!allowRecoveryCode) {
                                        "لا توجد وسيلة Passkey (FIDO2) أو TOTP مفعلة على الخادم لتنفيذ هذه العملية الحساسة. فعّل Passkey أو TOTP من مركز الأمان."
                                    } else {
                                        "لا توجد وسيلة مصادقة قوية مسجلة لحسابك على الخادم بعد. فعّل Passkey (FIDO2) أو TOTP أو رموز الاسترداد من مركز الأمان."
                                    },
                                    fontFamily = TajawalFontFamily,
                                    fontSize = 12.sp,
                                    color = NoticeAmberText,
                                    lineHeight = 18.sp
                                )
                                Button(
                                    onClick = {
                                        onDismiss()
                                        onOpenSecurityCenter()
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.primary,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("strong_auth_open_security_center_button")
                                ) {
                                    Text(
                                        text = "فتح مركز الأمان للإعداد",
                                        fontFamily = TajawalFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        fontFamily = TajawalFontFamily,
                        fontSize = 12.sp,
                        color = OverdueColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                ) {
                    Text("إلغاء", fontFamily = TajawalFontFamily, color = InkMuted)
                }
            }
        }
    }
}
