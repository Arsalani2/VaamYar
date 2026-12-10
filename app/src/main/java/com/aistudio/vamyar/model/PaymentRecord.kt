package com.aistudio.vamyar.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "payment_records",
    indices = [
        Index("loanId"),
        Index(value = ["loanId", "installmentNumber"])
    ]
)
data class PaymentRecord(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val loanId: Long,
    val loanTitle: String,
    val installmentNumber: Int,
    val amountPaid: Long,
    val paymentDateShamsi: String,
    val timestamp: Long = System.currentTimeMillis()
)
