package com.aistudio.vamyar.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.aistudio.vamyar.model.DebtorShare
import com.aistudio.vamyar.model.Loan
import com.aistudio.vamyar.model.LoanInstallment
import com.aistudio.vamyar.model.LoanShareCalculator
import com.aistudio.vamyar.ui.components.loan.ChartLoanCard
import com.aistudio.vamyar.ui.components.loan.RectangleLoanCard
import com.aistudio.vamyar.ui.components.loan.SquareLoanCard
import com.aistudio.vamyar.util.ShamsiDate
import com.aistudio.vamyar.util.ShamsiDateHelper

enum class LoanViewMode(val titleFa: String) {
    RECTANGLE("مستطیلی"),
    SQUARE("مربعی"),
    CHART("نموداری")
}

@Composable
fun LoanItemCard(
    loan: Loan,
    currentShamsiDate: ShamsiDate,
    viewMode: LoanViewMode = LoanViewMode.RECTANGLE,
    debtorShares: List<DebtorShare> = emptyList(),
    installments: List<LoanInstallment> = emptyList(),
    usePersianDigits: Boolean = true,
    compactThousands: Boolean = false,
    onTogglePaidThisMonth: () -> Unit,
    onIncrementPaid: () -> Unit,
    onDecrementPaid: () -> Unit,
    onToggleInstallmentMonth: (year: Int, month: Int) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val animatedProgress by animateFloatAsState(
        targetValue = loan.progress,
        label = "loanProgress"
    )

    val daysRemaining = remember(loan.dueDay, currentShamsiDate.year, currentShamsiDate.month, currentShamsiDate.day) {
        ShamsiDateHelper.daysUntilDue(loan.dueDay, currentShamsiDate)
    }

    val daysToDueThisMonth = remember(loan.dueDay, currentShamsiDate.year, currentShamsiDate.month, currentShamsiDate.day) {
        ShamsiDateHelper.daysUntilDueThisMonth(loan.dueDay, currentShamsiDate)
    }

    val paidYearMonths = remember(installments) { installments.map { it.year to it.month }.toSet() }
    val currentYearMonth = remember(currentShamsiDate.year, currentShamsiDate.month) {
        currentShamsiDate.year to currentShamsiDate.month
    }
    val overdueYearMonths = remember(
        loan.id, loan.totalMonths, loan.startYear, loan.startMonth,
        paidYearMonths, currentShamsiDate.year, currentShamsiDate.month
    ) {
        val curTotal = currentShamsiDate.year * 12 + (currentShamsiDate.month - 1)
        (1..loan.totalMonths).mapNotNull { k ->
            val m = ShamsiDateHelper.installmentMonth(loan.startYear, loan.startMonth, k)
            val t = m.year * 12 + (m.month - 1)
            if (t < curTotal && (m.year to m.month) !in paidYearMonths) m.year to m.month else null
        }.toSet()
    }

    val loanAccentColor = remember(loan.colorHex) { Color(loan.colorHex) }
    val partnersTotalShare = remember(debtorShares, loan.othersShareAmount) {
        if (debtorShares.isNotEmpty()) debtorShares.sumOf { it.shareAmount } else loan.othersShareAmount
    }
    val myShare = remember(loan, debtorShares) {
        LoanShareCalculator.computeMyShare(loan, debtorShares)
    }
    val hasPartners = partnersTotalShare > 0L || loan.hasPartners
    val brandViolet = MaterialTheme.colorScheme.primary

    when (viewMode) {
        LoanViewMode.RECTANGLE -> RectangleLoanCard(
            loan = loan,
            debtorShares = debtorShares,
            usePersianDigits = usePersianDigits,
            compactThousands = compactThousands,
            animatedProgress = animatedProgress,
            daysRemaining = daysRemaining,
            daysToDueThisMonth = daysToDueThisMonth,
            paidYearMonths = paidYearMonths,
            currentYearMonth = currentYearMonth,
            overdueYearMonths = overdueYearMonths,
            loanAccentColor = loanAccentColor,
            partnersTotalShare = partnersTotalShare,
            myShare = myShare,
            hasPartners = hasPartners,
            brandViolet = brandViolet,
            expanded = expanded,
            onToggleExpanded = { expanded = !expanded },
            onTogglePaidThisMonth = onTogglePaidThisMonth,
            onIncrementPaid = onIncrementPaid,
            onDecrementPaid = onDecrementPaid,
            onToggleInstallmentMonth = onToggleInstallmentMonth,
            onEdit = onEdit,
            onDelete = onDelete,
            modifier = modifier
        )

        LoanViewMode.SQUARE -> SquareLoanCard(
            loan = loan,
            usePersianDigits = usePersianDigits,
            compactThousands = compactThousands,
            animatedProgress = animatedProgress,
            daysRemaining = daysRemaining,
            daysToDueThisMonth = daysToDueThisMonth,
            loanAccentColor = loanAccentColor,
            myShare = myShare,
            hasPartners = hasPartners,
            brandViolet = brandViolet,
            paidYearMonths = paidYearMonths,
            currentYearMonth = currentYearMonth,
            overdueYearMonths = overdueYearMonths,
            expanded = expanded,
            onToggleExpanded = { expanded = !expanded },
            onToggleInstallmentMonth = onToggleInstallmentMonth,
            onTogglePaidThisMonth = onTogglePaidThisMonth,
            onEdit = onEdit,
            onDelete = onDelete,
            modifier = modifier
        )

        LoanViewMode.CHART -> ChartLoanCard(
            loan = loan,
            usePersianDigits = usePersianDigits,
            compactThousands = compactThousands,
            animatedProgress = animatedProgress,
            daysRemaining = daysRemaining,
            daysToDueThisMonth = daysToDueThisMonth,
            loanAccentColor = loanAccentColor,
            myShare = myShare,
            hasPartners = hasPartners,
            brandViolet = brandViolet,
            paidYearMonths = paidYearMonths,
            currentYearMonth = currentYearMonth,
            overdueYearMonths = overdueYearMonths,
            expanded = expanded,
            onToggleExpanded = { expanded = !expanded },
            onToggleInstallmentMonth = onToggleInstallmentMonth,
            onTogglePaidThisMonth = onTogglePaidThisMonth,
            onEdit = onEdit,
            onDelete = onDelete,
            modifier = modifier
        )
    }
}
