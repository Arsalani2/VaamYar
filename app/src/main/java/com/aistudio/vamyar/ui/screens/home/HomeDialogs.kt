package com.aistudio.vamyar.ui.screens.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.vamyar.model.Loan
import com.aistudio.vamyar.ui.ArrearsPrompt
import com.aistudio.vamyar.util.LiquidityForecast
import com.aistudio.vamyar.util.NumberFormatter
import com.aistudio.vamyar.util.ShamsiDate

@Composable
fun ArrearsChoiceDialog(
    prompt: ArrearsPrompt,
    usePersianDigits: Boolean,
    onPayAllArrears: (Loan) -> Unit,
    onPayOnlyCurrentMonth: (Loan) -> Unit,
    onDismiss: () -> Unit
) {
    val monthsText = prompt.arrearsMonths.joinToString("، ") { it.monthName }
    val countText = NumberFormatter.formatNumber(prompt.arrearsMonths.size, usePersian = usePersianDigits)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("عقب‌ماندگی اقساط: ${prompt.loan.title}") },
        text = {
            Text(
                "این وام $countText ماهِ سررسیدگذشتهٔ پرداخت‌نشده دارد ($monthsText).\n" +
                    "فقط قسط همین ماه ثبت شود یا همهٔ عقب‌مانده‌ها تا الان؟"
            )
        },
        confirmButton = {
            TextButton(onClick = { onPayAllArrears(prompt.loan) }) {
                Text("همهٔ عقب‌مانده‌ها")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onPayOnlyCurrentMonth(prompt.loan) }) {
                    Text("فقط این ماه")
                }
                TextButton(onClick = onDismiss) {
                    Text("انصراف")
                }
            }
        }
    )
}

@Composable
fun DeleteLoanConfirmDialog(
    loan: Loan,
    usePersianDigits: Boolean,
    onConfirmDelete: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth(0.95f),
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f))
                        .border(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f), RoundedCornerShape(22.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteForever,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Text(
                    text = "حذف وام",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surface)
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = loan.title.take(2),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Text(
                                    text = loan.title,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (loan.isCompleted) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                else MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
                                border = BorderStroke(
                                    1.dp,
                                    if (loan.isCompleted) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                                    else MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)
                                )
                            ) {
                                Text(
                                    text = if (loan.isCompleted) "تسویه شده" else "فعال",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (loan.isCompleted) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text("مبلغ کل وام:", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = NumberFormatter.formatPrice(loan.totalLoanAmount, usePersianDigits),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text("اقساط مانده:", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        text = "${NumberFormatter.formatNumber(loan.remainingMonths, usePersianDigits)} از ${NumberFormatter.formatNumber(loan.totalMonths, usePersianDigits)}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "این وام و همه داده‌های مرتبط برای همیشه حذف می‌شوند.",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        },
        confirmButton = {
            Surface(
                onClick = { onConfirmDelete(loan.id) },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.error,
                shadowElevation = 3.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onError,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "حذف",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onError
                    )
                }
            }
        },
        dismissButton = {
            Surface(
                onClick = onDismiss,
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "بازگشت",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            }
        }
    )
}

@Composable
fun LiquidityForecastDialog(
    liquidityForecast: LiquidityForecast,
    usePersianDigits: Boolean,
    compactThousands: Boolean,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("پیش‌بینی نقدینگی") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "سهم شما در اقساط ماه‌های پیشِ رو:",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                liquidityForecast.months.forEachIndexed { index, row ->
                    val monthName = ShamsiDate(row.year, row.month, 1).monthName
                    val yearStr = NumberFormatter.formatNumber(row.year, usePersianDigits)
                    val amountStr = NumberFormatter.formatPrice(
                        row.amount,
                        usePersian = usePersianDigits,
                        compactThousands = compactThousands
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "$monthName $yearStr", fontSize = 13.sp)
                        Text(
                            text = amountStr,
                            fontSize = 13.sp,
                            fontWeight = if (index < 3) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
                HorizontalDivider()
                Text(
                    "مجموع ۳ ماه آینده: ${NumberFormatter.formatPrice(liquidityForecast.next3MonthsTotal, usePersian = usePersianDigits, compactThousands = compactThousands)}",
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "مجموع ۶ ماه آینده: ${NumberFormatter.formatPrice(liquidityForecast.next6MonthsTotal, usePersian = usePersianDigits, compactThousands = compactThousands)}",
                    fontWeight = FontWeight.Bold
                )
                val avg = liquidityForecast.historyMonthlyAverage
                if (avg != null && liquidityForecast.historyMonthsCount > 0) {
                    Text(
                        "میانگین پرداخت ماهانهٔ شما: ${NumberFormatter.formatPrice(avg, usePersian = usePersianDigits, compactThousands = compactThousands)}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("بستن")
            }
        }
    )
}
