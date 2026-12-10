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
internal fun ChartLoanCard(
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
            .padding(horizontal = 16.dp, vertical = 5.dp)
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
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Right: Brand Icon + Title + Amount
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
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

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = loan.title,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = NumberFormatter.formatPrice(myShare, withUnit = false, usePersian = usePersianDigits, compactThousands = compactThousands), // فیکس bug.md/NB-46
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (loan.isCurrentMonthPaid) MaterialTheme.colorScheme.onSurface else brandViolet
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("تومان", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                // Left: Circular Progress Gauge + Quick Action Button
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Donut Progress Gauge
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(44.dp)
                    ) {
                        // فیکس bug.md/NB-45: رنگ مسیر از تم بیرون از Canvas
                        // خوانده می‌شود (DrawScope محیط composable نیست)
                        val gaugeTrackColor = MaterialTheme.colorScheme.outlineVariant
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val strokeWidth = 3.5.dp.toPx()
                            val diameter = size.minDimension - strokeWidth
                            val topLeft = Offset((size.width - diameter) / 2, (size.height - diameter) / 2)
                            val arcSize = Size(diameter, diameter)

                            drawArc(
                                color = gaugeTrackColor,
                                startAngle = -90f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                            )

                            drawArc(
                                color = if (loan.isCurrentMonthPaid) SuccessGreen else brandViolet,
                                startAngle = -90f,
                                sweepAngle = 360f * animatedProgress,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                            )
                        }
                        Text(
                            text = "${NumberFormatter.formatNumber((animatedProgress * 100).toInt(), usePersian = usePersianDigits)}٪",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    // Quick Action Button
                    // فیکس bug.md/UI-06: ناحیهٔ لمسی ≥۴۸dp با ظاهر ۳۶dp
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable { onTogglePaidThisMonth() },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (loan.isCurrentMonthPaid) brandViolet
                                    else MaterialTheme.colorScheme.outlineVariant
                                )
                        )
                        Icon(
                            imageVector = if (loan.isCurrentMonthPaid) Icons.Default.Check else Icons.Default.Add,
                            contentDescription = null,
                            tint = if (loan.isCurrentMonthPaid) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Expanded Section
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
                            // فیکس bug.md/NB-53: فعال‌سازی کلیک نودها در حالت مربعی
                            val m = ShamsiDateHelper.installmentMonth(loan.startYear, loan.startMonth, clickedInstallment)
                            onToggleInstallmentMonth(m.year, m.month)
                        }
                    )
                    // فیکس bug.md/UI-03: حذف در نمای نموداری هم ممکن است (قبلاً فقط مستطیلی)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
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
                            Text("ویرایش وام", fontSize = 11.sp, color = brandViolet)
                        }
                    }
                }
            }
        }
    }
}
