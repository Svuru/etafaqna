package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PersonAddAlt1
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.ContractRecord
import com.example.ui.theme.BorderLine
import com.example.ui.theme.DmSansFontFamily
import com.example.ui.theme.FieldBg
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPlaceholder
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.LocalAppPalette
import com.example.ui.theme.OverdueColor
import com.example.ui.theme.TajawalFontFamily
import com.example.util.AgreementFormatters

@Composable
fun InviteCounterpartyDialog(
    contract: ContractRecord,
    isBusy: Boolean,
    onSaveAndPrepareInvite: (invitedName: String, invitedContact: String) -> Unit,
    onGenerateInviteQr: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalAppPalette.current

    var invitedName by remember(contract.id, contract.invitedPartyName) {
        mutableStateOf(contract.invitedPartyName)
    }
    var invitedContact by remember(contract.id, contract.invitedPartyContact) {
        mutableStateOf(contract.invitedPartyContact)
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    val (normalizedContact, channel) = remember(invitedContact) {
        AgreementFormatters.normalizeContactAndChannel(invitedContact)
    }
    val secureLink = remember(contract.inviteCode) {
        AgreementFormatters.buildSecureInviteLink(contract.inviteCode)
    }
    val shareMessage = remember(contract) {
        AgreementFormatters.buildInviteShareText(contract)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.cardBorder),
            shadowElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.primaryTint
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PersonAddAlt1,
                            contentDescription = null,
                            tint = palette.primary,
                            modifier = Modifier
                                .padding(10.dp)
                                .size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "دعوة الطرف الآخر للعقد",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            color = InkPrimary
                        )
                        Text(
                            text = "حدد البريد أو رقم الهاتف المدعو؛ لا تكفي حيازة الرابط وحدها للانضمام.",
                            fontFamily = TajawalFontFamily,
                            fontSize = 11.sp,
                            color = InkMuted,
                            lineHeight = 16.sp
                        )
                    }
                }

                OutlinedTextField(
                    value = invitedName,
                    onValueChange = { invitedName = it },
                    label = {
                        Text(
                            text = "اسم الطرف المدعو",
                            fontFamily = TajawalFontFamily,
                            fontSize = 12.sp
                        )
                    },
                    placeholder = {
                        Text(
                            text = "مثال: أحمد محمود",
                            fontFamily = TajawalFontFamily,
                            fontSize = 13.sp,
                            color = InkPlaceholder
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = FieldBg,
                        unfocusedContainerColor = FieldBg,
                        focusedBorderColor = palette.primary,
                        unfocusedBorderColor = BorderLine
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("invite_dialog_name_input")
                )

                OutlinedTextField(
                    value = invitedContact,
                    onValueChange = {
                        invitedContact = it
                        validationError = null
                    },
                    label = {
                        Text(
                            text = "البريد الإلكتروني (Google) أو رقم الهاتف",
                            fontFamily = TajawalFontFamily,
                            fontSize = 12.sp
                        )
                    },
                    placeholder = {
                        Text(
                            text = "name@gmail.com أو +201012345678",
                            fontFamily = DmSansFontFamily,
                            fontSize = 13.sp,
                            color = InkPlaceholder
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = FieldBg,
                        unfocusedContainerColor = FieldBg,
                        focusedBorderColor = palette.primary,
                        unfocusedBorderColor = BorderLine
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("invite_dialog_contact_input")
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.primaryTint,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = when (channel) {
                                "EMAIL" -> Icons.Outlined.Email
                                else -> Icons.Rounded.Link
                            },
                            contentDescription = null,
                            tint = palette.primaryDark,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = when (channel) {
                                "EMAIL" -> "يلزم أن يسجّل الطرف المدعو الدخول بالبريد الموثق المطابق ($normalizedContact)."
                                "PHONE" -> "يلزم توثيق الرقم ($normalizedContact) في حساب Firebase للمدعو. التحقق من الهاتف غير متاح حاليًا داخل التطبيق."
                                else -> "حدد بريدًا أو رقم هاتف دوليًا للمدعو؛ الرابط وحده لا يكفي."
                            },
                            fontFamily = TajawalFontFamily,
                            fontSize = 11.sp,
                            color = palette.primaryDark,
                            lineHeight = 16.sp
                        )
                    }
                }

                validationError?.let { err ->
                    Text(
                        text = err,
                        fontFamily = TajawalFontFamily,
                        fontSize = 12.sp,
                        color = OverdueColor
                    )
                }

                Button(
                    onClick = {
                        if (!AgreementFormatters.isValidTargetedInviteContact(invitedContact)) {
                            validationError = "أدخل بريدًا صحيحًا أو رقم هاتف دوليًا يبدأ بـ + ورمز الدولة."
                            return@Button
                        }
                        onSaveAndPrepareInvite(invitedName, invitedContact)
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(13.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("save_targeted_invite_button")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = "حفظ وتنبيه الطرف الآخر بالرابط الآمن",
                        fontFamily = TajawalFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }

                // Secure Link Box
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.softSurface,
                    border = BorderStroke(1.dp, palette.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "رابط الانضمام الآمن (كود: ${contract.inviteCode})",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = InkPrimary
                            )
                            Text(
                                text = secureLink,
                                fontFamily = DmSansFontFamily,
                                fontSize = 11.sp,
                                color = palette.primaryDark,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Etafaqna Invite Link", secureLink))
                                Toast.makeText(context, "تم نسخ رابط الدعوة الآمن", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.testTag("copy_invite_link_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = "نسخ الرابط",
                                tint = palette.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "نسخ",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = palette.primary
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (channel == "EMAIL") {
                        OutlinedButton(
                            onClick = {
                                val mailIntent = Intent(Intent.ACTION_SENDTO).apply {
                                    data = Uri.parse("mailto:$normalizedContact")
                                    putExtra(Intent.EXTRA_SUBJECT, "دعوة لمراجعة وتوقيع عقد: ${contract.title}")
                                    putExtra(Intent.EXTRA_TEXT, shareMessage)
                                }
                                runCatching { context.startActivity(mailIntent) }
                            },
                            shape = RoundedCornerShape(11.dp),
                            border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("send_email_invite_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Email,
                                contentDescription = null,
                                tint = palette.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "إرسال بريد",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = palette.primary
                            )
                        }
                    } else if (onGenerateInviteQr != null) {
                        OutlinedButton(
                            onClick = onGenerateInviteQr,
                            shape = RoundedCornerShape(11.dp),
                            border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("generate_invite_qr_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.QrCode2,
                                contentDescription = "رمز QR للدعوة",
                                tint = palette.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "عرض رمز QR",
                                fontFamily = TajawalFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = palette.primary
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareMessage)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "مشاركة رابط الدعوة"))
                        },
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, palette.secondary.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("share_invite_sheet_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = null,
                            tint = palette.secondaryFg,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "مشاركة الرابط",
                            fontFamily = TajawalFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = palette.secondaryFg
                        )
                    }
                }

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(
                        text = "إغلاق",
                        fontFamily = TajawalFontFamily,
                        color = InkMuted
                    )
                }
            }
        }
    }
}
