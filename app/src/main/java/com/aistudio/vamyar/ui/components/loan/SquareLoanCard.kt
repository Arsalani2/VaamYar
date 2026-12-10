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
internal fun SquareLoanCard(
    loan: Loan,
    usePersianDigits: Boolean,
    compactThousands: Boolean,
    animatedProgress: Float,
    daysRemaining: Int,
    daysToDueThisMonth: Int,
    loanAccentColor: Color,
    myShare: Long,
    hasPartners: Boolean,
    brandViolet: Color,
    paidYearMonths: Set<Pair<Int, Int>>,
    currentYearMonth: Pair<Int, Int>,
    overdueYearMonths: Set<Pair<Int, Int>>,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onToggleInstallmentMonth: (year: Int, month: Int) -> Unit,
    onTogglePaidThisMonth: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(5.dp)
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
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top: Brand Icon & Status Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(loanAccentColor.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    LoanIconDisplay(
                        iconName = loan.iconName,
                        iconShape = loan.iconShape,
                        customIconPath = loan.customIconPath,
                        tintColor = loanAccentColor,
                        size = 30.dp,
                        iconSize = 18.dp
                    )
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (loan.isCurrentMonthPaid) SuccessGreen.copy(alpha = 0.1f) else MaterialTheme.colorScheme.outlineVariant,
                    border = BorderStroke(
                        1.dp,
                        if (loan.isCurrentMonthPaid) SuccessGreen.copy(alpha = 0.25f) else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Text(
                        text = if (loan.isCurrentMonthPaid) "پرداخت شد" else "${NumberFormatter.formatNumber(loan.dueDay, usePersian = usePersianDigits)}ام",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (loan.isCurrentMonthPaid) SuccessGreenDeep else MaterialTheme.colorScheme.onSurfaceVariant, // فیکس bug.md/UI-04
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }

            // Title & Amount
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = loan.title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "سهم شما",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = NumberFormatter.formatPrice(myShare, withUnit = false, usePersian = usePersianDigits, compactThousands = compactThousands), // فیکس bug.md/NB-46
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black,
                        color = if (loan.isCurrentMonthPaid) MaterialTheme.colorScheme.onSurface else brandViolet
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Text("تومان", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) // فیکس bug.md/UI-11
                }
            }

            // Progress Bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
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

            // Bottom Row: Counter & Quick Pay Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${NumberFormatter.formatNumber(loan.paidMonths, usePersianDigits)}/${NumberFormatter.formatNumber(loan.totalMonths, usePersianDigits)}",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // فیکس bug.md/NB-56: دکمهٔ دایره‌ایِ تکراریِ وضعیتِ پرداخت حذف شد —
                // پس از پرداخت فقط پیل «پرداخت شد» بالای کارت می‌ماند؛
                // برگاشت قسط از نودهای تقویم (NB-47) امکان‌پذیر است.
                if (!loan.isCurrentMonthPaid) {
                    // فیکس bug.md/UI-06: ناحیهٔ لمسی ≥۴۸dp با ظاهر جمع‌وجور ۲۸dp
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable { onTogglePaidThisMonth() },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.05f))
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                    CircleShape
                                )
                        )
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = brandViolet,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            // Expanded Section
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                            // فیکس bug.md/NB-53: فعال‌سازی کلیک نودها در حالت مربعی
                            val m = ShamsiDateHelper.installmentMonth(loan.startYear, loan.startMonth, clickedInstallment)
                            onToggleInstallmentMonth(m.year, m.month)
                        }
                    )
                    // فیکس bug.md/UI-03: حذف در نمای مربعی هم ممکن است (قبلاً فقط مستطیلی)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDelete, modifier = Modifier.minimumInteractiveComponentSize().size(24.dp)) {
                            Icon(Icons.Default.Delete, contentDescription = "حذف", modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.error)
                        }
                        IconButton(onClick = onEdit, modifier = Modifier.minimumInteractiveComponentSize().size(24.dp)) {
                            Icon(Icons.Default.Edit, contentDescription = "ویرایش", modifier = Modifier.size(15.dp), tint = brandViolet)
                        }
                    }
                }
            }
        }
    }
}
