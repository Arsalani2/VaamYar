package com.aistudio.vamyar.data

import android.content.Context
import android.util.Base64
import com.aistudio.vamyar.BuildConfig
import com.aistudio.vamyar.ui.ImportMode
import com.aistudio.vamyar.ui.ImportPreview
import com.aistudio.vamyar.util.BackupHelper
import com.aistudio.vamyar.util.BackupIcon
import com.aistudio.vamyar.util.BackupPreferences
import com.aistudio.vamyar.util.LoanIconHelper
import com.aistudio.vamyar.util.PublicId
import com.aistudio.vamyar.util.ShamsiDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Coordinates backup export, import preview, and backup restore/merge on Dispatchers.IO.
 * Reads fresh snapshots directly from Room rather than potentially stale StateFlow caches.
 */
class BackupRestoreManager(
    private val context: Context,
    private val repository: LoanRepository
) {
    suspend fun exportBackupJson(
        preferences: BackupPreferences,
        currentShamsiDate: ShamsiDate
    ): String = withContext(Dispatchers.IO) {
        val snapshot = repository.getDatabaseSnapshot()
        val currentIcons = snapshot.loans.mapNotNull { l ->
            val path = l.customIconPath?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val iconFile = File(path)
            if (!iconFile.exists()) return@mapNotNull null
            BackupIcon(
                loanId = l.id,
                fileName = iconFile.name,
                dataBase64 = Base64.encodeToString(iconFile.readBytes(), Base64.NO_WRAP)
            )
        }

        BackupHelper.createBackupJson(
            users = snapshot.users,
            loans = snapshot.loans,
            shares = snapshot.shares,
            records = snapshot.records,
            installments = snapshot.installments,
            icons = currentIcons,
            preferences = preferences,
            appVersion = BuildConfig.VERSION_NAME,
            shamsiDateFormatted = currentShamsiDate.toStandardFormat(usePersianDigits = false)
        )
    }

    suspend fun prepareImportPreview(jsonString: String): Result<ImportPreview> = withContext(Dispatchers.IO) {
        try {
            val parseResult = BackupHelper.parseAndValidateBackup(jsonString)
            if (parseResult.isFailure) {
                return@withContext Result.failure(
                    parseResult.exceptionOrNull() ?: Exception("فایل پشتیبان نامعتبر است.")
                )
            }
            val data = parseResult.getOrThrow()
            val snapshot = repository.getDatabaseSnapshot()

            var legacyMatch = false
            val newUsers = mutableListOf<String>()
            val existingUsers = mutableListOf<String>()
            for (u in data.users) {
                val matched = matchExistingUser(u, snapshot.users)
                if (matched == null) {
                    newUsers.add(u.name)
                } else {
                    existingUsers.add(u.name)
                    if (!(PublicId.isValidUserId(u.publicId) && matched.publicId == u.publicId)) {
                        legacyMatch = true
                    }
                }
            }

            val newLoans = mutableListOf<String>()
            val existingLoans = mutableListOf<String>()
            val backupLoansById = data.loans.associateBy { it.id }
            for (l in data.loans) {
                val matched = matchExistingLoan(l, snapshot.loans)
                if (matched == null) {
                    newLoans.add(l.title)
                } else {
                    existingLoans.add(l.title)
                    if (!(PublicId.isValidLoanId(l.publicId) && matched.publicId == l.publicId)) {
                        legacyMatch = true
                    }
                }
            }

            val newShareCount = data.shares.count { s ->
                val backupLoan = backupLoansById[s.loanId] ?: return@count false
                val matchedLoan = matchExistingLoan(backupLoan, snapshot.loans)
                val localLoanId = matchedLoan?.id ?: -1L
                matchExistingShare(s, snapshot.shares, localLoanId) == null
            }

            Result.success(
                ImportPreview(
                    userCount = data.users.size,
                    loanCount = data.loans.size,
                    shareCount = data.shares.size,
                    recordCount = data.records.size,
                    installmentCount = data.installments.size,
                    iconCount = data.icons.size,
                    newUsers = newUsers,
                    existingUsers = existingUsers,
                    newLoans = newLoans,
                    existingLoans = existingLoans,
                    newShareCount = newShareCount,
                    exportedDate = data.exportedDate,
                    legacyMatch = legacyMatch
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun importBackupJson(
        jsonString: String,
        mode: ImportMode,
        onApplyPreferences: (BackupPreferences) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val parseResult = BackupHelper.parseAndValidateBackup(jsonString)
            if (parseResult.isFailure) {
                return@withContext Result.failure(
                    parseResult.exceptionOrNull() ?: Exception("فایل پشتیبان نامعتبر است.")
                )
            }

            val data = parseResult.getOrThrow()

            val decodedIcons = data.icons.map { bi ->
                bi.loanId to Base64.decode(bi.dataBase64, Base64.NO_WRAP)
            }
            val hasOversizedIcon = decodedIcons.any { (_, bytes) ->
                LoanIconHelper.exceedsMaxIconDimensions(bytes)
            }
            if (hasOversizedIcon) {
                return@withContext Result.failure(
                    IllegalArgumentException(BackupHelper.ERR_BACKUP_INVALID_OR_TOO_LARGE)
                )
            }

            val writtenIconPaths = decodedIcons.mapNotNull { (loanId, bytes) ->
                val savedPath = LoanIconHelper.saveCustomIconBytes(context, bytes)
                if (savedPath != null) loanId to savedPath else null
            }.toMap()

            val restoreResult = runCatching {
                if (mode == ImportMode.REPLACE_ALL) {
                    repository.restoreDatabaseSnapshot(
                        users = data.users,
                        loans = data.loans,
                        shares = data.shares,
                        records = data.records,
                        installments = data.installments,
                        iconPaths = writtenIconPaths
                    )
                } else {
                    repository.mergeFromBackup(
                        users = data.users,
                        loans = data.loans,
                        shares = data.shares,
                        records = data.records,
                        installments = data.installments,
                        iconPaths = writtenIconPaths,
                        updateDuplicates = mode == ImportMode.MERGE_UPDATE_DUPLICATES
                    )
                }
            }
            if (restoreResult.isFailure) {
                writtenIconPaths.values.forEach { LoanIconHelper.deleteCustomIconFile(it) }
                return@withContext Result.failure(
                    restoreResult.exceptionOrNull() ?: Exception("بازیابی ناموفق بود.")
                )
            }

            runCatching { onApplyPreferences(data.preferences) }

            val summary = if (mode == ImportMode.REPLACE_ALL) {
                "پشتیبان با موفقیت بازیابی شد: ${data.loans.size} وام، ${data.users.size} کاربر، ${data.shares.size} سهم شراکت."
            } else {
                val ms = restoreResult.getOrNull() as? LoanRepository.MergeSummary
                if (ms != null) {
                    "ادغام انجام شد — کاربران: ${ms.newUsers} جدید، ${ms.updatedUsers} به‌روزرسانی، ${ms.skippedUsers} رد؛ وام‌ها: ${ms.newLoans} جدید، ${ms.updatedLoans} به‌روزرسانی، ${ms.skippedLoans} رد؛ سهم‌ها: ${ms.newShares} جدید، ${ms.updatedShares} به‌روزرسانی، ${ms.skippedShares} رد."
                } else {
                    "ادغام انجام شد."
                }
            }
            Result.success(summary)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
