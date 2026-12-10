package com.aistudio.vamyar.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.aistudio.vamyar.model.LoanInstallment
import kotlinx.coroutines.flow.Flow

@Dao
interface LoanInstallmentDao {

    @Query("SELECT * FROM loan_installments ORDER BY loanId ASC, installmentNumber ASC")
    fun getAllInstallments(): Flow<List<LoanInstallment>>

    @Query("SELECT * FROM loan_installments ORDER BY loanId ASC, installmentNumber ASC")
    suspend fun getAllInstallmentsOnce(): List<LoanInstallment>

    @Query("SELECT * FROM loan_installments WHERE loanId = :loanId ORDER BY installmentNumber ASC")
    suspend fun getInstallmentsForLoanOnce(loanId: Long): List<LoanInstallment>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertInstallment(installment: LoanInstallment): Long

    @Query("DELETE FROM loan_installments WHERE loanId = :loanId AND year = :year AND month = :month")
    suspend fun deleteByLoanAndMonth(loanId: Long, year: Int, month: Int)

    @Query("DELETE FROM loan_installments WHERE loanId = :loanId")
    suspend fun deleteInstallmentsForLoan(loanId: Long)

    @Query("DELETE FROM loan_installments WHERE loanId = :loanId AND installmentNumber > :maxInstallment")
    suspend fun deleteInstallmentsAboveNumber(loanId: Long, maxInstallment: Int)

    @Query("DELETE FROM loan_installments")
    suspend fun clearAllInstallments()
}
