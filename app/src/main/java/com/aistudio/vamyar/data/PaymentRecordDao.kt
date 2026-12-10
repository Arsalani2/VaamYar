package com.aistudio.vamyar.data

import androidx.room.*
import com.aistudio.vamyar.model.PaymentRecord
import kotlinx.coroutines.flow.Flow

@Dao
interface PaymentRecordDao {
    @Query("SELECT * FROM payment_records ORDER BY timestamp DESC")
    fun getAllRecords(): Flow<List<PaymentRecord>>

    @Query("SELECT * FROM payment_records ORDER BY timestamp DESC")
    suspend fun getAllRecordsOnce(): List<PaymentRecord>

    @Query("SELECT * FROM payment_records WHERE loanId = :loanId ORDER BY installmentNumber DESC")
    fun getRecordsForLoan(loanId: Long): Flow<List<PaymentRecord>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecord(record: PaymentRecord): Long

    @Delete
    suspend fun deleteRecord(record: PaymentRecord)

    @Query("DELETE FROM payment_records WHERE loanId = :loanId AND installmentNumber = :installmentNumber")
    suspend fun deleteRecordsForInstallment(loanId: Long, installmentNumber: Int)

    @Query("DELETE FROM payment_records WHERE loanId = :loanId AND installmentNumber > :maxInstallment")
    suspend fun deleteRecordsAboveInstallment(loanId: Long, maxInstallment: Int)

    @Query("DELETE FROM payment_records WHERE loanId = :loanId")
    suspend fun deleteRecordsForLoan(loanId: Long)

    @Query("DELETE FROM payment_records")
    suspend fun clearAllRecords()
}
