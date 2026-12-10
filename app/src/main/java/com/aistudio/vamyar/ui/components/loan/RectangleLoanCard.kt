package com.aistudio.vamyar.ui.components.loan

import com.aistudio.vamyar.ui.components.InstallmentNodesView
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.vamyar.model.DebtorShare
import com.aistudio.vamyar.ui.theme.AppElevation
import com.aistudio.vamyar.ui.theme.SuccessGreen
import com.aistudio.vamyar.ui.theme.SuccessGreenDeep // فیکس bug.md/UI-04
import com.aistudio.vamyar.ui.theme.WarningAmber
import com.aistudio.vamyar.ui.theme.WarningAmberDeep // فیکس bug.md/UI-04
import com.aistudio.vamyar.model.Loan
import com.aistudio.vamyar.model.LoanInstallment
import com.aistudio.vamyar.model.LoanShareCalculator
import com.aistudio.vamyar.util.LoanIconDisplay
import com.aistudio.vamyar.util.NumberFormatter
import com.aistudio.vamyar.util.ShamsiDate
import com.aistudio.vamyar.util.ShamsiDateHelper


@Composable
internal fun RectangleLoanCard(
    loan: Loan,
    debtorShares: List<DebtorShare>,
    usePersianDigits: Boolean,
    compactThousands: Boolean,
    animatedProgress: Float,
    daysRemaining: Int,
    daysToDueThisMonth: Int,
    paidYearMonths: Set<Pair<Int, Int>>,
    currentYearMonth: Pair<Int, Int>,
    overdueYearMonths: Set<Pair<Int, Int>>,
    loanAccentColor: Color,
    partnersTotalShare: Long,
    myShare: Long,
    hasPartners: Boolean,
    brandViolet: Color,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onTogglePaidThisMonth: () -> Unit,
    onIncrementPaid: () -> Unit,
    onDecrementPaid: () -> Unit,
    onToggleInstallmentMonth: (year: Int, month: Int) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clickable { onToggleExpanded() },
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (loan.isCurrentMonthPaid) 1.5.dp else 1.dp,
            color = if (loan.isCurrentMonthPaid) brandViolet.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = AppElevation.Card) // فیکس bug.md/NB-55
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Row: Brand Icon & Title & Status Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(loanAccentColor.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        LoanIconDisplay(
                            iconName = loan.iconName,
                            iconShape = loan.iconShape,
                            customIconPath = loan.customIconPath,
                            tintColor = loanAccentColor,
                            size = 40.dp,
                            iconSize = 22.dp
                        )
                    }

                    Column {
                        Text(
                            text = loan.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${NumberFormatter.formatNumber(loan.dueDay, usePersian = usePersianDigits)}ام هر ماه",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Status Badge
                if (loan.isCurrentMonthPaid) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = SuccessGreen.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = SuccessGreenDeep, // فیکس bug.md/UI-04
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "پرداخت شد",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = SuccessGreenDeep // فیکس bug.md/UI-04
                            )
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = when {
                            loan.isCompleted -> MaterialTheme.colorScheme.outlineVariant
                            daysToDueThisMonth < 0 -> MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                            daysRemaining == 0 -> WarningAmber.copy(alpha = 0.12f)
                            else -> WarningAmber.copy(alpha = 0.12f)
                        },
                        border = BorderStroke(
                            1.dp,
                            when {
                                loan.isCompleted -> MaterialTheme.colorScheme.outlineVariant
                                daysToDueThisMonth < 0 -> MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                                daysRemaining == 0 -> WarningAmber.copy(alpha = 0.3f)
                                else -> WarningAmber.copy(alpha = 0.3f)
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (daysToDueThisMonth >= 0 && !loan.isCompleted) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(WarningAmber)
                                )
                            }
                            Text(
                                text = when {
                                    loan.isCompleted -> "تسویه کامل"
                                    daysToDueThisMonth < 0 -> "عقب‌افتاده (${NumberFormatter.formatNumber(-daysToDueThisMonth, usePersian = usePersianDigits)} روز)"
                                    daysRemaining == 0 -> "سررسید امروز"
                                    daysRemaining > 0 -> "در انتظار پرداخت (${NumberFormatter.formatNumber(daysRemaining, usePersian = usePersianDigits)} روز)"
                                    else -> "در انتظار پرداخت"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    loan.isCompleted -> MaterialTheme.colorScheme.onSurfaceVariant
                                    daysToDueThisMonth < 0 -> MaterialTheme.colorScheme.error
                                    daysRemaining == 0 -> WarningAmberDeep // فیکس bug.md/UI-04
                                    else -> WarningAmberDeep // فیکس bug.md/UI-04
                                }
                            )
                        }
                    }
                }
            }

            // Multi-party breakdown block (if shared)
            if (hasPartners) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("کل قسط:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                "${NumberFormatter.formatPrice(loan.monthlyAmount, withUnit = false, usePersian = usePersianDigits, compactThousands = compactThousands)} تومان", // فیکس bug.md/NB-46
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("سهم شرکا:", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                            Text(
                                "${NumberFormatter.formatPrice(partnersTotalShare, withUnit = false, usePersian = usePersianDigits, compactThousands = compactThousands)} تومان", // فیکس bug.md/NB-46
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            // User Share Amount Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = "قسط سهم شما:",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = NumberFormatter.formatPrice(myShare, withUnit = false, usePersian = usePersianDigits, compactThousands = compactThousands), // فیکس bug.md/NB-46
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        color = if (loan.isCurrentMonthPaid) MaterialTheme.colorScheme.onSurface else brandViolet
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "تومان",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Linear Progress Bar
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${NumberFormatter.formatNumber(loan.paidMonths, usePersianDigits)} از ${NumberFormatter.formatNumber(loan.totalMonths, usePersianDigits)} قسط پرداخت شده",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${NumberFormatter.formatNumber((loan.progress * 100).toInt(), usePersianDigits)}٪",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = brandViolet
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(3.dp))
                            .background(brandViolet)
                    )
                }
            }

            // Bottom Action Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // فیکس bug.md/UI-13: مثلث متنی ▼▲ → آیکون متریال
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = if (expanded) "بستن تقویم اقساط" else "مشاهده جدول اقساط",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = brandViolet
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = brandViolet,
                        modifier = Modifier.size(14.dp)
                    )
                }

                // فیکس bug.md/NB-56: دکمهٔ تکراریِ وضعیتِ پرداخت از پایین کارت حذف شد —
                // پس از پرداختِ ماه جاری فقط بج «پرداخت شد» بالای کارت می‌ماند؛
                // برگاشت قسط از نودهای تقویم (NB-47) امکان‌پذیر است.
                if (!loan.isCurrentMonthPaid) {
                    Button(
                        onClick = onTogglePaidThisMonth,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = brandViolet,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "پرداخت سریع قسط",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Expanded Calendar Nodes View
            AnimatedVisibility(visible = expanded) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    InstallmentNodesView(
                        totalMonths = loan.totalMonths,
                        paidMonths = loan.paidMonths,
                        startYear = loan.startYear,
                        startMonth = loan.startMonth,
                        accentColor = loanAccentColor,
                        usePersianDigits = usePersianDigits,
                        paidYearMonths = paidYearMonths,
                        overdueYearMonths = overdueYearMonths,
                        currentYearMonth = currentYearMonth,
                        onNodeClick = { clickedInstallment ->
                            // فیکس bug.md/NB-47: toggle همان ماهِ واقعیِ
                            // (سال، ماه) کلیک‌شده — نه رفتار ترتیبی +/-
                            // که با رکوردهای پراکنده ماهِ اشتباه را می‌پرداخت.
                            val m = ShamsiDateHelper.installmentMonth(loan.startYear, loan.startMonth, clickedInstallment)
                            onToggleInstallmentMonth(m.year, m.month)
                        }
                    )

                    // Edit and Delete buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onDelete,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("حذف وام", fontSize = 11.sp)
                        }

                        TextButton(onClick = onEdit) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = brandViolet)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("ویرایش وام و سهم‌ها", fontSize = 11.sp, color = brandViolet)
                        }
                    }
                }
            }
        }
    }
}
