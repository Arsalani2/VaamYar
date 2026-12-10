package com.aistudio.vamyar.data

import androidx.room.RoomDatabase
import androidx.room.withTransaction
import com.aistudio.vamyar.model.Loan
import com.aistudio.vamyar.model.LoanInstallment
import com.aistudio.vamyar.model.PaymentRecord
import com.aistudio.vamyar.util.ShamsiDate
import com.aistudio.vamyar.util.ShamsiDateHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Manages real per-month installment records (`loan_installments`), their mirrored
 * `payment_records` history, arrears detection, and synchronized `Loan` counters.
 */
internal class InstallmentEngine(
    private val loanDao: LoanDao,
    private val paymentRecordDao: PaymentRecordDao,
    private val database: RoomDatabase,
    private val installmentDaoProvider: () -> LoanInstallmentDao
) {
    private val loanInstallmentDao: LoanInstallmentDao get() = installmentDaoProvider()

    private fun buildPaymentRecord(
        loan: Loan,
        installmentNumber: Int,
        curShamsiFormatted: String
    ) = PaymentRecord(
        loanId = loan.id,
        loanTitle = loan.title,
        installmentNumber = installmentNumber,
        amountPaid = loan.monthlyAmount,
        paymentDateShamsi = curShamsiFormatted
    )

    private suspend fun upsertInstallmentRecord(
        loan: Loan,
        installmentNumber: Int,
        curShamsiFormatted: String
    ) {
        paymentRecordDao.deleteRecordsForInstallment(loan.id, installmentNumber)
        paymentRecordDao.insertRecord(buildPaymentRecord(loan, installmentNumber, curShamsiFormatted))
    }

    suspend fun seedSequentialInstallmentRecords(
        loanId: Long,
        startYear: Int,
        startMonth: Int,
        paidMonths: Int,
        monthlyAmount: Long
    ) {
        for (k in 1..paidMonths.coerceAtLeast(0)) {
            val m = ShamsiDateHelper.installmentMonth(startYear, startMonth, k)
            loanInstallmentDao.insertInstallment(
                LoanInstallment(
                    loanId = loanId,
                    installmentNumber = k,
                    year = m.year,
                    month = m.month,
                    amount = monthlyAmount
                )
            )
        }
    }

    private fun payableInstallmentNumbers(loan: Loan, currentDate: ShamsiDate): Int =
        ShamsiDateHelper.calculateElapsedInstallments(
            loan.startYear, loan.startMonth, loan.dueDay,
            currentDate.year, currentDate.month, currentDate.day,
            loan.totalMonths
        )

    private fun findArrearsMonths(
        loan: Loan,
        currentDate: ShamsiDate,
        existing: List<LoanInstallment>
    ): List<ArrearsMonth> {
        val paidNumbers = existing.map { it.installmentNumber }.toSet()
        val curNumber = ShamsiDateHelper.installmentNumberForMonth(
            loan.startYear, loan.startMonth, currentDate.year, currentDate.month
        )
        val payable = payableInstallmentNumbers(loan, currentDate)
        return (1..payable).filter { it !in paidNumbers && it != curNumber }.map { k ->
            val m = ShamsiDateHelper.installmentMonth(loan.startYear, loan.startMonth, k)
            ArrearsMonth(installmentNumber = k, year = m.year, month = m.month)
        }
    }

    private suspend fun insertInstallmentRecord(
        loan: Loan,
        number: Int,
        year: Int,
        month: Int,
        currentDate: ShamsiDate
    ) {
        loanInstallmentDao.insertInstallment(
            LoanInstallment(
                loanId = loan.id,
                installmentNumber = number,
                year = year,
                month = month,
                amount = loan.monthlyAmount,
                paidAtTimestamp = System.currentTimeMillis(),
                paidDateShamsi = currentDate.formatted()
            )
        )
        upsertInstallmentRecord(loan, number, currentDate.formatted())
    }

    private suspend fun removeInstallmentRecord(loan: Loan, number: Int, year: Int, month: Int) {
        loanInstallmentDao.deleteByLoanAndMonth(loan.id, year, month)
        paymentRecordDao.deleteRecordsForInstallment(loan.id, number)
    }

    suspend fun reconcileInstallments(
        loan: Loan,
        targetYearMonths: Set<Pair<Int, Int>>,
        currentDate: ShamsiDate
    ) {
        val target = targetYearMonths.mapNotNull { (y, m) ->
            val n = ShamsiDateHelper.installmentNumberForMonth(loan.startYear, loan.startMonth, y, m)
            if (n != null && n in 1..loan.totalMonths) y to m else null
        }.toSet()
        val existing = loanInstallmentDao.getInstallmentsForLoanOnce(loan.id)
        val existingKeys = existing.map { it.year to it.month }.toSet()
        target.filter { it !in existingKeys }.forEach { (y, m) ->
            val n = ShamsiDateHelper.installmentNumberForMonth(loan.startYear, loan.startMonth, y, m)
                ?: return@forEach
            insertInstallmentRecord(loan, n, y, m, currentDate)
        }
        existing.filter { (it.year to it.month) !in target }.forEach {
            removeInstallmentRecord(loan, it.installmentNumber, it.year, it.month)
        }
        syncLoanCountersFromRecords(loan, currentDate)
    }

    suspend fun syncLoanCountersFromRecords(loan: Loan, currentDate: ShamsiDate) {
        val records = loanInstallmentDao.getInstallmentsForLoanOnce(loan.id)
        val paid = records.size
        val completed = paid >= loan.totalMonths
        val currentPaid = completed ||
            records.any { it.year == currentDate.year && it.month == currentDate.month }
        if (loan.paidMonths != paid || loan.isCurrentMonthPaid != currentPaid) {
            loanDao.updateLoan(
                loan.copy(paidMonths = paid, isCurrentMonthPaid = currentPaid)
            )
        }
    }

    suspend fun syncAllLoansForDate(currentDate: ShamsiDate) = withContext(Dispatchers.IO) {
        database.withTransaction {
            val loans = loanDao.getAllLoansOnce()
            val installmentsByLoan = loanInstallmentDao.getAllInstallmentsOnce().groupBy { it.loanId }
            for (loan in loans) {
                val records = installmentsByLoan[loan.id].orEmpty()
                val paid = records.size
                val completed = paid >= loan.totalMonths
                val currentPaid = completed ||
                    records.any { it.year == currentDate.year && it.month == currentDate.month }
                if (loan.paidMonths != paid || loan.isCurrentMonthPaid != currentPaid) {
                    loanDao.updateLoan(
                        loan.copy(paidMonths = paid, isCurrentMonthPaid = currentPaid)
                    )
                }
            }
        }
    }

    suspend fun payCurrentMonthSmart(loan: Loan, currentDate: ShamsiDate): CurrentMonthPayOutcome =
        withContext(Dispatchers.IO) {
            database.withTransaction {
                val current = loanDao.getLoanByIdOnce(loan.id)
                    ?: return@withTransaction CurrentMonthPayOutcome.Noop
                if (current.isCompleted && current.isCurrentMonthPaid) {
                    return@withTransaction CurrentMonthPayOutcome.Noop
                }
                val existing = loanInstallmentDao.getInstallmentsForLoanOnce(current.id)
                if (existing.any { it.year == currentDate.year && it.month == currentDate.month }) {
                    val number = ShamsiDateHelper.installmentNumberForMonth(
                        current.startYear, current.startMonth, currentDate.year, currentDate.month
                    ) ?: return@withTransaction CurrentMonthPayOutcome.Noop
                    removeInstallmentRecord(current, number, currentDate.year, currentDate.month)
                    syncLoanCountersFromRecords(current, currentDate)
                    CurrentMonthPayOutcome.Unpaid
                } else {
                    val number = ShamsiDateHelper.installmentNumberForMonth(
                        current.startYear, current.startMonth, currentDate.year, currentDate.month
                    )
                    if (number == null || number > current.totalMonths) {
                        return@withTransaction CurrentMonthPayOutcome.Noop
                    }
                    val arrears = findArrearsMonths(current, currentDate, existing)
                    if (arrears.isEmpty()) {
                        insertInstallmentRecord(current, number, currentDate.year, currentDate.month, currentDate)
                        syncLoanCountersFromRecords(current, currentDate)
                        CurrentMonthPayOutcome.PaidDirect
                    } else {
                        CurrentMonthPayOutcome.NeedsArrearsChoice(arrears)
                    }
                }
            }
        }

    suspend fun payInstallmentMonth(loan: Loan, year: Int, month: Int, currentDate: ShamsiDate) =
        withContext(Dispatchers.IO) {
            database.withTransaction<Unit> {
                val current = loanDao.getLoanByIdOnce(loan.id) ?: return@withTransaction
                val number = ShamsiDateHelper.installmentNumberForMonth(
                    current.startYear, current.startMonth, year, month
                ) ?: return@withTransaction
                if (number > current.totalMonths) return@withTransaction
                val already = loanInstallmentDao.getInstallmentsForLoanOnce(current.id)
                    .any { it.year == year && it.month == month }
                if (!already) {
                    insertInstallmentRecord(current, number, year, month, currentDate)
                    syncLoanCountersFromRecords(current, currentDate)
                }
            }
        }

    suspend fun payArrearsAndCurrentMonth(loan: Loan, currentDate: ShamsiDate) =
        withContext(Dispatchers.IO) {
            database.withTransaction<Unit> {
                val current = loanDao.getLoanByIdOnce(loan.id) ?: return@withTransaction
                val existing = loanInstallmentDao.getInstallmentsForLoanOnce(current.id)
                findArrearsMonths(current, currentDate, existing).forEach { ar ->
                    insertInstallmentRecord(current, ar.installmentNumber, ar.year, ar.month, currentDate)
                }
                val curNumber = ShamsiDateHelper.installmentNumberForMonth(
                    current.startYear, current.startMonth, currentDate.year, currentDate.month
                )
                val currentMissing = existing.none {
                    it.year == currentDate.year && it.month == currentDate.month
                }
                if (curNumber != null && curNumber <= current.totalMonths && currentMissing) {
                    insertInstallmentRecord(current, curNumber, currentDate.year, currentDate.month, currentDate)
                }
                syncLoanCountersFromRecords(current, currentDate)
            }
        }

    suspend fun toggleInstallmentMonth(
        loan: Loan,
        year: Int,
        month: Int,
        currentDate: ShamsiDate
    ) = withContext(Dispatchers.IO) {
        database.withTransaction<Unit> {
            val current = loanDao.getLoanByIdOnce(loan.id) ?: return@withTransaction
            val number = ShamsiDateHelper.installmentNumberForMonth(
                current.startYear, current.startMonth, year, month
            ) ?: return@withTransaction
            if (number > current.totalMonths) return@withTransaction
            val already = loanInstallmentDao.getInstallmentsForLoanOnce(current.id)
                .any { it.year == year && it.month == month }
            if (already) {
                removeInstallmentRecord(current, number, year, month)
            } else {
                insertInstallmentRecord(current, number, year, month, currentDate)
            }
            syncLoanCountersFromRecords(current, currentDate)
        }
    }

    suspend fun recordInstallmentPayment(
        loan: Loan,
        isIncrement: Boolean,
        currentDate: ShamsiDate
    ) = withContext(Dispatchers.IO) {
        database.withTransaction<Unit> {
            val current = loanDao.getLoanByIdOnce(loan.id) ?: return@withTransaction
            val existing = loanInstallmentDao.getInstallmentsForLoanOnce(current.id)
                .sortedBy { it.installmentNumber }
            if (isIncrement) {
                val paidNumbers = existing.map { it.installmentNumber }.toSet()
                val next = (1..current.totalMonths).firstOrNull { it !in paidNumbers }
                if (next != null) {
                    val m = ShamsiDateHelper.installmentMonth(current.startYear, current.startMonth, next)
                    insertInstallmentRecord(current, next, m.year, m.month, currentDate)
                }
            } else {
                existing.lastOrNull()?.let { last ->
                    removeInstallmentRecord(current, last.installmentNumber, last.year, last.month)
                }
            }
            syncLoanCountersFromRecords(current, currentDate)
        }
    }
}
