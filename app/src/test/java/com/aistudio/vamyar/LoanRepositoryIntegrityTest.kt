package com.aistudio.vamyar

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.aistudio.vamyar.data.AppDatabase
import com.aistudio.vamyar.data.CurrentMonthPayOutcome
import com.aistudio.vamyar.data.DuplicateNameException
import com.aistudio.vamyar.data.LoanRepository
import com.aistudio.vamyar.data.OwnerlessShareException
import com.aistudio.vamyar.model.DebtorShare
import com.aistudio.vamyar.model.Loan
import com.aistudio.vamyar.model.LoanInstallment
import com.aistudio.vamyar.model.PaymentRecord
import com.aistudio.vamyar.model.UserProfile
import com.aistudio.vamyar.util.AppPreferences
import com.aistudio.vamyar.util.BackupHelper
import com.aistudio.vamyar.util.BackupPreferences
import com.aistudio.vamyar.util.PublicId
import com.aistudio.vamyar.util.ShamsiDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * تست‌های رگرسیون bug.md:
 *  - P1-3: تاریخچه‌ی پرداخت (حذف رکورد هنگام برداشتن تیک، بدون تکراری، مبلغ یکسان)
 *  - P1-4: اتمیک بودن restore (rollback کامل در صورت خطا)
 *  - P3-10: seed داده‌ی راهنما فقط یک‌بار در هر نصب و هرگز بعد از حذف توسط کاربر
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LoanRepositoryIntegrityTest {

    private lateinit var db: AppDatabase
    private lateinit var repository: LoanRepository

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = LoanRepository(
            loanDao = db.loanDao(),
            debtorShareDao = db.debtorShareDao(),
            paymentRecordDao = db.paymentRecordDao(),
            userProfileDao = db.userProfileDao(),
            database = db,
            appPreferences = AppPreferences(context)
        )
    }

    @After
    fun teardown() {
        db.close()
    }

    private suspend fun insertSharedLoan(paidMonths: Int = 3): Loan {
        // فیکس bug.md/NB-35: سهمِ شریکِ این فیکسچر باید مالکِ تعریف‌شده داشته باشد
        // (دفاع OwnerlessShareException سهمِ بی‌کاربر را رد می‌کند) → کاربر «علی»
        // با publicId ثابت از قبل درج می‌شود (بدون کاراکترهای مبهم 0/1/I/O/l/i).
        db.userProfileDao().insertUser(UserProfile(name = "علی", publicId = "U-tst345"))
        // وام شراکتی: قسط ۴ میلیون، سهم من ۲ میلیون
        val id = repository.saveLoanWithShares(
            Loan(
                title = "وام شراکتی تست",
                dueDay = 10,
                monthlyAmount = 4_000_000L,
                totalMonths = 12,
                paidMonths = paidMonths,
                myShareAmount = 2_000_000L,
                hasPartners = true
            ),
            listOf(
                DebtorShare(
                    loanId = 0L,
                    loanTitle = "",
                    personName = "علی",
                    shareAmount = 2_000_000L
                )
            )
        )
        return repository.allLoans.first().first { it.id == id }
    }

    private suspend fun currentLoan(id: Long): Loan = repository.allLoans.first().first { it.id == id }

    // فیکس bug.md/F1+NB-31: وامِ آزمایشِ قسط واقعی — شروع تیر ۱۴۰۵، سررسید ۱۰ هر ماه، ۱۲ قسط
    private suspend fun insertLoanStartingTir(paidMonths: Int = 3): Loan {
        val id = repository.saveLoanWithShares(
            Loan(
                title = "وام تست اقساط واقعی",
                dueDay = 10,
                monthlyAmount = 4_000_000L,
                totalMonths = 12,
                paidMonths = paidMonths,
                startYear = 1405,
                startMonth = 4, // تیر
                myShareAmount = 4_000_000L
            ),
            emptyList()
        )
        return repository.allLoans.first().first { it.id == id }
    }

    // ---------------------------------------------------------------- P1-3 (روی مدل قسط واقعی F1)

    @Test
    fun p1_3_toggleOffRemovesRecord_andToggleOnAgainDoesNotDuplicate() = runBlocking {
        val loan = insertLoanStartingTir(paidMonths = 3) // رکورد تیر/مرداد/شهریور
        val cur = ShamsiDate(1405, 8, 15) // آبان

        // عقب‌ماندگی مهر (قسط ۴) → دیالوگ انتخاب (NeedsArrearsChoice)
        val outcome = repository.payCurrentMonthSmart(currentLoan(loan.id), cur)
        assertTrue(outcome is CurrentMonthPayOutcome.NeedsArrearsChoice)
        val arrears = (outcome as CurrentMonthPayOutcome.NeedsArrearsChoice).arrears
        assertEquals(1, arrears.size)
        assertEquals(7, arrears.single().month) // مهر

        // «همهٔ عقب‌مانده‌ها تا الان»: مهر + آبانِ جاری → ۵ قسط واقعی
        repository.payArrearsAndCurrentMonth(currentLoan(loan.id), cur)
        var installments = db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id)
        assertEquals(5, installments.size)
        assertTrue("قسط ماه جاریِ واقعی (آبان ۱۴۰۵) باید ثبت شود", installments.any { it.year == 1405 && it.month == 8 })
        assertEquals(5, currentLoan(loan.id).paidMonths)
        assertTrue(currentLoan(loan.id).isCurrentMonthPaid)
        // آینهٔ تاریخچه (P1-3): فقط دو پرداختِ جدید
        var records = repository.allRecords.first()
        assertEquals(2, records.size)
        assertEquals(setOf(4, 5), records.map { it.installmentNumber }.toSet())

        // برداشتن تیک ماه جاری: قسط آبان پس گرفته شود و شمارنده برگردد
        val unpaid = repository.payCurrentMonthSmart(currentLoan(loan.id), cur)
        assertTrue(unpaid is CurrentMonthPayOutcome.Unpaid)
        installments = db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id)
        assertEquals(4, installments.size)
        assertEquals(4, currentLoan(loan.id).paidMonths)
        assertFalse(currentLoan(loan.id).isCurrentMonthPaid)
        records = repository.allRecords.first()
        assertEquals("رکورد تاریخچهٔ قسط پس‌گرفته‌شده باید حذف شود", 1, records.size)

        // تیک دوباره: عقب‌ماندگی نمانده → مستقیم؛ دقیقاً یک رکورد اضافه، نه دو
        val again = repository.payCurrentMonthSmart(currentLoan(loan.id), cur)
        assertTrue(again is CurrentMonthPayOutcome.PaidDirect)
        assertEquals(5, db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id).size)
        assertEquals(2, repository.allRecords.first().size)
    }

    @Test
    fun p1_3_staleLoanObjectDoesNotCreateDuplicateRecords() = runBlocking {
        val loan = insertLoanStartingTir(paidMonths = 3)
        val stale = currentLoan(loan.id) // نسخه‌ی کهنه‌ی UI
        val cur = ShamsiDate(1405, 7, 15) // مهر؛ بدون عقب‌ماندگی (تیر..شهریور پرداخت شده)

        // دوبار ضربه‌ی سریع با همان نسخه‌ی کهنه: اول پرداخت ماه جاری، دوم پس‌گرفتنِ همان
        repository.payCurrentMonthSmart(stale, cur)
        repository.payCurrentMonthSmart(stale, cur)

        // دو ضربه = برگشت به حالت اول؛ هیچ رکوردی نباید باقی بماند
        assertTrue(repository.allRecords.first().isEmpty())
        assertEquals(3, currentLoan(loan.id).paidMonths)
        assertEquals(3, db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id).size)
    }

    @Test
    fun p1_3_amountIsConsistentAcrossToggleAndIncrementPaths() = runBlocking {
        val loan = insertLoanStartingTir(paidMonths = 3)
        val cur = ShamsiDate(1405, 7, 15) // مهر

        repository.payCurrentMonthSmart(currentLoan(loan.id), cur) // قسط ۴ (مهر) از مسیر ماه جاری
        repository.recordInstallmentPayment(currentLoan(loan.id), isIncrement = true, currentDate = cur) // قسط ۵ (آبان) از مسیر +

        val records = repository.allRecords.first().sortedBy { it.installmentNumber }
        assertEquals(listOf(4, 5), records.map { it.installmentNumber })
        // هر دو مسیر کل قسط ماهانه را ثبت می‌کنند، نه ترکیبی از «سهم» و «قسط کامل»
        assertTrue(records.all { it.amountPaid == 4_000_000L })
    }

    @Test
    fun p1_3_decrementRemovesRecordOfThatInstallment() = runBlocking {
        val loan = insertLoanStartingTir(paidMonths = 3)
        val cur = ShamsiDate(1405, 8, 15)
        repository.recordInstallmentPayment(currentLoan(loan.id), isIncrement = true, currentDate = cur) // ۴ (تیر)
        repository.recordInstallmentPayment(currentLoan(loan.id), isIncrement = true, currentDate = cur) // ۵ (مرداد)
        assertEquals(2, repository.allRecords.first().size)

        repository.recordInstallmentPayment(currentLoan(loan.id), isIncrement = false, currentDate = cur)

        val records = repository.allRecords.first()
        assertEquals(listOf(4), records.map { it.installmentNumber })
        assertEquals(4, currentLoan(loan.id).paidMonths)
    }

    @Test
    fun p1_3_completedLoanTickDoesNotCreateGhostRecord() = runBlocking {
        val loan = insertLoanStartingTir(paidMonths = 12) // کاملاً تسویه‌شده
        val cur = ShamsiDate(1405, 8, 15)
        val outcome = repository.payCurrentMonthSmart(currentLoan(loan.id), cur)
        assertTrue(outcome is CurrentMonthPayOutcome.Noop)
        assertTrue(repository.allRecords.first().isEmpty())
        assertEquals(12, currentLoan(loan.id).paidMonths)
        assertEquals(12, db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id).size)
    }

    // ---------------------------------------------------------------- F1+NB-31 (قسط واقعی)

    @Test
    fun f1_nb31_payCurrentMonthIsBoundToRealCalendarMonth() = runBlocking {
        // سناریوی دقیق گزارش کاربر: وامِ شروع‌شده در تیر؛ «پرداخت این ماه» در آبان
        val loan = insertLoanStartingTir(paidMonths = 0)
        val cur = ShamsiDate(1405, 8, 15)

        // عقب‌ماندگی هست → دیالوگ، نه تیکِ ترتیبیِ نودِ تیر (باگ قبلی)
        val outcome = repository.payCurrentMonthSmart(currentLoan(loan.id), cur)
        assertTrue(outcome is CurrentMonthPayOutcome.NeedsArrearsChoice)
        val arrears = (outcome as CurrentMonthPayOutcome.NeedsArrearsChoice).arrears
        assertEquals(listOf(4, 5, 6, 7), arrears.map { it.month }) // تیر، مرداد، شهریور، مهر

        // گزینهٔ «فقط این ماه»: فقط آبان تیک می‌خورد؛ عقب‌مانده‌ها عقب‌افتاده می‌مانند
        repository.payInstallmentMonth(currentLoan(loan.id), cur.year, cur.month, cur)
        val installments = db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id)
        assertEquals(listOf(8), installments.map { it.month })
        assertEquals(1, currentLoan(loan.id).paidMonths)
        assertTrue(currentLoan(loan.id).isCurrentMonthPaid)

        // گزینهٔ «همهٔ عقب‌مانده‌ها تا الان» روی همان وام: تیر..آبان
        repository.payArrearsAndCurrentMonth(currentLoan(loan.id), cur)
        val all = db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id).sortedBy { it.installmentNumber }
        assertEquals(listOf(1, 2, 3, 4, 5), all.map { it.installmentNumber })
        assertEquals(listOf(4, 5, 6, 7, 8), all.map { it.month })
        assertEquals(5, currentLoan(loan.id).paidMonths)

        // بدون عقب‌ماندگی، دیگر سوالی پرسیده نمی‌شود (بند ۵ NB-31): ماه بعد مستقیم ثبت می‌شود
        val nextMonth = ShamsiDate(1405, 9, 15) // آذر
        val direct = repository.payCurrentMonthSmart(currentLoan(loan.id), nextMonth)
        assertTrue(direct is CurrentMonthPayOutcome.PaidDirect)
        assertEquals(6, currentLoan(loan.id).paidMonths)
    }

    @Test
    fun f1_manualIncrementPaysFirstUnpaidMonthAndDecrementUnpaysLast() = runBlocking {
        val loan = insertLoanStartingTir(paidMonths = 0)
        val cur = ShamsiDate(1405, 8, 15)

        // «+» ترتیبی کار می‌کند اما روی رکوردهای واقعی: اولین ماهِ بدون رکورد = تیر
        repository.recordInstallmentPayment(currentLoan(loan.id), isIncrement = true, currentDate = cur)
        repository.recordInstallmentPayment(currentLoan(loan.id), isIncrement = true, currentDate = cur)
        var installments = db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id).sortedBy { it.installmentNumber }
        assertEquals(listOf(4, 5), installments.map { it.month }) // تیر و مرداد
        assertEquals(2, currentLoan(loan.id).paidMonths)
        // تاریخ واقعی پرداخت (نه تاریخ قسط) ثبت می‌شود
        assertTrue(installments.all { it.paidAtTimestamp > 0L && it.paidDateShamsi.isNotBlank() })

        // «+» سوم: شهریور؛ «−»: همان آخرین رکورد پس گرفته می‌شود
        repository.recordInstallmentPayment(currentLoan(loan.id), isIncrement = true, currentDate = cur)
        repository.recordInstallmentPayment(currentLoan(loan.id), isIncrement = false, currentDate = cur)
        installments = db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id)
        assertEquals(2, installments.size)
        assertEquals(2, currentLoan(loan.id).paidMonths)
        assertFalse(currentLoan(loan.id).isCurrentMonthPaid)
    }

    @Test
    fun f1_nb31_backupRestoreRoundTripPreservesRealInstallments() = runBlocking {
        // سناریو: وام تیر با عقب‌ماندگی؛ کاربر «فقط این ماه» (آبان) را پرداخت می‌کند
        val loan = insertLoanStartingTir(paidMonths = 0)
        val cur = ShamsiDate(1405, 8, 15)
        val outcome = repository.payCurrentMonthSmart(currentLoan(loan.id), cur)
        assertTrue(outcome is CurrentMonthPayOutcome.NeedsArrearsChoice)
        repository.payInstallmentMonth(currentLoan(loan.id), cur.year, cur.month, cur)
        assertEquals(listOf(8), db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id).map { it.month })

        // چرخهٔ کامل بکاپ: create → parse → restore با رکوردهای واقعی
        val json = BackupHelper.createBackupJson(
            users = repository.allUsers.first(),
            loans = repository.allLoans.first(),
            shares = repository.allShares.first(),
            records = repository.allRecords.first(),
            installments = repository.allInstallments.first(),
            preferences = BackupPreferences(),
            appVersion = "1.0.4"
        )
        val data = BackupHelper.parseAndValidateBackup(json).getOrThrow()
        assertEquals(listOf(8), data.installments.map { it.month })

        repository.restoreDatabaseSnapshot(
            users = data.users, loans = data.loans, shares = data.shares,
            records = data.records, installments = data.installments
        )

        // ماه واقعیِ پرداخت‌شده (آبان) عیناً برگشته — نه بازسازی ترتیبی ۱..paidMonths
        assertEquals(listOf(8), db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id).map { it.month })
        assertEquals(1, currentLoan(loan.id).paidMonths)
        assertTrue(currentLoan(loan.id).isCurrentMonthPaid)

        // مسیر بکاپ قدیمی (بدون installments): بازسازی ترتیبی از paidMonths همان وام
        repository.restoreDatabaseSnapshot(
            users = data.users, loans = data.loans, shares = data.shares,
            records = data.records, installments = emptyList()
        )
        val legacyMonths = db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id).map { it.month }
        assertEquals(listOf(4), legacyMonths) // قسط ۱ = تیر (بازسازی ترتیبی)
        assertEquals(1, currentLoan(loan.id).paidMonths)
    }

    // ---------------------------------------------------------------- P1-4

    private fun sampleSnapshotLoan() = Loan(
        id = 100L,
        title = "وام بازیابی‌شده",
        dueDay = 5,
        monthlyAmount = 1_000_000L,
        totalMonths = 6,
        paidMonths = 1,
        myShareAmount = 1_000_000L
    )

    @Test
    fun p1_4_restoreReplacesAllDataOnSuccess() = runBlocking {
        insertSharedLoan()

        repository.restoreDatabaseSnapshot(
            users = listOf(UserProfile(id = 1L, name = "من", isPrimary = true)),
            loans = listOf(sampleSnapshotLoan()),
            shares = emptyList(),
            records = listOf(
                PaymentRecord(
                    loanId = 100L,
                    loanTitle = "وام بازیابی‌شده",
                    installmentNumber = 1,
                    amountPaid = 1_000_000L,
                    paymentDateShamsi = "1405/07/05"
                )
            )
        )

        val loans = repository.allLoans.first()
        assertEquals(listOf("وام بازیابی‌شده"), loans.map { it.title })
        assertEquals(1, repository.allRecords.first().size)
        assertEquals(1, repository.allUsers.first().size)
    }

    @Test
    fun p1_4_failedRestoreRollsBackAndKeepsExistingData() = runBlocking {
        val existing = insertSharedLoan()
        repository.recordInstallmentPayment(currentLoan(existing.id), isIncrement = true, currentDate = ShamsiDate(1405, 8, 15))
        val loansBefore = repository.allLoans.first()
        val sharesBefore = repository.allShares.first()
        val recordsBefore = repository.allRecords.first()

        // فهرستی که هنگام درج سهم‌ها استثنا می‌دهد = شبیه‌سازی شکست/کشته شدن وسط restore
        // (تا آن لحظه کاربران، وام‌ها و جدول‌های پاک‌شده باید توسط rollback برگردند)
        val explodingShares = object : AbstractList<DebtorShare>() {
            override val size: Int = 1
            override fun get(index: Int): DebtorShare = throw IllegalStateException("simulated crash mid-restore")
        }

        try {
            repository.restoreDatabaseSnapshot(
                users = listOf(UserProfile(id = 1L, name = "من", isPrimary = true)),
                loans = listOf(sampleSnapshotLoan()),
                shares = explodingShares,
                records = emptyList()
            )
            fail("restore باید خطا را به فراخواننده منتقل کند")
        } catch (e: IllegalStateException) {
            assertEquals("simulated crash mid-restore", e.message)
        }

        // هیچ تغییر نیمه‌کاره‌ای نباید باقی بماند: داده‌ی قبلی عیناً سر جایش است
        assertEquals(loansBefore, repository.allLoans.first())
        assertEquals(sharesBefore, repository.allShares.first())
        assertEquals(recordsBefore, repository.allRecords.first())
        assertTrue(repository.allLoans.first().none { it.id == 100L })
    }

    // ---------------------------------------------------------------- P3-10

    @Test
    fun p3_10_demoDataIsSeededOnlyOnceAndNeverRecreatedAfterDeletion() = runBlocking {
        // اولین اجرا (نصب تمیز): داده‌ی راهنما ساخته می‌شود
        repository.checkAndSeedInitialData()
        val seededLoans = repository.allLoans.first()
        assertEquals(3, seededLoans.size)
        assertEquals(2, repository.allUsers.first().size)

        // کاربر وام‌های دمو را پاک می‌کند (تکی یا «پاکسازی کامل وام‌ها»)
        seededLoans.forEach { repository.deleteLoan(it.id) }
        assertTrue(repository.allLoans.first().isEmpty())

        // اجرای بعدی اپ: seed دوباره نباید اتفاق بیفتد (باگ گزارش‌شده)
        repository.checkAndSeedInitialData()
        assertTrue(
            "پس از حذف توسط کاربر، داده‌ی دمو نباید دوباره ساخته شود",
            repository.allLoans.first().isEmpty()
        )
    }

    @Test
    fun p3_10_upgraderWithExistingDataGetsNoDemoDataAndFlagIsClosed() = runBlocking {
        // کاربر قدیمی که از قبل داده دارد (پرچم هنوز set نشده): وام دمو نباید اضافه شود
        insertSharedLoan()
        repository.checkAndSeedInitialData()
        assertEquals(1, repository.allLoans.first().size)

        // و پس از حذف داده‌هایش هم seed دوباره نباید بیاید
        repository.allLoans.first().forEach { repository.deleteLoan(it.id) }
        repository.checkAndSeedInitialData()
        assertTrue(repository.allLoans.first().isEmpty())
    }

    // ---------------------------------------------------------------- NB-14 (حذف NB-66)
    // تستِ «پاکسازی تمام وام‌ها» همراه با خود مسیر مرده (clearAllLoansAndReset) حذف شد —
    // فیکس bug.md/NB-66: تنها گزینهٔ بازنشانی، «بازنشانی کامل» است؛ اینوارینتِ
    // «رکورد تاریخچهٔ یتیم نمی‌ماند» همچنان در تست NB-41 زیر پوشش است.

    // ---------------------------------------------------------------- NB-41

    @Test
    fun nb41_fullReset_recreatesSingleDefaultPrimaryUserAndClearsAllTables() = runBlocking {
        // دادهٔ چند جدولی: کاربر مبنا + شریک + وام شراکتی با رکورد اقساط واقعی و تاریخچهٔ پرداخت
        // (کاربر مبنای اولیه باید وجود داشته باشد تا سناریوی NB-41 — حذف حتی کاربر مبنا — بازتولید شود)
        db.userProfileDao().insertUser(UserProfile(name = "من", isPrimary = true))
        val loan = insertSharedLoan(paidMonths = 3)
        repository.recordInstallmentPayment(currentLoan(loan.id), isIncrement = true, currentDate = ShamsiDate(1405, 8, 15))
        assertTrue(repository.allRecords.first().isNotEmpty())
        assertTrue(repository.allInstallments.first().isNotEmpty())
        assertTrue(db.userProfileDao().getAllUsersOnce().size >= 2)

        // بازنشانی کامل (NB-41) — همهٔ جداول + کاربران پاک و کاربر مبنا «من» ساخته می‌شود
        repository.clearAllDataAndCreateDefaultBaseUser()

        val users = db.userProfileDao().getAllUsersOnce()
        assertEquals(1, users.size)
        assertTrue("بعد از بازنشانی کامل دقیقاً یک کاربر مبنا وجود دارد", users.first().isPrimary)
        assertEquals("من", users.first().name)
        assertTrue("کاربر مبنا شناسهٔ عمومی معتبر دارد (F6)", PublicId.isValidUserId(users.first().publicId))
        assertTrue(repository.allLoans.first().isEmpty())
        assertTrue(repository.allShares.first().isEmpty())
        assertTrue(repository.allRecords.first().isEmpty())
        assertTrue(repository.allInstallments.first().isEmpty())

        // (بخش «فقط پاکسازی تمام وام‌ها» حذف شد — فیکس bug.md/NB-66: مسیر مرده)
    }

    // ---------------------------------------------------------------- F6 (شناسهٔ یکتای عمومی)

    @Test
    fun f6_backfillAssignsUniquePublicIdsAndLinksOwnersIdempotently() = runBlocking {
        // دادهٔ قدیمیِ بدون شناسه — مثل رکوردهای مهاجرت‌خورده از نسخهٔ ۴ دیتابیس
        val loanId = db.loanDao().insertLoan(
            Loan(title = "وام قدیمی", dueDay = 5, monthlyAmount = 1_000_000L, totalMonths = 12)
        )
        db.debtorShareDao().insertShare(
            DebtorShare(loanId = loanId, loanTitle = "وام قدیمی", personName = "علی", shareAmount = 500_000L)
        )
        db.userProfileDao().insertUser(UserProfile(name = "علی"))

        repository.backfillMissingPublicIds()

        val users = db.userProfileDao().getAllUsersOnce()
        val loans = repository.allLoans.first()
        val shares = repository.allShares.first()
        // همهٔ رکوردها شناسهٔ معتبر دارند
        assertTrue(users.all { PublicId.isValidUserId(it.publicId) })
        assertTrue(loans.all { PublicId.isValidLoanId(it.publicId) })
        assertTrue(shares.all { PublicId.isValidShareId(it.publicId) })
        // شناسه‌ها یکتا هستند
        assertEquals(users.size, users.map { it.publicId }.toSet().size)
        assertEquals(loans.size, loans.map { it.publicId }.toSet().size)
        assertEquals(shares.size, shares.map { it.publicId }.toSet().size)
        // پیوند سهم↔کاربر: سهمِ «علی» مالکش publicId کاربرِ «علی» است
        val aliUser = users.first { it.name == "علی" }
        val aliShare = shares.first { it.personName == "علی" }
        assertEquals(aliUser.publicId, aliShare.ownerPublicId)

        // idempotent — اجرای دوباره هیچ شناسه‌ای را عوض نمی‌کند
        repository.backfillMissingPublicIds()
        val users2 = db.userProfileDao().getAllUsersOnce()
        val loans2 = repository.allLoans.first()
        assertEquals(users.map { it.publicId }.toSet(), users2.map { it.publicId }.toSet())
        assertEquals(loans.map { it.publicId }.toSet(), loans2.map { it.publicId }.toSet())
    }

    @Test
    fun f6_newSavesGetPublicIdsAutomaticallyAndEditPreservesThem() = runBlocking {
        // ذخیرهٔ جدید از مسیر اصلی اپ: وام و سهم خودبه‌خود شناسه می‌گیرند
        val loan = insertSharedLoan(paidMonths = 2)
        val savedLoan = repository.allLoans.first().first { it.id == loan.id }
        assertTrue(PublicId.isValidLoanId(savedLoan.publicId))
        val savedShare = repository.allShares.first().first()
        assertTrue(PublicId.isValidShareId(savedShare.publicId))

        // ویرایش وام (حذف/درج دوبارهٔ سهم‌ها) نباید شناسه‌ها را عوض کند
        repository.saveLoanWithShares(
            savedLoan.copy(title = "وام ویرایش‌شده"),
            listOf(savedShare.copy(shareAmount = 600_000L))
        )
        val editedLoan = repository.allLoans.first().first { it.id == loan.id }
        val editedShare = repository.allShares.first().first()
        assertEquals("هویت وام نباید با edit عوض شود", savedLoan.publicId, editedLoan.publicId)
        assertEquals("هویت سهم نباید با edit عوض شود", savedShare.publicId, editedShare.publicId)
    }

    @Test
    fun f6_restoreKeepsValidPublicIdsAndBackfillsLegacyOnes() = runBlocking {
        // دستهٔ ۱: رکوردهای بکاپ جدید با شناسهٔ معتبر — باید دست‌نخورده حفظ شوند
        val userWithId = UserProfile(id = 1L, name = "علی", publicId = "U-aaa234")
        val loanWithId = Loan(id = 101L, title = "وام رستور", dueDay = 10, monthlyAmount = 2_000_000L, totalMonths = 12, publicId = "L-aaa2345")
        val shareWithId = DebtorShare(loanId = 101L, loanTitle = "وام رستور", personName = "علی", shareAmount = 1_000_000L, publicId = "S-aaa234", ownerPublicId = "U-aaa234")
        // دستهٔ ۲: رکوردهای بکاپ قدیمی بدون شناسه — باید شناسهٔ تازهٔ یکتا بگیرند
        val legacyUser = UserProfile(id = 2L, name = "مهدی")
        val legacyLoan = Loan(id = 102L, title = "وام قدیمی", dueDay = 15, monthlyAmount = 1_000_000L, totalMonths = 10)
        val legacyShare = DebtorShare(loanId = 102L, loanTitle = "وام قدیمی", personName = "مهدی", shareAmount = 500_000L)

        repository.restoreDatabaseSnapshot(
            users = listOf(userWithId, legacyUser),
            loans = listOf(loanWithId, legacyLoan),
            shares = listOf(shareWithId, legacyShare),
            records = emptyList()
        )

        val users = db.userProfileDao().getAllUsersOnce()
        val loans = repository.allLoans.first()
        val shares = repository.allShares.first()

        // شناسه‌های معتبر بکاپ عیناً حفظ شده‌اند (بازیابی idempotent)
        assertEquals("U-aaa234", users.first { it.name == "علی" }.publicId)
        assertEquals("L-aaa2345", loans.first { it.title == "وام رستور" }.publicId)
        assertEquals("S-aaa234", shares.first { it.personName == "علی" }.publicId)
        assertEquals("U-aaa234", shares.first { it.personName == "علی" }.ownerPublicId)

        // رکوردهای قدیمی شناسهٔ معتبر و یکتا گرفته‌اند
        val mehdiUser = users.first { it.name == "مهدی" }
        val legacyLoanRow = loans.first { it.title == "وام قدیمی" }
        val legacyShareRow = shares.first { it.personName == "مهدی" }
        assertTrue(PublicId.isValidUserId(mehdiUser.publicId))
        assertTrue(PublicId.isValidLoanId(legacyLoanRow.publicId))
        assertTrue(PublicId.isValidShareId(legacyShareRow.publicId))

        // سهم قدیمی بدون ownerPublicId به کاربر هم‌نامِ همین مجموعه پیوند خورده است
        assertEquals("سهم قدیمی باید به کاربر هم‌نام پیوند بخورد", mehdiUser.publicId, legacyShareRow.ownerPublicId)
    }

    // ---------------------------------------------------------------- NB-34+NB-29 (ادغام ایمپورت)

    /**
     * فیکس bug.md/NB-34 (+NB-29): حالت «ادغام» ایمپورت —
     *  ۱) اولین merge: موارد جدید درج می‌شوند؛ کاربر «علي» عربی‌نویس با کلید نامِ
     *     کانونی به همان «علی» مچ می‌شود و کاربر تکراری ساخته نمی‌شود؛
     *  ۲) merge دومِ همان فایل: idempotent — هیچ مورد جدیدی ساخته نمی‌شود؛
     *  ۳) merge نسخهٔ قدیمی (بدون publicId): همه با کلید fallback تطبیق می‌شوند؛
     *  ۴) merge با update=false: موارد تکراری رد می‌شوند و داده دست‌نخورده می‌ماند.
     */
    @Test
    fun nb34_mergeIdempotentAndLegacyFallbackMatching() = runBlocking {
        // دادهٔ «بکاپ»: علی با شناسهٔ یکتا + «علي» عربی‌نویس با شناسهٔ متفاوت +
        // دو وام (A با رکورد/قسط، C شراکتی با سهم رضا)
        val userAli = UserProfile(id = 11L, publicId = "U-aaa234", name = "علی", isPrimary = true)
        val userAliArabic = UserProfile(id = 12L, publicId = "U-bbb222", name = "\u0639\u0644\u064A") // «علي» با ي عربی
        val loanA = Loan(
            id = 21L, publicId = "L-aaa2345", title = "وام رستور",
            dueDay = 10, monthlyAmount = 4_000_000L, totalMonths = 12, paidMonths = 2,
            startYear = 1405, startMonth = 4, endYear = 1406, endMonth = 4,
            myShareAmount = 4_000_000L
        )
        val loanC = Loan(
            id = 23L, publicId = "L-ccc3333", title = "وام جدید ادغام",
            dueDay = 5, monthlyAmount = 2_000_000L, totalMonths = 6, paidMonths = 1,
            startYear = 1405, startMonth = 6, endYear = 1405, endMonth = 12,
            hasPartners = true
        )
        val shareReza = DebtorShare(
            id = 31L, publicId = "S-aaa234", ownerPublicId = "U-aaa234",
            loanId = 23L, loanTitle = "وام جدید ادغام", personName = "رضا",
            shareAmount = 1_000_000L, dueDay = 5
        )
        val recordA = PaymentRecord(
            loanId = 21L, loanTitle = "وام رستور", installmentNumber = 1,
            amountPaid = 4_000_000L, paymentDateShamsi = "1405/04/10", timestamp = 1_000L
        )
        val installmentA1 = LoanInstallment(
            loanId = 21L, installmentNumber = 1, year = 1405, month = 4,
            amount = 4_000_000L, paidAtTimestamp = 1_000L, paidDateShamsi = "1405/04/10"
        )
        val installmentA2 = LoanInstallment(
            loanId = 21L, installmentNumber = 2, year = 1405, month = 5,
            amount = 4_000_000L, paidAtTimestamp = 2_000L, paidDateShamsi = "1405/05/10"
        )
        val backupInstallments = listOf(installmentA1, installmentA2)

        // ۱) اولین merge — «علي» به‌جای درج دوباره، با نام کانونی به همان «علی» مچ و به‌روزرسانی می‌شود
        val s1 = repository.mergeFromBackup(
            users = listOf(userAli, userAliArabic),
            loans = listOf(loanA, loanC),
            shares = listOf(shareReza),
            records = listOf(recordA),
            installments = backupInstallments,
            updateDuplicates = true
        )
        assertEquals(1, s1.newUsers)
        assertEquals(1, s1.updatedUsers)
        assertEquals(2, s1.newLoans)
        assertEquals(1, s1.newShares)

        // نام عربی‌نویس کانونی ذخیره شده و کاربر تکراری ساخته نشده است
        val users1 = db.userProfileDao().getAllUsersOnce()
        assertEquals(1, users1.size)
        assertEquals("علی", users1.single().name)
        assertEquals("U-aaa234", users1.single().publicId)
        assertTrue("اینوارینت NB-4: بعد از merge دقیقاً یک کاربر مبنا", users1.single().isPrimary)

        val loans1 = repository.allLoans.first()
        assertEquals(2, loans1.size)
        assertEquals(1, repository.allShares.first().size)

        // اقساط واقعی وام تازه از خود بکاپ درج شده‌اند (نه بازسازی ترتیبی)
        val localLoanAId = loans1.first { it.publicId == "L-aaa2345" }.id
        assertEquals(
            2,
            db.loanInstallmentDao().getInstallmentsForLoanOnce(localLoanAId).size
        )
        // شمارنده‌ها با رکوردهای واقعی sync شده‌اند
        assertEquals(2, repository.allLoans.first().first { it.publicId == "L-aaa2345" }.paidMonths)

        // ۲) merge دومِ همان فایل — idempotent: هیچ مورد جدیدی ساخته نمی‌شود و تعدادها ثابت می‌مانند
        val s2 = repository.mergeFromBackup(
            users = listOf(userAli, userAliArabic),
            loans = listOf(loanA, loanC),
            shares = listOf(shareReza),
            records = listOf(recordA),
            installments = backupInstallments,
            updateDuplicates = true
        )
        assertEquals(0, s2.newTotal)
        assertEquals(1, db.userProfileDao().getAllUsersOnce().size)
        assertEquals(2, repository.allLoans.first().size)
        assertEquals(1, repository.allShares.first().size)

        // ۳) merge نسخهٔ قدیمی (بدون publicId) — همه با کلید fallback (نام کانونی / عنوان+مبلغ+ماه شروع) مچ می‌شوند
        val s3 = repository.mergeFromBackup(
            users = listOf(userAli.copy(publicId = "")),
            loans = listOf(loanA.copy(publicId = ""), loanC.copy(publicId = "")),
            shares = listOf(shareReza.copy(publicId = "")),
            records = listOf(recordA),
            installments = backupInstallments,
            updateDuplicates = true
        )
        assertEquals(0, s3.newTotal)
        assertEquals(1, db.userProfileDao().getAllUsersOnce().size)
        assertEquals(2, repository.allLoans.first().size)
        assertEquals(1, repository.allShares.first().size)

        // ۴) merge با update=false — همهٔ موارد تکراری رد می‌شوند و دادهٔ فعلی دست‌نخورده می‌ماند
        val s4 = repository.mergeFromBackup(
            users = listOf(userAli),
            loans = listOf(loanA.copy(paidMonths = 5), loanC),
            shares = listOf(shareReza),
            records = listOf(recordA),
            installments = backupInstallments,
            updateDuplicates = false
        )
        assertEquals(0, s4.newTotal)
        assertEquals(0, s4.updatedTotal)
        assertEquals(4, s4.skippedTotal) // ۱ کاربر + ۲ وام + ۱ سهم
        assertEquals(
            "وام ردشده نباید به‌روزرسانی شود",
            2,
            repository.allLoans.first().first { it.publicId == "L-aaa2345" }.paidMonths
        )
    }

    // ---------------------------------------------------------------- NB-36 (دفاع Repository: یکتایی نام و عنوان)

    @Test
    fun nb36_repositoryRejectsDuplicateUserName() = runBlocking {
        db.userProfileDao().insertUser(UserProfile(name = "علی", publicId = "U-tst345"))
        try {
            repository.saveUser(UserProfile(name = "علي")) // ي عربی — با کلید استاندارد یکسان است
            fail("نام تکراری باید در Repository رد شود")
        } catch (e: DuplicateNameException) {
            assertTrue(e.message!!.contains("علی"))
        }
        // هیچ رکوردی نباید ساخته شده باشد و نام دیگر مشکلی ندارد
        assertEquals(1, db.userProfileDao().getAllUsersOnce().size)
        repository.saveUser(UserProfile(name = "رضا"))
        assertEquals(2, db.userProfileDao().getAllUsersOnce().size)
    }

    @Test
    fun nb36_repositoryRejectsDuplicateLoanTitle() = runBlocking {
        insertLoanStartingTir(paidMonths = 0) // «وام تست اقساط واقعی»
        try {
            repository.saveLoanWithShares(
                Loan(title = "وام تست اقساط واقعی", dueDay = 10, monthlyAmount = 2_000_000L, totalMonths = 12),
                emptyList()
            )
            fail("عنوان تکراری باید در Repository رد شود")
        } catch (e: DuplicateNameException) {
            assertTrue(e.message!!.contains("وام تست اقساط واقعی"))
        }
        // ویرایشِ خودِ همان وام با همان عنوان نباید رد شود (self-exclusion)
        val loan = repository.allLoans.first().first()
        repository.saveLoanWithShares(loan.copy(monthlyAmount = 3_000_000L), emptyList())
        assertEquals(1, repository.allLoans.first().size)
        assertEquals(3_000_000L, repository.allLoans.first().first().monthlyAmount)
    }

    // ---------------------------------------------------------------- NB-35 (دفاع Repository: سهمِ بدون مالکِ تعریف‌شده)

    @Test
    fun nb35_newShareWithoutDefinedOwnerIsRejected() = runBlocking {
        // ۱) سهمِ «غریبه» بدون کاربرِ تعریف‌شده → کل ثبت وام رد می‌شود
        try {
            repository.saveLoanWithShares(
                Loan(title = "وام بدون مالک", dueDay = 10, monthlyAmount = 4_000_000L, totalMonths = 12),
                listOf(
                    DebtorShare(loanId = 0L, loanTitle = "", personName = "غریبه", shareAmount = 2_000_000L)
                )
            )
            fail("سهم بدون مالکِ تعریف‌شده باید رد شود")
        } catch (e: OwnerlessShareException) {
            assertTrue(e.message!!.contains("غریبه"))
        }
        // تراکنش اتمیک است: وام هم نباید ذخیره شده باشد
        assertEquals(0, repository.allLoans.first().size)

        // ۲) مسیر مثبت resolve-fallback: کاربر «زهرا» موجود است؛ سهم بدون
        //    ownerPublicId با نام او → پذیرفته و ownerPublicId در DB = publicId زهرا
        db.userProfileDao().insertUser(UserProfile(name = "زهرا", publicId = "U-zhr723"))
        val loanId = repository.saveLoanWithShares(
            Loan(title = "وام با مالک", dueDay = 10, monthlyAmount = 4_000_000L, totalMonths = 12),
            listOf(
                DebtorShare(loanId = 0L, loanTitle = "", personName = "زهرا", shareAmount = 2_000_000L)
            )
        )
        val savedShare = repository.allShares.first().first { it.loanId == loanId }
        assertEquals("U-zhr723", savedShare.ownerPublicId)

        // ۳) ویرایش همان وام با افزودن سهمِ جدیدِ بدون مالک → رد (شاخهٔ edit، فقط
        //    سهمِ بدون تطبیق؛ سهم‌های matched قدیمی permissive می‌مانند)
        val loan = repository.allLoans.first().first { it.id == loanId }
        val shares = repository.allShares.first().filter { it.loanId == loanId }
        try {
            repository.saveLoanWithShares(
                loan.copy(),
                shares + DebtorShare(loanId = loanId, loanTitle = "", personName = "مجهول", shareAmount = 1_000_000L)
            )
            fail("سهمِ جدیدِ بدون مالک در ویرایش هم باید رد شود")
        } catch (e: OwnerlessShareException) {
            assertTrue(e.message!!.contains("مجهول"))
        }
        // rollback: دادهٔ قبلی دست‌نخورده مانده است
        assertEquals(1, repository.allShares.first().filter { it.loanId == loanId }.size)
    }
    // ---------------------------------------------------------------- NB-37 (موج ۲ — هم‌ارزی مدل اقساط در ویرایش)

    @Test
    fun nb37_reconcileMatchesRealRecordsAndSyncsCounters() = runBlocking {
        val cur = ShamsiDate(1405, 8, 15) // آبان
        // بازتولید سناریوی کاربر: ۳ قسط ترتیبی (تیر/مرداد/شهریور) → برداشتن همهٔ تیک‌ها
        // → صفحهٔ اصلی همان لحظه صفر و پرچم «پرداخت ماه جاری» خاموش
        val loan = insertLoanStartingTir(paidMonths = 3)
        repository.saveLoanWithShares(currentLoan(loan.id), emptyList(), emptySet(), cur)
        var records = db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id)
        assertTrue(records.isEmpty())
        assertEquals(0, currentLoan(loan.id).paidMonths)
        assertFalse(currentLoan(loan.id).isCurrentMonthPaid)

        // تیکِ تنها یک ماه میانی (مرداد) → فقط همان ماه رکورد می‌شود
        repository.saveLoanWithShares(currentLoan(loan.id), emptyList(), setOf(1405 to 5), cur)
        records = db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id)
        assertEquals(listOf(5), records.map { it.month })
        assertEquals(1, currentLoan(loan.id).paidMonths)
        assertFalse(currentLoan(loan.id).isCurrentMonthPaid)

        // افزایش: مرداد + آبانِ ماهِ جاری → پرچم «پرداخت ماه جاری» هم روشن
        repository.saveLoanWithShares(currentLoan(loan.id), emptyList(), setOf(1405 to 5, 1405 to 8), cur)
        records = db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id).sortedBy { it.month }
        assertEquals(listOf(5, 8), records.map { it.month })
        assertEquals(2, currentLoan(loan.id).paidMonths)
        assertTrue(currentLoan(loan.id).isCurrentMonthPaid)

        // حفظ رکوردهای نامرتّب (مثل «فقط این ماه» وسط عقب‌ماندگی) + افزودن ماه جدید
        repository.saveLoanWithShares(
            currentLoan(loan.id), emptyList(),
            setOf(1405 to 4, 1405 to 5, 1405 to 6, 1405 to 8), cur
        )
        records = db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id).sortedBy { it.installmentNumber }
        assertEquals(listOf(1, 2, 3, 5), records.map { it.installmentNumber }) // تیر/مرداد/شهریور/آبان
    }

    @Test
    fun nb37_editWithoutTouchingMonthsLeavesRecordsUntouched() = runBlocking {
        val cur = ShamsiDate(1405, 8, 15)
        val loan = insertLoanStartingTir(paidMonths = 2) // تیر و مرداد
        val before = db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id)
            .sortedBy { it.installmentNumber }
        // ویرایشِ فقط مبلغ (مجموعهٔ ماه‌ها همان‌طور که دیالوگِ جدید پاس می‌دهد)
        val edited = currentLoan(loan.id).copy(monthlyAmount = 5_000_000L)
        repository.saveLoanWithShares(
            edited, emptyList(),
            before.map { it.year to it.month }.toSet(), cur
        )
        val after = db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id)
            .sortedBy { it.installmentNumber }
        assertEquals(before.map { it.month }, after.map { it.month })
        assertEquals(2, currentLoan(loan.id).paidMonths)
        assertEquals(5_000_000L, currentLoan(loan.id).monthlyAmount)
        // رکوردهای موجود دوباره نوشته نمی‌شوند (paidAt تغییر نمی‌کند)
        assertEquals(before.map { it.paidAtTimestamp }, after.map { it.paidAtTimestamp })
    }

    @Test
    fun nb37_durationReductionDropsOutOfRangeRecords() = runBlocking {
        val cur = ShamsiDate(1405, 8, 15)
        val loan = insertLoanStartingTir(paidMonths = 3) // تیر/مرداد/شهریور
        // کاهش مدت به ۲ ماه؛ ماهِ خارج از بازه (شهریور) از هدف کنار گذاشته و حذف می‌شود
        val edited = currentLoan(loan.id).copy(totalMonths = 2)
        repository.saveLoanWithShares(
            edited, emptyList(),
            setOf(1405 to 4, 1405 to 5, 1405 to 6), cur
        )
        val records = db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id)
            .sortedBy { it.installmentNumber }
        assertEquals(listOf(4, 5), records.map { it.month })
        assertEquals(2, currentLoan(loan.id).paidMonths)
        assertTrue(currentLoan(loan.id).isCompleted)
    }

    @Test
    fun nb47_toggleInstallmentMonthPaysTheExactClickedMonth() = runBlocking {
        val cur = ShamsiDate(1405, 8, 15) // آبان؛ وام تیرِ ۱۴۰۵: قسط ۱=تیر(۴)، ۲=مرداد(۵)، ۳=شهریور(۶)، ۴=مهر(۷)، ۵=آبان(۸)
        val loan = insertLoanStartingTir(paidMonths = 2) // رکوردهای واقعی: تیر و مرداد

        // کلیک روی نودِ «مهر» (قسط ۴، پرداخت‌نشده): باید همان مهر پرداخت شود،
        // نه اولین ماه بدون رکورد (شهریور) — رفتار قدیمیِ onNodeClick ترتیبی NB-47
        repository.toggleInstallmentMonth(currentLoan(loan.id), 1405, 7, cur)
        var records = db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id)
            .sortedBy { it.installmentNumber }
        assertEquals(listOf(4, 5, 7), records.map { it.month }) // مهر (۷) نه شهریور (۶)
        assertEquals(3, currentLoan(loan.id).paidMonths)
        assertFalse(currentLoan(loan.id).isCurrentMonthPaid) // آبان هنوز بی‌پرداخت

        // کلیک روی نودِ «شهریور» (قسط ۳): همان ماه درج می‌شود؛ اکنون تیر..مهر پیوسته
        repository.toggleInstallmentMonth(currentLoan(loan.id), 1405, 6, cur)
        records = db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id)
            .sortedBy { it.installmentNumber }
        assertEquals(listOf(4, 5, 6, 7), records.map { it.month })
        assertEquals(4, currentLoan(loan.id).paidMonths)

        // کلیک روی نودِ «مرداد» (قسط ۲، پرداخت‌شدهٔ میانی): فقط همان ماه حذف می‌شود،
        // نه آخرین رکورد (مهر) — باگ قدیمیِ «کلیک روی نود پرداخت‌شده = پس‌گرفتن آخرین قسط»
        repository.toggleInstallmentMonth(currentLoan(loan.id), 1405, 5, cur)
        records = db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id)
            .sortedBy { it.installmentNumber }
        assertEquals(listOf(4, 6, 7), records.map { it.month })
        assertEquals(3, currentLoan(loan.id).paidMonths)

        // ماهِ خارج از بازهٔ اقساط (آبان ۱۴۰۶ > خرداد ۱۴۰۶ = قسط ۱۲): بدون عملیات
        repository.toggleInstallmentMonth(currentLoan(loan.id), 1406, 8, cur)
        records = db.loanInstallmentDao().getInstallmentsForLoanOnce(loan.id)
        assertEquals(3, records.size)
        assertEquals(3, currentLoan(loan.id).paidMonths)
    }

    // ---------------------------------------------------------------- NB-49 و NB-50

    /** فیکس bug.md/NB-49: شناسهٔ نامعتبر نباید پرچم مبنای کاربران را پاک کند */
    @Test
    fun nb49_setPrimaryUserWithInvalidIdDoesNotClearPrimaryFlags() = runBlocking {
        val primaryId = db.userProfileDao().insertUser(UserProfile(name = "کاربر اصلی", isPrimary = true))
        val primaryBefore = repository.primaryUser.first()
        assertNotNull(primaryBefore)
        assertTrue(primaryBefore!!.isPrimary)

        // فراخوانی با شناسه ۰ یا منفی نباید پرچم مبنا را پاک کند
        repository.setPrimaryUser(0L)
        val primaryAfterZero = repository.primaryUser.first()
        assertNotNull(primaryAfterZero)
        assertEquals(primaryId, primaryAfterZero!!.id)
        assertTrue(primaryAfterZero.isPrimary)

        repository.setPrimaryUser(-1L)
        val primaryAfterNeg = repository.primaryUser.first()
        assertNotNull(primaryAfterNeg)
        assertEquals(primaryId, primaryAfterNeg!!.id)
    }

    /** فیکس bug.md/NB-50: کاربر مبنا تحت هیچ شرایطی از ریپازیتوری قابل حذف نیست */
    @Test
    fun nb50_cannotDeletePrimaryUser() = runBlocking {
        val primaryId = db.userProfileDao().insertUser(UserProfile(name = "کاربر اصلی", isPrimary = true))
        val primary = repository.primaryUser.first()
        assertNotNull(primary)

        val check = repository.checkCanDeleteUser(primaryId)
        assertFalse(check.canDelete)
        assertTrue(check.blockingLoanTitles.isNotEmpty())

        repository.deleteUser(primaryId)
        val primaryAfter = repository.primaryUser.first()
        assertNotNull(primaryAfter)
        assertEquals(primaryId, primaryAfter!!.id)
    }


    // ---------------------------------------------------------------- Phase 1–3 Data Integrity Tests

    @Test
    fun deleteLoan_removesOrphanPaymentRecords() = runBlocking {
        val loanId = repository.saveLoanWithShares(
            loan = Loan(
                title = "وام تست حذف",
                monthlyAmount = 4_000_000L,
                dueDay = 10,
                totalMonths = 12,
                paidMonths = 0,
                startYear = 1405,
                startMonth = 1
            ),
            shares = emptyList()
        )
        db.paymentRecordDao().insertRecord(
            com.aistudio.vamyar.model.PaymentRecord(
                loanId = loanId,
                loanTitle = "وام تست حذف",
                installmentNumber = 1,
                amountPaid = 4_000_000L,
                paymentDateShamsi = "1405/01/10"
            )
        )
        assertEquals(1, db.paymentRecordDao().getAllRecordsOnce().size)

        repository.deleteLoan(loanId)

        assertTrue(db.paymentRecordDao().getAllRecordsOnce().isEmpty())
        assertNull(db.loanDao().getLoanById(loanId))
    }

    @Test
    fun syncAllLoansForDate_updatesIsCurrentMonthPaidOnDateChange() = runBlocking {
        val loanId = repository.saveLoanWithShares(
            loan = Loan(
                title = "وام تست همگام‌سازی تاریخ",
                monthlyAmount = 5_000_000L,
                dueDay = 15,
                totalMonths = 12,
                paidMonths = 0,
                startYear = 1405,
                startMonth = 1
            ),
            shares = emptyList()
        )
        val month1 = ShamsiDate(1405, 1, 10)
        val month2 = ShamsiDate(1405, 2, 10)

        // Pay installment for month 1
        repository.toggleInstallmentMonth(currentLoan(loanId), 1405, 1, month1)
        assertTrue(currentLoan(loanId).isCurrentMonthPaid)

        // Advance date to month 2 -> isCurrentMonthPaid must become false
        repository.syncAllLoansForDate(month2)
        assertFalse(currentLoan(loanId).isCurrentMonthPaid)

        // Move date back to month 1 -> isCurrentMonthPaid must become true again
        repository.syncAllLoansForDate(month1)
        assertTrue(currentLoan(loanId).isCurrentMonthPaid)
    }

    @Test
    fun getDatabaseSnapshot_returnsConsistentCounts() = runBlocking {
        db.userProfileDao().insertUser(UserProfile(name = "کاربر اصلی", isPrimary = true))
        val loanId = repository.saveLoanWithShares(
            loan = Loan(
                title = "وام اسنپ‌شات",
                monthlyAmount = 6_000_000L,
                dueDay = 12,
                totalMonths = 10,
                paidMonths = 1,
                startYear = 1405,
                startMonth = 1
            ),
            shares = listOf(DebtorShare(loanId = 0L, personName = "شریک", shareAmount = 2_000_000L))
        )
        assertTrue(loanId > 0L)

        val snapshot = repository.getDatabaseSnapshot()
        assertEquals(1, snapshot.users.size)
        assertEquals(1, snapshot.loans.size)
        assertEquals(1, snapshot.shares.size)
    }
}
