package com.aistudio.vamyar.domain

import com.aistudio.vamyar.model.DebtorShare
import com.aistudio.vamyar.model.Loan
import com.aistudio.vamyar.model.LoanInstallment
import com.aistudio.vamyar.model.LoanShareCalculator
import com.aistudio.vamyar.ui.FinancialOverview
import com.aistudio.vamyar.ui.PersonReceivableSummary
import com.aistudio.vamyar.util.LiquidityForecast
import com.aistudio.vamyar.util.LiquidityLoanInput
import com.aistudio.vamyar.util.LiquidityPaidRecord
import com.aistudio.vamyar.util.PersianNameNormalizer
import com.aistudio.vamyar.util.ShamsiDate
import com.aistudio.vamyar.util.computeLiquidityForecast

/**
 * Pure, O(N + M) financial calculations extracted from MainViewModel.
 * All callers pass pre-grouped maps to avoid repeated O(N * M) scans.
 */
object FinancialCalculator {

    fun computeUserShareForLoan(
        loan: Loan,
        loanShares: List<DebtorShare>,
        activeUser: String,
        primaryUserName: String = activeUser
    ): Long {
        val isPrimary = PersianNameNormalizer.namesMatch(activeUser, primaryUserName)
        return if (isPrimary) {
            LoanShareCalculator.computeMyShare(loan, loanShares)
        } else {
            val userDebtorShare = loanShares.find { PersianNameNormalizer.namesMatch(it.personName, activeUser) }
            userDebtorShare?.shareAmount ?: 0L
        }
    }

    fun computeFinancialOverview(
        loans: List<Loan>,
        shares: List<DebtorShare>,
        sharesByLoanId: Map<Long, List<DebtorShare>>,
        activeUserName: String
    ): FinancialOverview {
        val activeLoans = loans.filter { !it.isCompleted }
        val activeLoanIds = activeLoans.mapTo(HashSet(activeLoans.size)) { it.id }

        var totalMonthlyDue = 0L
        var userMonthlyShare = 0L
        var userPaidThisMonth = 0L
        var totalDebtRemaining = 0L
        var userDebtRemaining = 0L

        for (loan in activeLoans) {
            val loanShares = sharesByLoanId[loan.id].orEmpty()
            val myShare = computeUserShareForLoan(loan, loanShares, activeUserName, activeUserName)
            totalMonthlyDue += loan.monthlyAmount
            userMonthlyShare += myShare
            if (loan.isCurrentMonthPaid) {
                userPaidThisMonth += myShare
            }
            totalDebtRemaining += loan.remainingTotalDebt
            userDebtRemaining += loan.remainingMonths.toLong() * myShare
        }

        val userUnpaidRemainingThisMonth = (userMonthlyShare - userPaidThisMonth).coerceAtLeast(0L)

        var othersMonthlyReceivables = 0L
        var othersReceivedThisMonth = 0L
        for (share in shares) {
            if (share.loanId in activeLoanIds && !PersianNameNormalizer.namesMatch(share.personName, activeUserName)) {
                othersMonthlyReceivables += share.shareAmount
                if (share.isPaidForCurrentMonth) {
                    othersReceivedThisMonth += share.shareAmount
                }
            }
        }
        val othersRemainingUnpaid = (othersMonthlyReceivables - othersReceivedThisMonth).coerceAtLeast(0L)

        var totalPaidSoFar = 0L
        var totalAmountAll = 0L
        var completedLoansCount = 0
        for (loan in loans) {
            totalPaidSoFar += loan.totalPaidAmount
            totalAmountAll += loan.totalLoanAmount
            if (loan.isCompleted) completedLoansCount++
        }

        val overallProgress = if (totalAmountAll > 0L) {
            (totalPaidSoFar.toFloat() / totalAmountAll).coerceIn(0f, 1f)
        } else {
            0f
        }

        return FinancialOverview(
            activeUserName = activeUserName,
            totalMonthlyDue = totalMonthlyDue,
            primaryUserMonthlyShare = userMonthlyShare,
            primaryUserPaidThisMonth = userPaidThisMonth,
            primaryUserUnpaidRemainingThisMonth = userUnpaidRemainingThisMonth,
            othersMonthlyReceivables = othersMonthlyReceivables,
            othersReceivedThisMonth = othersReceivedThisMonth,
            othersRemainingUnpaid = othersRemainingUnpaid,
            totalDebtRemaining = totalDebtRemaining,
            primaryUserDebtRemaining = userDebtRemaining,
            totalPaidSoFar = totalPaidSoFar,
            overallProgress = overallProgress,
            activeLoansCount = activeLoans.size,
            completedLoansCount = completedLoansCount,
            totalLoansCount = loans.size
        )
    }

    fun computePersonSummaries(
        loans: List<Loan>,
        shares: List<DebtorShare>,
        activeUserName: String
    ): List<PersonReceivableSummary> {
        val activeLoanIds = loans.asSequence().filter { !it.isCompleted }.mapTo(HashSet()) { it.id }
        val otherShares = shares.filter {
            it.loanId in activeLoanIds && !PersianNameNormalizer.namesMatch(it.personName, activeUserName)
        }
        return otherShares
            .groupBy { PersianNameNormalizer.canonicalName(it.personName) }
            .map { (person, personShares) ->
                val totalShare = personShares.sumOf { it.shareAmount }
                val paidThisMonth = personShares.filter { it.isPaidForCurrentMonth }.sumOf { it.shareAmount }
                val remainingUnpaid = (totalShare - paidThisMonth).coerceAtLeast(0L)
                PersonReceivableSummary(
                    personName = person,
                    totalMonthlyShare = totalShare,
                    paidThisMonth = paidThisMonth,
                    remainingUnpaidThisMonth = remainingUnpaid,
                    loansCount = personShares.size,
                    isAllPaidCurrentMonth = personShares.all { it.isPaidForCurrentMonth },
                    shares = personShares
                )
            }
            .sortedByDescending { it.remainingUnpaidThisMonth }
    }

    fun buildLiquidityForecast(
        loans: List<Loan>,
        sharesByLoanId: Map<Long, List<DebtorShare>>,
        installments: List<LoanInstallment>,
        activeUserName: String,
        curDate: ShamsiDate
    ): LiquidityForecast {
        val myShareByLoan = loans.associate { loan ->
            loan.id to computeUserShareForLoan(
                loan,
                sharesByLoanId[loan.id].orEmpty(),
                activeUserName,
                activeUserName
            )
        }
        val activeInputs = loans
            .filter { !it.isCompleted && !it.isArchived }
            .map { loan ->
                LiquidityLoanInput(
                    loanId = loan.id,
                    startYear = loan.startYear,
                    startMonth = loan.startMonth,
                    totalMonths = loan.totalMonths,
                    myMonthlyShare = myShareByLoan[loan.id] ?: 0L
                )
            }
        val paidMonthsByLoan = installments
            .groupBy({ it.loanId }, { it.year to it.month })
            .mapValues { entry -> entry.value.toSet() }

        return computeLiquidityForecast(
            currentYear = curDate.year,
            currentMonth = curDate.month,
            loans = activeInputs,
            paidMonthsByLoan = paidMonthsByLoan,
            myShareByLoan = myShareByLoan,
            paidRecords = installments.map {
                LiquidityPaidRecord(loanId = it.loanId, year = it.year, month = it.month)
            }
        )
    }
}
