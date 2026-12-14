package com.tripsplit.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.tripsplit.app.domain.SettlementTransfer
import com.tripsplit.app.domain.SplitCalculator
import com.tripsplit.app.ui.theme.AmoledColors
import java.net.URLEncoder
import java.util.Locale

fun buildUpiPaymentUri(
    upiId: String,
    payeeName: String,
    amountPaise: Long,
    tripName: String,
    channelLabel: String = ""
): String {
    val encodedPa = URLEncoder.encode(upiId.trim(), "UTF-8")
    val encodedPn = URLEncoder.encode(payeeName.trim(), "UTF-8")
    val amountStr = String.format(Locale.US, "%.2f", amountPaise / 100.0)
    val noteRaw = if (channelLabel.isNotBlank()) "$tripName - $channelLabel" else "$tripName settlement"
    val note = URLEncoder.encode(noteRaw, "UTF-8")
    return "upi://pay?pa=$encodedPa&pn=$encodedPn&am=$amountStr&cu=INR&tn=$note"
}

fun generateQrBitmap(content: String, sizePx: Int = 640): Bitmap? {
    return runCatching {
        val hints = mapOf(EncodeHintType.MARGIN to 1)
        val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val width = bitMatrix.width
        val height = bitMatrix.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val offset = y * width
            for (x in 0 until width) {
                pixels[offset + x] = if (bitMatrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE
            }
        }
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }.getOrNull()
}

@Composable
fun UpiQrDialog(
    transfer: SettlementTransfer,
    tripName: String,
    onDismiss: () -> Unit,
    onMarkSettled: () -> Unit
) {
    val context = LocalContext.current
    val recipient = transfer.toMember
    val upiUri = remember(recipient.upiId, recipient.name, transfer.amountPaise, tripName, transfer.channel) {
        buildUpiPaymentUri(recipient.upiId, recipient.name, transfer.amountPaise, tripName, transfer.channel.label)
    }
    val qrBitmap = remember(upiUri) { generateQrBitmap(upiUri) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = AmoledColors.Surface,
            border = BorderStroke(1.dp, AmoledColors.Border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = AmoledColors.SurfaceElevated,
                    border = BorderStroke(1.dp, AmoledColors.BorderSoft)
                ) {
                    Text(
                        text = transfer.channel.label,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = AmoledColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "${transfer.fromMember.name} → ${recipient.name}",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AmoledColors.TextPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = SplitCalculator.formatPaise(transfer.amountPaise),
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = AmoledColors.Emerald
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = recipient.upiId,
                    fontSize = 12.sp,
                    color = AmoledColors.TextSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(16.dp))

                Box(
                    modifier = Modifier
                        .size(220.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White)
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "UPI QR Code",
                            modifier = Modifier.size(196.dp)
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("UPI ID", recipient.upiId))
                            Toast.makeText(context, "UPI ID copied", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, AmoledColors.Border)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = AmoledColors.TextPrimary
                        )
                        Spacer(Modifier.size(6.dp))
                        Text("Copy ID", color = AmoledColors.TextPrimary, fontSize = 13.sp)
                    }

                    Button(
                        onClick = {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(upiUri))
                            runCatching {
                                context.startActivity(Intent.createChooser(intent, "Pay via UPI"))
                            }.onFailure {
                                Toast.makeText(context, "No UPI app found", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AmoledColors.AccentWhite,
                            contentColor = Color.Black
                        )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.size(6.dp))
                        Text("Pay UPI", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }

                Spacer(Modifier.height(10.dp))

                OutlinedButton(
                    onClick = {
                        onMarkSettled()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, AmoledColors.BorderStrong)
                ) {
                    Text("Mark as Settled", color = AmoledColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
