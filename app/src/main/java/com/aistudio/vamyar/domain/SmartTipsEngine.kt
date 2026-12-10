package com.aistudio.vamyar.domain

import com.aistudio.vamyar.model.DebtorShare
import com.aistudio.vamyar.model.Loan
import com.aistudio.vamyar.ui.SmartFinancialTip
import com.aistudio.vamyar.ui.TipType
import com.aistudio.vamyar.util.LiquidityForecast
import com.aistudio.vamyar.util.NumberFormatter
import com.aistudio.vamyar.util.PersianNameNormalizer
import com.aistudio.vamyar.util.ShamsiDate
import com.aistudio.vamyar.util.ShamsiDateHelper

/**
 * Pure smart financial advisor tip generator.
 * Fixes:
 * - Excludes shares belonging to completed loans from overdue collection tips.
 * - Groups debtor shares by PersianNameNormalizer.canonicalName instead of raw personName.
 * - Uses pre-grouped sharesByLoanId for O(N + M) performance.
 */
object SmartTipsEngine {

    fun generateTips(
        loans: List<Loan>,
        shares: List<DebtorShare>,
        sharesByLoanId: Map<Long, List<DebtorShare>>,
        activeUserName: String,
        curDate: ShamsiDate,
        usePersian: Boolean,
        compact: Boolean,
        forecast: LiquidityForecast?
    ): List<SmartFinancialTip> {
        val tips = mutableListOf<SmartFinancialTip>()
        val activeLoans = loans.filter { !it.isCompleted }
        val activeLoanIds = activeLoans.mapTo(HashSet(activeLoans.size)) { it.id }

        // 1. Next upcoming unpaid loan
        val unpaidLoans = activeLoans.filter { !it.isCurrentMonthPaid }.sortedBy { it.dueDay }
        if (unpaidLoans.isNotEmpty()) {
            val nextLoan = unpaidLoans.first()
            val shareAmount = FinancialCalculator.computeUserShareForLoan(
                nextLoan,
                sharesByLoanId[nextLoan.id].orEmpty(),
                activeUserName
            )
            val formattedShare = NumberFormatter.formatPrice(shareAmount, usePersian = usePersian, compactThousands = compact)
            val dueDayFormatted = NumberFormatter.formatNumber(nextLoan.dueDay, usePersian)
            val daysThisMonth = ShamsiDateHelper.daysUntilDueThisMonth(nextLoan.dueDay, curDate)

            val timingText = when {
                daysThisMonth == 0 -> "امروز موعد پرداخت است!"
                daysThisMonth > 0 -> "${NumberFormatter.formatNumber(daysThisMonth, usePersian)} روز دیگر"
                else -> "موعد این ماه ${NumberFormatter.formatNumber(-daysThisMonth, usePersian)} روز سپری شده است"
            }

            tips.add(
                SmartFinancialTip(
                    title = "سررسید پیش‌رو: ${nextLoan.title}",
                    description = "روز ${dueDayFormatted}ام هر ماه ($timingText) • سهم ${activeUserName}: ${formattedShare}.",
                    type = TipType.URGENT_DUE
                )
            )
        }

        // 2. Collection reminder (only active/uncompleted loans, canonicalized debtor names)
        val unpaidShares = shares.filter {
            it.loanId in activeLoanIds &&
                !PersianNameNormalizer.namesMatch(it.personName, activeUserName) &&
                !it.isPaidForCurrentMonth
        }
        if (unpaidShares.isNotEmpty()) {
            val totalPending = unpaidShares.sumOf { it.shareAmount }
            val formattedPending = NumberFormatter.formatPrice(totalPending, usePersian = usePersian, compactThousands = compact)
            val topDebtor = unpaidShares
                .groupBy { PersianNameNormalizer.canonicalName(it.personName) }
                .maxByOrNull { it.value.sumOf { s -> s.shareAmount } }
            val topDebtorName = topDebtor?.key ?: "شرکا"
            val topDebtorAmount = topDebtor?.value?.sumOf { it.shareAmount } ?: 0L
            val formattedTopAmount = NumberFormatter.formatPrice(topDebtorAmount, usePersian = usePersian, compactThousands = compact)

            tips.add(
                SmartFinancialTip(
                    title = "پیگیری مطالبات معوق این ماه",
                    description = "مجموعاً ${formattedPending} از شرکا دریافت نشده است • بیشترین سهم مربوط به ${topDebtorName} با مبلغ ${formattedTopAmount} است.",
                    type = TipType.COLLECTION_REMINDER,
                    actionText = "ارسال یادآوری"
                )
            )
        }

        // 3. Snowball early payoff strategy
        val quickestPayoffLoan = activeLoans.minByOrNull { it.remainingMonths }
        if (quickestPayoffLoan != null && quickestPayoffLoan.remainingMonths <= 6) {
            val shareAmount = FinancialCalculator.computeUserShareForLoan(
                quickestPayoffLoan,
                sharesByLoanId[quickestPayoffLoan.id].orEmpty(),
                activeUserName
            )
            val formattedShare = NumberFormatter.formatPrice(shareAmount, usePersian = usePersian, compactThousands = compact)
            val monthsFormatted = NumberFormatter.formatNumber(quickestPayoffLoan.remainingMonths, usePersian)

            tips.add(
                SmartFinancialTip(
                    title = "استراتژی تسویه زودهنگام: ${quickestPayoffLoan.title}",
                    description = "تنها ${monthsFormatted} قسط از این وام باقی مانده است • با تسویه آن، ماهانه ${formattedShare} از تعهدات شما آزاد می‌شود.",
                    type = TipType.SNOWBALL_PAYOFF
                )
            )
        }

        // 4. Cashflow balance (first half vs second half of the month)
        if (activeLoans.isNotEmpty()) {
            var firstHalfAmount = 0L
            var secondHalfAmount = 0L
            for (loan in activeLoans) {
                val share = FinancialCalculator.computeUserShareForLoan(
                    loan,
                    sharesByLoanId[loan.id].orEmpty(),
                    activeUserName
                )
                if (loan.dueDay <= 15) firstHalfAmount += share else secondHalfAmount += share
            }
            val formattedFirstHalf = NumberFormatter.formatPrice(firstHalfAmount, usePersian = usePersian, compactThousands = compact)
            val formattedSecondHalf = NumberFormatter.formatPrice(secondHalfAmount, usePersian = usePersian, compactThousands = compact)

            tips.add(
                SmartFinancialTip(
                    title = "توزیع بار مالی نقدینگی در ماه",
                    description = "نیمه اول ماه (روز ۱ تا ۱۵): ${formattedFirstHalf} • نیمه دوم ماه (روز ۱۶ تا ۳۱): ${formattedSecondHalf}.",
                    type = TipType.LIQUIDITY_PLAN
                )
            )
        }

        // 5. Liquidity forecast summary
        if (forecast != null && activeLoans.isNotEmpty()) {
            val f3 = NumberFormatter.formatPrice(forecast.next3MonthsTotal, usePersian = usePersian, compactThousands = compact)
            val f6 = NumberFormatter.formatPrice(forecast.next6MonthsTotal, usePersian = usePersian, compactThousands = compact)
            tips.add(
                SmartFinancialTip(
                    title = "پیش‌بینی نقدینگی",
                    description = "اقساط سهم شما: ۳ ماه آینده $f3 • ۶ ماه آینده $f6.",
                    type = TipType.LIQUIDITY_FORECAST,
                    actionText = "جدول ماه‌ها"
                )
            )
        }

        return tips
    }
}
