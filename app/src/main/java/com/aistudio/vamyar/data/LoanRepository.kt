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
import com.aistudio.vamyar.util.ShamsiDate
import com.aistudio.vamyar.util.ShamsiDateHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class DuplicateNameException(message: String) : IllegalStateException(message)

class OwnerlessShareException(message: String) : IllegalStateException(message)

data class UserDeleteCheckResult(
    val canDelete: Boolean,
    val blockingLoanTitles: List<String> = emptyList()
)

data class ArrearsMonth(
    val installmentNumber: Int,
    val year: Int,
    val month: Int
) {
    val monthName: String get() = ShamsiDateHelper.getMonthName(month)
}

sealed class CurrentMonthPayOutcome {
    object PaidDirect : CurrentMonthPayOutcome()
    object Unpaid : CurrentMonthPayOutcome()
    object Noop : CurrentMonthPayOutcome()
    data class NeedsArrearsChoice(val arrears: List<ArrearsMonth>) : CurrentMonthPayOutcome()
}

data class DatabaseSnapshot(
    val users: List<UserProfile>,
    val loans: List<Loan>,
    val shares: List<DebtorShare>,
    val records: List<PaymentRecord>,
    val installments: List<LoanInstallment>
)

class LoanRepository(
    private val loanDao: LoanDao,
    private val debtorShareDao: DebtorShareDao,
    private val paymentRecordDao: PaymentRecordDao,
    private val userProfileDao: UserProfileDao,
    private val database: RoomDatabase,
    private val appPreferences: AppPreferences
) {
    val allLoans: Flow<List<Loan>> = loanDao.getAllLoans()
    val allActiveLoans: Flow<List<Loan>> = loanDao.getAllActiveLoans()
    val allShares: Flow<List<DebtorShare>> = debtorShareDao.getAllShares()
    val allRecords: Flow<List<PaymentRecord>> = paymentRecordDao.getAllRecords()
    val allUsers: Flow<List<UserProfile>> = userProfileDao.getAllUsers()
    val primaryUser: Flow<UserProfile?> = userProfileDao.getPrimaryUser()

    private val loanInstallmentDao: LoanInstallmentDao get() = (database as AppDatabase).loanInstallmentDao()
    val allInstallments: Flow<List<LoanInstallment>> get() = loanInstallmentDao.getAllInstallments()

    private val installmentEngine by lazy {
        InstallmentEngine(
            loanDao = loanDao,
            paymentRecordDao = paymentRecordDao,
            database = database,
            installmentDaoProvider = { loanInstallmentDao }
        )
    }

    private val backupMergeEngine by lazy {
        BackupMergeEngine(
            loanDao = loanDao,
            debtorShareDao = debtorShareDao,
            paymentRecordDao = paymentRecordDao,
            userProfileDao = userProfileDao,
            database = database,
            appPreferences = appPreferences,
            installmentEngine = installmentEngine,
            installmentDaoProvider = { loanInstallmentDao },
            uniqueUserPublicId = ::uniqueUserPublicId,
            uniqueLoanPublicId = ::uniqueLoanPublicId,
            uniqueSharePublicId = ::uniqueSharePublicId,
            resolveOwnerPublicId = ::resolveOwnerPublicId
        )
    }

    suspend fun getDatabaseSnapshot(): DatabaseSnapshot = withContext(Dispatchers.IO) {
        DatabaseSnapshot(
            users = userProfileDao.getAllUsersOnce(),
            loans = loanDao.getAllLoansOnce(),
            shares = debtorShareDao.getAllSharesOnce(),
            records = paymentRecordDao.getAllRecordsOnce(),
            installments = loanInstallmentDao.getAllInstallmentsOnce()
        )
    }

    suspend fun checkAndSeedInitialData() = withContext(Dispatchers.IO) {
        if (appPreferences.initialDataSeeded) return@withContext

        database.withTransaction {
            if (userProfileDao.getCount() == 0) {
                userProfileDao.insertUser(
                    UserProfile(
                        id = 0L,
                        name = "من",
                        isPrimary = true,
                        avatarColorHex = 0xFF10B981L,
                        notes = "کاربر مبنا"
                    )
                )
                userProfileDao.insertUser(
                    UserProfile(
                        id = 0L,
                        name = "علی",
                        isPrimary = false,
                        avatarColorHex = 0xFF3B82F6L,
                        notes = "شریک وام"
                    )
                )
            }

            if (loanDao.getCount() == 0) {
                val end1 = ShamsiDateHelper.calculateEndDate(1403, 4, 24)
                val end2 = ShamsiDateHelper.calculateEndDate(1402, 11, 36)
                val end3 = ShamsiDateHelper.calculateEndDate(1403, 8, 12)

                val loan1 = Loan(
                    id = 0L,
                    title = "وام قرض‌الحسنه مهر ایران",
                    dueDay = 10,
                    monthlyAmount = 2_100_000L,
                    totalMonths = 24,
                    paidMonths = 8,
                    startYear = 1403,
                    startMonth = 4,
                    endYear = end1.year,
                    endMonth = end1.month,
                    category = "قرض‌الحسنه",
                    colorHex = 0xFF10B981L,
                    notes = "وام انفرادی جهت پس‌انداز و گردش حساب",
                    myShareAmount = 2_100_000L,
                    hasPartners = false,
                    isCurrentMonthPaid = false,
                    iconName = "bank"
                )
                val loan1Id = loanDao.insertLoan(loan1)
                installmentEngine.seedSequentialInstallmentRecords(
                    loan1Id, loan1.startYear, loan1.startMonth, loan1.paidMonths, loan1.monthlyAmount
                )

                val loan2 = Loan(
                    id = 0L,
                    title = "تسهیلات خودرو (شراکتی)",
                    dueDay = 20,
                    monthlyAmount = 4_000_000L,
                    totalMonths = 36,
                    paidMonths = 12,
                    startYear = 1402,
                    startMonth = 11,
                    endYear = end2.year,
                    endMonth = end2.month,
                    category = "خودرو",
                    colorHex = 0xFF2563EBL,
                    notes = "خرید خودرو مشترک با علی (سهم ۵۰-۵۰)",
                    myShareAmount = 2_000_000L,
                    hasPartners = true,
                    isCurrentMonthPaid = false,
                    iconName = "car"
                )
                val loan2Id = loanDao.insertLoan(loan2)
                installmentEngine.seedSequentialInstallmentRecords(
                    loan2Id, loan2.startYear, loan2.startMonth, loan2.paidMonths, loan2.monthlyAmount
                )
                debtorShareDao.insertShare(
                    DebtorShare(
                        id = 0L,
                        loanId = loan2Id,
                        loanTitle = "تسهیلات خودرو (شراکتی)",
                        personName = "علی",
                        shareAmount = 2_000_000L,
                        isPaidForCurrentMonth = false
                    )
                )

                val loan3 = Loan(
                    id = 0L,
                    title = "خرید کالا (کالا کارت)",
                    dueDay = 5,
                    monthlyAmount = 2_300_000L,
                    totalMonths = 12,
                    paidMonths = 4,
                    startYear = 1403,
                    startMonth = 8,
                    endYear = end3.year,
                    endMonth = end3.month,
                    category = "کالا",
                    colorHex = 0xFFF59E0BL,
                    notes = "اقساط خرید لوازم خانگی",
                    myShareAmount = 2_300_000L,
                    hasPartners = false,
                    isCurrentMonthPaid = true,
                    iconName = "shopping_cart"
                )
                val loan3Id = loanDao.insertLoan(loan3)
                installmentEngine.seedSequentialInstallmentRecords(
                    loan3Id, loan3.startYear, loan3.startMonth, loan3.paidMonths, loan3.monthlyAmount
                )
            }
        }

        appPreferences.initialDataSeeded = true
    }

    suspend fun clearAllDataAndCreateDefaultBaseUser() = withContext(Dispatchers.IO) {
        val orphanIconPaths = loanDao.getLoansWithCustomIcon().mapNotNull { it.customIconPath }
        database.withTransaction {
            paymentRecordDao.clearAllRecords()
            loanDao.clearAllLoans()
            debtorShareDao.clearAllShares()
            loanInstallmentDao.clearAllInstallments()
            userProfileDao.clearAllUsers()
            userProfileDao.insertUser(
                UserProfile(
                    id = 0L,
                    name = "من",
                    isPrimary = true,
                    avatarColorHex = 0xFF10B981L,
                    notes = "کاربر مبنا",
                    publicId = uniqueUserPublicId()
                )
            )
        }
        orphanIconPaths.forEach { LoanIconHelper.deleteCustomIconFile(it) }
        appPreferences.initialDataSeeded = true
    }

    suspend fun restoreDatabaseSnapshot(
        users: List<UserProfile>,
        loans: List<Loan>,
        shares: List<DebtorShare>,
        records: List<PaymentRecord>,
        installments: List<LoanInstallment> = emptyList(),
        iconPaths: Map<Long, String> = emptyMap()
    ) = backupMergeEngine.restoreDatabaseSnapshot(
        users = users,
        loans = loans,
        shares = shares,
        records = records,
        installments = installments,
        iconPaths = iconPaths
    )

    fun matchExistingUser(backupUser: UserProfile, existingUsers: List<UserProfile>): UserProfile? =
        com.aistudio.vamyar.data.matchExistingUser(backupUser, existingUsers)

    fun matchExistingLoan(backupLoan: Loan, existingLoans: List<Loan>): Loan? =
        com.aistudio.vamyar.data.matchExistingLoan(backupLoan, existingLoans)

    fun matchExistingShare(
        backupShare: DebtorShare,
        existingShares: List<DebtorShare>,
        localLoanId: Long
    ): DebtorShare? =
        com.aistudio.vamyar.data.matchExistingShare(backupShare, existingShares, localLoanId)

    data class MergeSummary(
        val newUsers: Int, val updatedUsers: Int, val skippedUsers: Int,
        val newLoans: Int, val updatedLoans: Int, val skippedLoans: Int,
        val newShares: Int, val updatedShares: Int, val skippedShares: Int
    ) {
        val newTotal: Int get() = newUsers + newLoans + newShares
        val updatedTotal: Int get() = updatedUsers + updatedLoans + updatedShares
        val skippedTotal: Int get() = skippedUsers + skippedLoans + skippedShares
    }

    suspend fun mergeFromBackup(
        users: List<UserProfile>,
        loans: List<Loan>,
        shares: List<DebtorShare>,
        records: List<PaymentRecord>,
        installments: List<LoanInstallment> = emptyList(),
        iconPaths: Map<Long, String> = emptyMap(),
        updateDuplicates: Boolean
    ): MergeSummary = backupMergeEngine.mergeFromBackup(
        users = users,
        loans = loans,
        shares = shares,
        records = records,
        installments = installments,
        iconPaths = iconPaths,
        updateDuplicates = updateDuplicates
    )

    // User Management
    suspend fun setPrimaryUser(userId: Long) = withContext(Dispatchers.IO) {
        if (userId <= 0L) return@withContext
        userProfileDao.setPrimaryUser(userId)
    }

    private suspend fun uniqueLoanPublicId(): String {
        var candidate = PublicId.newLoanId()
        var tries = 0
        while (loanDao.getLoanByPublicId(candidate) != null && tries < 10) {
            candidate = PublicId.newLoanId()
            tries++
        }
        return candidate
    }

    private suspend fun uniqueUserPublicId(): String {
        var candidate = PublicId.newUserId()
        var tries = 0
        while (userProfileDao.getUserByPublicId(candidate) != null && tries < 10) {
            candidate = PublicId.newUserId()
            tries++
        }
        return candidate
    }

    private suspend fun uniqueSharePublicId(): String {
        var candidate = PublicId.newShareId()
        var tries = 0
        while (debtorShareDao.getShareByPublicId(candidate) != null && tries < 10) {
            candidate = PublicId.newShareId()
            tries++
        }
        return candidate
    }

    private fun resolveOwnerPublicId(personName: String, users: List<UserProfile>): String =
        users.firstOrNull { PersianNameNormalizer.namesMatch(it.name, personName) }
            ?.publicId?.takeIf { it.isNotBlank() } ?: ""

    suspend fun backfillMissingPublicIds() = withContext(Dispatchers.IO) {
        userProfileDao.getUsersWithoutPublicId().forEach { user ->
            userProfileDao.updateUser(user.copy(publicId = uniqueUserPublicId()))
        }
        loanDao.getLoansWithoutPublicId().forEach { loan ->
            loanDao.updateLoan(loan.copy(publicId = uniqueLoanPublicId()))
        }
        val users = userProfileDao.getAllUsersOnce()
        debtorShareDao.getSharesWithoutPublicId().forEach { share ->
            debtorShareDao.updateShare(
                share.copy(
                    publicId = uniqueSharePublicId(),
                    ownerPublicId = share.ownerPublicId.ifBlank {
                        resolveOwnerPublicId(share.personName, users)
                    }
                )
            )
        }
    }

    suspend fun saveUser(user: UserProfile) = withContext(Dispatchers.IO) {
        val canonicalUser = user.copy(name = PersianNameNormalizer.canonicalName(user.name))
        val usersSnapshot = userProfileDao.getAllUsersOnce()
        val duplicateName = usersSnapshot.any {
            it.id != canonicalUser.id && PersianNameNormalizer.namesMatch(it.name, canonicalUser.name)
        }
        if (duplicateName) {
            throw DuplicateNameException(
                "کاربری با نام «${canonicalUser.name}» از قبل وجود دارد؛ لطفاً نام دیگری انتخاب کنید."
            )
        }
        database.withTransaction {
            if (canonicalUser.isPrimary) {
                userProfileDao.clearPrimaryFlags()
            }
            if (canonicalUser.id == 0L) {
                userProfileDao.insertUser(
                    if (canonicalUser.publicId.isBlank()) {
                        canonicalUser.copy(publicId = uniqueUserPublicId())
                    } else {
                        canonicalUser
                    }
                )
            } else {
                val existing = userProfileDao.getUserById(canonicalUser.id)
                if (existing != null && !PersianNameNormalizer.namesMatch(existing.name, canonicalUser.name)) {
                    syncPersonNameInShares(existing, canonicalUser.name)
                }
                userProfileDao.updateUser(
                    if (canonicalUser.publicId.isBlank() && existing?.publicId?.isNotBlank() == true) {
                        canonicalUser.copy(publicId = existing.publicId)
                    } else {
                        canonicalUser
                    }
                )
            }
        }
    }

    private suspend fun syncPersonNameInShares(existing: UserProfile, canonicalNewName: String) {
        val ownerPublicId = existing.publicId
        debtorShareDao.getAllSharesOnce().forEach { share ->
            val linkedById = ownerPublicId.isNotBlank() && share.ownerPublicId == ownerPublicId
            val legacyNameMatch = share.ownerPublicId.isBlank() &&
                PersianNameNormalizer.namesMatch(share.personName, existing.name)
            if (linkedById || legacyNameMatch) {
                debtorShareDao.updateShare(
                    share.copy(
                        personName = canonicalNewName,
                        ownerPublicId = share.ownerPublicId.ifBlank { ownerPublicId }
                    )
                )
            }
        }
    }

    suspend fun checkCanDeleteUser(userId: Long): UserDeleteCheckResult = withContext(Dispatchers.IO) {
        val user = userProfileDao.getUserById(userId) ?: return@withContext UserDeleteCheckResult(canDelete = true)
        if (user.isPrimary) {
            return@withContext UserDeleteCheckResult(canDelete = false, blockingLoanTitles = listOf("کاربر مبنا را نمی‌توان حذف کرد"))
        }
        val shares = debtorShareDao.getAllSharesOnce()
        val blocking = shares.filter { share ->
            if (user.publicId.isNotBlank() && share.ownerPublicId.isNotBlank()) {
                share.ownerPublicId == user.publicId
            } else {
                PersianNameNormalizer.namesMatch(share.personName, user.name)
            }
        }
        if (blocking.isNotEmpty()) {
            UserDeleteCheckResult(canDelete = false, blockingLoanTitles = blocking.map { it.loanTitle }.distinct())
        } else {
            UserDeleteCheckResult(canDelete = true)
        }
    }

    suspend fun deleteUser(userId: Long) = withContext(Dispatchers.IO) {
        val user = userProfileDao.getUserById(userId)
        if (user == null || user.isPrimary) return@withContext
        userProfileDao.deleteUserById(userId)
    }

    suspend fun saveLoanWithShares(
        loan: Loan,
        shares: List<DebtorShare>,
        targetPaidYearMonths: Set<Pair<Int, Int>>? = null,
        currentDate: ShamsiDate? = null
    ): Long = withContext(Dispatchers.IO) {
        database.withTransaction {
            val safeTotalMonths = loan.totalMonths.coerceIn(1, 120)
            val safePaidMonths = loan.paidMonths.coerceIn(0, safeTotalMonths)
            val settled = safePaidMonths >= safeTotalMonths
            val safeLoan = loan.copy(
                totalMonths = safeTotalMonths,
                paidMonths = safePaidMonths,
                isCurrentMonthPaid = if (settled) true else loan.isCurrentMonthPaid
            )
            val existingLoanForId = if (safeLoan.id == 0L) null else loanDao.getLoanByIdOnce(safeLoan.id)
            val loanWithId = when {
                safeLoan.publicId.isNotBlank() -> safeLoan
                existingLoanForId?.publicId?.isNotBlank() == true -> safeLoan.copy(publicId = existingLoanForId.publicId)
                else -> safeLoan.copy(publicId = uniqueLoanPublicId())
            }
            val usersForOwners = userProfileDao.getAllUsersOnce()
            val loansSnapshot = loanDao.getAllLoansOnce()
            val duplicateTitle = loansSnapshot.any {
                it.id != loanWithId.id &&
                    PersianNameNormalizer.matchKey(it.title) == PersianNameNormalizer.matchKey(loanWithId.title)
            }
            if (duplicateTitle) {
                throw DuplicateNameException(
                    "وامی با نام «${loanWithId.title}» از قبل ثبت شده است؛ لطفاً نام دیگری انتخاب کنید."
                )
            }
            val effectiveDate = currentDate ?: ShamsiDateHelper.getSystemShamsiDate()
            if (loanWithId.id == 0L) {
                val newLoanId = loanDao.insertLoan(loanWithId)
                shares.forEach { share ->
                    val resolvedOwner = share.ownerPublicId.ifBlank {
                        resolveOwnerPublicId(share.personName, usersForOwners)
                    }
                    if (resolvedOwner.isBlank()) {
                        throw OwnerlessShareException(
                            "شریک «${share.personName}» در فهرست کاربران تعریف نشده است؛ ابتدا از دکمهٔ «+ کاربر جدید» ثبتش کنید."
                        )
                    }
                    debtorShareDao.insertShare(
                        share.copy(
                            personName = PersianNameNormalizer.canonicalName(share.personName),
                            publicId = share.publicId.ifBlank { uniqueSharePublicId() },
                            ownerPublicId = resolvedOwner,
                            loanId = newLoanId,
                            loanTitle = loanWithId.title,
                            dueDay = loanWithId.dueDay
                        )
                    )
                }
                if (targetPaidYearMonths != null) {
                    installmentEngine.reconcileInstallments(
                        loanWithId.copy(id = newLoanId), targetPaidYearMonths, effectiveDate
                    )
                } else {
                    installmentEngine.seedSequentialInstallmentRecords(
                        loanId = newLoanId,
                        startYear = loanWithId.startYear,
                        startMonth = loanWithId.startMonth,
                        paidMonths = safePaidMonths,
                        monthlyAmount = loanWithId.monthlyAmount
                    )
                }
                newLoanId
            } else {
                loanDao.updateLoan(loanWithId)
                paymentRecordDao.deleteRecordsAboveInstallment(loanWithId.id, loanWithId.totalMonths)
                loanInstallmentDao.deleteInstallmentsAboveNumber(loanWithId.id, loanWithId.totalMonths)
                if (targetPaidYearMonths != null) {
                    installmentEngine.reconcileInstallments(loanWithId, targetPaidYearMonths, effectiveDate)
                }
                val existingShares = debtorShareDao.getSharesForLoanOnce(loanWithId.id)
                val existingByPublicId = existingShares
                    .filter { it.publicId.isNotBlank() }
                    .associateBy { it.publicId }
                val existingByName = existingShares
                    .associateBy { PersianNameNormalizer.matchKey(it.personName) }
                debtorShareDao.deleteSharesForLoan(loanWithId.id)

                shares.forEach { newShare ->
                    val matched = if (newShare.publicId.isNotBlank()) {
                        existingByPublicId[newShare.publicId]
                    } else {
                        existingByName[PersianNameNormalizer.matchKey(newShare.personName)]
                    }
                    val toInsert = if (matched != null) {
                        newShare.copy(
                            publicId = matched.publicId.ifBlank { uniqueSharePublicId() },
                            ownerPublicId = matched.ownerPublicId.ifBlank {
                                resolveOwnerPublicId(newShare.personName, usersForOwners)
                            },
                            isPaidForCurrentMonth = matched.isPaidForCurrentMonth,
                            lastPaidMonthName = matched.lastPaidMonthName
                        )
                    } else {
                        val resolvedOwner = newShare.ownerPublicId.ifBlank {
                            resolveOwnerPublicId(newShare.personName, usersForOwners)
                        }
                        if (resolvedOwner.isBlank()) {
                            throw OwnerlessShareException(
                                "شریک «${newShare.personName}» در فهرست کاربران تعریف نشده است؛ ابتدا از دکمهٔ «+ کاربر جدید» ثبتش کنید."
                            )
                        }
                        newShare.copy(
                            publicId = uniqueSharePublicId(),
                            ownerPublicId = resolvedOwner
                        )
                    }
                    debtorShareDao.insertShare(
                        toInsert.copy(
                            personName = PersianNameNormalizer.canonicalName(toInsert.personName),
                            loanId = loanWithId.id,
                            loanTitle = loanWithId.title,
                            dueDay = loanWithId.dueDay
                        )
                    )
                }
                loanWithId.id
            }
        }
    }

    suspend fun deleteLoan(loanId: Long): Unit = withContext(Dispatchers.IO) {
        val iconPath = loanDao.getLoanByIdOnce(loanId)?.customIconPath
        database.withTransaction<Unit> {
            paymentRecordDao.deleteRecordsForLoan(loanId)
            debtorShareDao.deleteSharesForLoan(loanId)
            loanInstallmentDao.deleteInstallmentsForLoan(loanId)
            loanDao.deleteLoanById(loanId)
        }
        LoanIconHelper.deleteCustomIconFile(iconPath)
    }

    suspend fun syncAllLoansForDate(currentDate: ShamsiDate) =
        installmentEngine.syncAllLoansForDate(currentDate)

    suspend fun payCurrentMonthSmart(loan: Loan, currentDate: ShamsiDate): CurrentMonthPayOutcome =
        installmentEngine.payCurrentMonthSmart(loan, currentDate)

    suspend fun payInstallmentMonth(loan: Loan, year: Int, month: Int, currentDate: ShamsiDate) =
        installmentEngine.payInstallmentMonth(loan, year, month, currentDate)

    suspend fun payArrearsAndCurrentMonth(loan: Loan, currentDate: ShamsiDate) =
        installmentEngine.payArrearsAndCurrentMonth(loan, currentDate)

    suspend fun toggleInstallmentMonth(
        loan: Loan,
        year: Int,
        month: Int,
        currentDate: ShamsiDate
    ) = installmentEngine.toggleInstallmentMonth(loan, year, month, currentDate)

    suspend fun recordInstallmentPayment(
        loan: Loan,
        isIncrement: Boolean,
        currentDate: ShamsiDate
    ) = installmentEngine.recordInstallmentPayment(loan, isIncrement, currentDate)

    suspend fun updateDebtorPaidStatus(shareId: Long, isPaid: Boolean, monthName: String) = withContext(Dispatchers.IO) {
        debtorShareDao.updatePaidStatus(shareId, isPaid, monthName)
    }
}
