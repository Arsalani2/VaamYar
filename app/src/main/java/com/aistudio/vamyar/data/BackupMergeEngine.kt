package com.aistudio.vamyar.data

import androidx.room.RoomDatabase
import androidx.room.withTransaction
import com.aistudio.vamyar.model.DebtorShare
import com.aistudio.vamyar.model.Loan
import com.aistudio.vamyar.model.LoanInstallment
import com.aistudio.vamyar.model.PaymentRecord
import com.aistudio.vamyar.model.UserProfile
import com.aistudio.vamyar.util.AppPreferences
import com.aistudio.vamyar.util.LoanIconHelper
import com.aistudio.vamyar.util.PersianNameNormalizer
import com.aistudio.vamyar.util.PublicId
import com.aistudio.vamyar.util.ShamsiDateHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Handles atomic full-snapshot restore and idempotent backup merge operations.
 */
internal class BackupMergeEngine(
    private val loanDao: LoanDao,
    private val debtorShareDao: DebtorShareDao,
    private val paymentRecordDao: PaymentRecordDao,
    private val userProfileDao: UserProfileDao,
    private val database: RoomDatabase,
    private val appPreferences: AppPreferences,
    private val installmentEngine: InstallmentEngine,
    private val installmentDaoProvider: () -> LoanInstallmentDao,
    private val uniqueUserPublicId: suspend () -> String,
    private val uniqueLoanPublicId: suspend () -> String,
    private val uniqueSharePublicId: suspend () -> String,
    private val resolveOwnerPublicId: (String, List<UserProfile>) -> String
) {
    private val loanInstallmentDao: LoanInstallmentDao get() = installmentDaoProvider()

    suspend fun restoreDatabaseSnapshot(
        users: List<UserProfile>,
        loans: List<Loan>,
        shares: List<DebtorShare>,
        records: List<PaymentRecord>,
        installments: List<LoanInstallment> = emptyList(),
        iconPaths: Map<Long, String> = emptyMap()
    ) = withContext(Dispatchers.IO) {
        val importedIconPaths = loans.mapNotNull { it.customIconPath?.takeIf(String::isNotBlank) }.toSet()
        val staleIconPaths = loanDao.getLoansWithCustomIcon()
            .mapNotNull { it.customIconPath }
            .filterNot { it in importedIconPaths }

        database.withTransaction {
            loanDao.clearAllLoans()
            debtorShareDao.clearAllShares()
            paymentRecordDao.clearAllRecords()
            userProfileDao.clearAllUsers()
            loanInstallmentDao.clearAllInstallments()

            val preparedUsers = users.map {
                it.copy(
                    name = PersianNameNormalizer.canonicalName(it.name),
                    publicId = if (PublicId.isValidUserId(it.publicId)) it.publicId else uniqueUserPublicId()
                )
            }
            preparedUsers.forEach { userProfileDao.insertUser(it) }

            loans.forEach {
                loanDao.insertLoan(
                    it.copy(
                        publicId = if (PublicId.isValidLoanId(it.publicId)) it.publicId else uniqueLoanPublicId(),
                        customIconPath = iconPaths[it.id]
                            ?: it.customIconPath?.takeIf { p -> p.isNotBlank() && File(p).exists() }
                    )
                )
            }
            shares.forEach {
                val canonicalName = PersianNameNormalizer.canonicalName(it.personName)
                debtorShareDao.insertShare(
                    it.copy(
                        personName = canonicalName,
                        publicId = if (PublicId.isValidShareId(it.publicId)) it.publicId else uniqueSharePublicId(),
                        ownerPublicId = it.ownerPublicId.takeIf(String::isNotBlank)
                            ?: resolveOwnerPublicId(canonicalName, preparedUsers)
                    )
                )
            }
            records.forEach { paymentRecordDao.insertRecord(it) }

            val validRestoredLoanIds = loans.map { it.id }.toSet()
            val sanitizedRestoreInstallments = installments.filter {
                it.loanId in validRestoredLoanIds
            }
            if (sanitizedRestoreInstallments.isNotEmpty()) {
                sanitizedRestoreInstallments.forEach { loanInstallmentDao.insertInstallment(it) }
            } else {
                loans.forEach { l ->
                    installmentEngine.seedSequentialInstallmentRecords(
                        loanId = l.id,
                        startYear = l.startYear,
                        startMonth = l.startMonth,
                        paidMonths = l.paidMonths.coerceIn(0, l.totalMonths),
                        monthlyAmount = l.monthlyAmount
                    )
                }
            }
        }
        staleIconPaths.forEach { LoanIconHelper.deleteCustomIconFile(it) }
    }

    suspend fun mergeFromBackup(
        users: List<UserProfile>,
        loans: List<Loan>,
        shares: List<DebtorShare>,
        records: List<PaymentRecord>,
        installments: List<LoanInstallment> = emptyList(),
        iconPaths: Map<Long, String> = emptyMap(),
        updateDuplicates: Boolean
    ): LoanRepository.MergeSummary = withContext(Dispatchers.IO) {
        database.withTransaction {
            var existingUsers = userProfileDao.getAllUsersOnce()
            val existingLoans = loanDao.getAllLoansOnce()
            val existingShares = debtorShareDao.getAllSharesOnce()
            val hasLocalPrimary = existingUsers.any { it.isPrimary }

            var newUsers = 0; var updatedUsers = 0; var skippedUsers = 0
            var newLoans = 0; var updatedLoans = 0; var skippedLoans = 0
            var newShares = 0; var updatedShares = 0; var skippedShares = 0

            // 1) Users
            for (u in users) {
                val canonicalName = PersianNameNormalizer.canonicalName(u.name)
                val matched = matchExistingUser(u, existingUsers)
                if (matched != null) {
                    if (updateDuplicates) {
                        userProfileDao.updateUser(
                            matched.copy(
                                name = canonicalName,
                                notes = u.notes,
                                avatarColorHex = u.avatarColorHex
                            )
                        )
                        updatedUsers++
                    } else {
                        skippedUsers++
                    }
                } else {
                    val newUserPublicId = if (PublicId.isValidUserId(u.publicId)) u.publicId else uniqueUserPublicId()
                    val newUserIsPrimary = if (hasLocalPrimary) false else u.isPrimary
                    val insertedUserId = userProfileDao.insertUser(
                        u.copy(
                            id = 0L,
                            name = canonicalName,
                            publicId = newUserPublicId,
                            isPrimary = newUserIsPrimary
                        )
                    )
                    existingUsers = existingUsers + u.copy(
                        id = insertedUserId,
                        name = canonicalName,
                        publicId = newUserPublicId,
                        isPrimary = newUserIsPrimary
                    )
                    newUsers++
                }
            }

            val mergedUsers = userProfileDao.getAllUsersOnce()
            if (mergedUsers.isNotEmpty() && mergedUsers.none { it.isPrimary }) {
                userProfileDao.setPrimaryUser(mergedUsers.first().id)
            }

            // 2) Loans
            val backupLoanIdToLocal = mutableMapOf<Long, Long>()
            val updatedLoanBackupIds = mutableSetOf<Long>()
            val newLoanBackupIds = mutableSetOf<Long>()
            for (l in loans) {
                val matched = matchExistingLoan(l, existingLoans)
                if (matched != null) {
                    backupLoanIdToLocal[l.id] = matched.id
                    if (updateDuplicates) {
                        loanDao.updateLoan(
                            matched.copy(
                                title = l.title,
                                dueDay = l.dueDay,
                                monthlyAmount = l.monthlyAmount,
                                totalMonths = l.totalMonths,
                                paidMonths = l.paidMonths.coerceIn(0, l.totalMonths),
                                startYear = l.startYear,
                                startMonth = l.startMonth,
                                endYear = l.endYear,
                                endMonth = l.endMonth,
                                category = l.category,
                                colorHex = l.colorHex,
                                notes = l.notes,
                                myShareAmount = l.myShareAmount,
                                hasPartners = l.hasPartners,
                                isArchived = l.isArchived,
                                isCurrentMonthPaid = l.isCurrentMonthPaid,
                                iconName = l.iconName,
                                iconShape = l.iconShape,
                                customIconPath = iconPaths[l.id] ?: matched.customIconPath
                            )
                        )
                        updatedLoanBackupIds.add(l.id)
                        updatedLoans++
                    } else {
                        skippedLoans++
                    }
                } else {
                    val newId = loanDao.insertLoan(
                        l.copy(
                            id = 0L,
                            publicId = if (PublicId.isValidLoanId(l.publicId)) l.publicId else uniqueLoanPublicId(),
                            customIconPath = iconPaths[l.id]
                        )
                    )
                    backupLoanIdToLocal[l.id] = newId
                    newLoanBackupIds.add(l.id)
                    newLoans++
                }
            }

            // 3) Installments & PaymentRecords (pre-grouped for O(N+M))
            val installmentsByBackupLoanId = installments.groupBy { it.loanId }
            val recordsByBackupLoanId = records.groupBy { it.loanId }
            val currentShamsi = ShamsiDateHelper.getEffectiveShamsiDate(appPreferences)
            for (l in loans) {
                val localId = backupLoanIdToLocal[l.id] ?: continue
                val isUpdated = l.id in updatedLoanBackupIds
                val isNew = l.id in newLoanBackupIds
                if (!isUpdated && !isNew) continue
                val loanInstallments = installmentsByBackupLoanId[l.id].orEmpty()
                if (isUpdated) {
                    loanInstallmentDao.deleteInstallmentsForLoan(localId)
                    paymentRecordDao.deleteRecordsForLoan(localId)
                }
                if (loanInstallments.isNotEmpty()) {
                    loanInstallments.forEach {
                        loanInstallmentDao.insertInstallment(it.copy(id = 0L, loanId = localId))
                    }
                } else {
                    installmentEngine.seedSequentialInstallmentRecords(
                        loanId = localId,
                        startYear = l.startYear,
                        startMonth = l.startMonth,
                        paidMonths = l.paidMonths.coerceIn(0, l.totalMonths),
                        monthlyAmount = l.monthlyAmount
                    )
                }
                recordsByBackupLoanId[l.id].orEmpty().forEach {
                    paymentRecordDao.insertRecord(it.copy(id = 0L, loanId = localId))
                }
                loanDao.getLoanByIdOnce(localId)?.let {
                    installmentEngine.syncLoanCountersFromRecords(it, currentShamsi)
                }
            }

            // 4) Shares
            val mergedUsersForShares = userProfileDao.getAllUsersOnce()
            for (s in shares) {
                val localLoanId = backupLoanIdToLocal[s.loanId] ?: run { skippedShares++; continue }
                val canonicalName = PersianNameNormalizer.canonicalName(s.personName)
                val matched = matchExistingShare(s, existingShares, localLoanId)
                if (matched != null) {
                    if (updateDuplicates) {
                        debtorShareDao.updateShare(
                            matched.copy(
                                loanId = localLoanId,
                                loanTitle = s.loanTitle,
                                personName = canonicalName,
                                shareAmount = s.shareAmount,
                                dueDay = s.dueDay,
                                isPaidForCurrentMonth = s.isPaidForCurrentMonth,
                                lastPaidMonthName = s.lastPaidMonthName,
                                shareDescription = s.shareDescription,
                                ownerPublicId = s.ownerPublicId.takeIf { it.isNotBlank() }
                                    ?: resolveOwnerPublicId(canonicalName, mergedUsersForShares)
                            )
                        )
                        updatedShares++
                    } else {
                        skippedShares++
                    }
                } else {
                    debtorShareDao.insertShare(
                        s.copy(
                            id = 0L,
                            loanId = localLoanId,
                            personName = canonicalName,
                            publicId = if (PublicId.isValidShareId(s.publicId)) s.publicId else uniqueSharePublicId(),
                            ownerPublicId = s.ownerPublicId.takeIf { it.isNotBlank() }
                                ?: resolveOwnerPublicId(canonicalName, mergedUsersForShares)
                        )
                    )
                    newShares++
                }
            }

            LoanRepository.MergeSummary(
                newUsers = newUsers, updatedUsers = updatedUsers, skippedUsers = skippedUsers,
                newLoans = newLoans, updatedLoans = updatedLoans, skippedLoans = skippedLoans,
                newShares = newShares, updatedShares = updatedShares, skippedShares = skippedShares
            )
        }
    }
}
