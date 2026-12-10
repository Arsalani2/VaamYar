package com.aistudio.vamyar.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aistudio.vamyar.VamyarApp
import com.aistudio.vamyar.data.ArrearsMonth
import com.aistudio.vamyar.data.BackupRestoreManager
import com.aistudio.vamyar.data.CurrentMonthPayOutcome
import com.aistudio.vamyar.data.UserDeleteCheckResult
import com.aistudio.vamyar.domain.FinancialCalculator
import com.aistudio.vamyar.domain.SmartTipsEngine
import com.aistudio.vamyar.model.DebtorShare
import com.aistudio.vamyar.model.Loan
import com.aistudio.vamyar.model.LoanInstallment
import com.aistudio.vamyar.model.PaymentRecord
import com.aistudio.vamyar.model.UserProfile
import com.aistudio.vamyar.notification.InstallmentAlarmReceiver
import com.aistudio.vamyar.notification.NotificationHelper
import com.aistudio.vamyar.ui.components.LoanViewMode
import com.aistudio.vamyar.ui.theme.AppThemeMode
import com.aistudio.vamyar.ui.theme.ThemePreset
import com.aistudio.vamyar.util.AppPreferences
import com.aistudio.vamyar.util.BackupPreferences
import com.aistudio.vamyar.util.LiquidityForecast
import com.aistudio.vamyar.util.ShamsiDate
import com.aistudio.vamyar.util.ShamsiDateHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Immutable
data class FinancialOverview(
    val activeUserName: String = "کاربر من",
    val totalMonthlyDue: Long = 0L,
    val primaryUserMonthlyShare: Long = 0L,
    val primaryUserPaidThisMonth: Long = 0L,
    val primaryUserUnpaidRemainingThisMonth: Long = 0L,
    val othersMonthlyReceivables: Long = 0L,
    val othersReceivedThisMonth: Long = 0L,
    val othersRemainingUnpaid: Long = 0L,
    val totalDebtRemaining: Long = 0L,
    val primaryUserDebtRemaining: Long = 0L,
    val totalPaidSoFar: Long = 0L,
    val overallProgress: Float = 0f,
    val activeLoansCount: Int = 0,
    val completedLoansCount: Int = 0,
    val totalLoansCount: Int = 0
)

@Immutable
data class PersonReceivableSummary(
    val personName: String,
    val totalMonthlyShare: Long,
    val paidThisMonth: Long,
    val remainingUnpaidThisMonth: Long,
    val loansCount: Int,
    val isAllPaidCurrentMonth: Boolean,
    val shares: List<DebtorShare>
)

@Immutable
data class SmartFinancialTip(
    val title: String,
    val description: String,
    val type: TipType,
    val actionText: String? = null
)

enum class TipType {
    URGENT_DUE,
    COLLECTION_REMINDER,
    SNOWBALL_PAYOFF,
    LIQUIDITY_PLAN,
    LIQUIDITY_FORECAST,
    BUDGET_ADVICE
}

@Immutable
data class ArrearsPrompt(
    val loan: Loan,
    val arrearsMonths: List<ArrearsMonth>
)

enum class ImportMode(val titleFa: String) {
    REPLACE_ALL("جایگزینی کامل"),
    MERGE_UPDATE_DUPLICATES("ادغام — به‌روزرسانی موارد تکراری"),
    MERGE_SKIP_DUPLICATES("ادغام — رد کردن موارد تکراری")
}

@Immutable
data class ImportPreview(
    val userCount: Int,
    val loanCount: Int,
    val shareCount: Int,
    val recordCount: Int,
    val installmentCount: Int,
    val iconCount: Int,
    val newUsers: List<String>,
    val existingUsers: List<String>,
    val newLoans: List<String>,
    val existingLoans: List<String>,
    val newShareCount: Int,
    val exportedDate: String,
    val legacyMatch: Boolean
)

@Immutable
data class HomeUiState(
    val loans: List<Loan> = emptyList(),
    val allShares: List<DebtorShare> = emptyList(),
    val sharesByLoanId: Map<Long, List<DebtorShare>> = emptyMap(),
    val allUsers: List<UserProfile> = emptyList(),
    val allInstallments: List<LoanInstallment> = emptyList(),
    val installmentsByLoanId: Map<Long, List<LoanInstallment>> = emptyMap(),
    val currentShamsiDate: ShamsiDate = ShamsiDateHelper.getSystemShamsiDate(),
    val overview: FinancialOverview = FinancialOverview(),
    val smartTips: List<SmartFinancialTip> = emptyList(),
    val liquidityForecast: LiquidityForecast? = null,
    val viewMode: LoanViewMode = LoanViewMode.RECTANGLE,
    val usePersianDigits: Boolean = true,
    val compactThousands: Boolean = false,
    val arrearsPrompt: ArrearsPrompt? = null
)

@Immutable
data class ReceivablesUiState(
    val personSummaries: List<PersonReceivableSummary> = emptyList(),
    val activeUserName: String = "من",
    val currentShamsiDate: ShamsiDate = ShamsiDateHelper.getSystemShamsiDate(),
    val usePersianDigits: Boolean = true,
    val compactThousands: Boolean = false
)

@Immutable
data class SettingsUiState(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val themePreset: ThemePreset = ThemePreset.EMERALD_GOLD,
    val usePersianDigits: Boolean = true,
    val compactThousands: Boolean = false,
    val currentShamsiDate: ShamsiDate = ShamsiDateHelper.getSystemShamsiDate(),
    val users: List<UserProfile> = emptyList(),
    val reminderHour: Int = 10,
    val reminderMinute: Int = 0
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as VamyarApp
    private val repository = app.repository
    private val appPreferences = AppPreferences(application)
    private val backupRestoreManager = BackupRestoreManager(app, repository)

    val allLoans: StateFlow<List<Loan>> = repository.allLoans
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allShares: StateFlow<List<DebtorShare>> = repository.allShares
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allRecords: StateFlow<List<PaymentRecord>> = repository.allRecords
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allInstallments: StateFlow<List<LoanInstallment>> = repository.allInstallments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allUsers: StateFlow<List<UserProfile>> = repository.allUsers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val primaryUser: StateFlow<UserProfile?> = repository.primaryUser
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _loanViewMode = MutableStateFlow(appPreferences.loanViewMode)
    val loanViewMode: StateFlow<LoanViewMode> = _loanViewMode.asStateFlow()

    private val _hasSeenAppGuide = MutableStateFlow(appPreferences.hasSeenAppGuide)
    val hasSeenAppGuide: StateFlow<Boolean> = _hasSeenAppGuide.asStateFlow()

    private val _currentShamsiDate = MutableStateFlow(
        ShamsiDateHelper.getEffectiveShamsiDate(appPreferences)
    )
    val currentShamsiDate: StateFlow<ShamsiDate> = _currentShamsiDate.asStateFlow()

    private val _arrearsPrompt = MutableStateFlow<ArrearsPrompt?>(null)
    val arrearsPrompt: StateFlow<ArrearsPrompt?> = _arrearsPrompt.asStateFlow()

    private val _isCustomDateActive = MutableStateFlow(appPreferences.isCustomDateEnabled)
    val isCustomDateActive: StateFlow<Boolean> = _isCustomDateActive.asStateFlow()

    private val _themeMode = MutableStateFlow(appPreferences.themeMode)
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    private val _themePreset = MutableStateFlow(appPreferences.themePreset)
    val themePreset: StateFlow<ThemePreset> = _themePreset.asStateFlow()

    private val _usePersianDigits = MutableStateFlow(appPreferences.usePersianDigits)
    val usePersianDigits: StateFlow<Boolean> = _usePersianDigits.asStateFlow()

    private val _compactThousands = MutableStateFlow(appPreferences.compactThousands)
    val compactThousands: StateFlow<Boolean> = _compactThousands.asStateFlow()

    private val _reminderHour = MutableStateFlow(appPreferences.reminderHour)
    val reminderHour: StateFlow<Int> = _reminderHour.asStateFlow()

    private val _reminderMinute = MutableStateFlow(appPreferences.reminderMinute)
    val reminderMinute: StateFlow<Int> = _reminderMinute.asStateFlow()

    private val _errorMessages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val errorMessages: SharedFlow<String> = _errorMessages.asSharedFlow()

    init {
        viewModelScope.launch {
            while (isActive) {
                delay(60_000)
                refreshCurrentShamsiDate()
            }
        }
    }

    private val sharesByLoanId: StateFlow<Map<Long, List<DebtorShare>>> = allShares
        .map { list -> list.groupBy { it.loanId } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val installmentsByLoanId: StateFlow<Map<Long, List<LoanInstallment>>> = allInstallments
        .map { list -> list.groupBy { it.loanId } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val financialOverview: StateFlow<FinancialOverview> = combine(
        allLoans,
        allShares,
        sharesByLoanId,
        primaryUser
    ) { loans, shares, groupedShares, primary ->
        val activeUserName = primary?.name ?: "کاربر من"
        FinancialCalculator.computeFinancialOverview(
            loans = loans,
            shares = shares,
            sharesByLoanId = groupedShares,
            activeUserName = activeUserName
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FinancialOverview())

    val personSummaries: StateFlow<List<PersonReceivableSummary>> = combine(
        allShares,
        allLoans,
        primaryUser
    ) { shares, loans, primary ->
        val activeUserName = primary?.name ?: "کاربر من"
        FinancialCalculator.computePersonSummaries(
            loans = loans,
            shares = shares,
            activeUserName = activeUserName
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val liquidityForecast: StateFlow<LiquidityForecast?> = combine(
        allLoans,
        sharesByLoanId,
        allInstallments,
        primaryUser,
        currentShamsiDate
    ) { loans, groupedShares, installments, primary, curDate ->
        val userName = primary?.name ?: "کاربر من"
        FinancialCalculator.buildLiquidityForecast(
            loans = loans,
            sharesByLoanId = groupedShares,
            installments = installments,
            activeUserName = userName,
            curDate = curDate
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val smartFinancialTips: StateFlow<List<SmartFinancialTip>> = combine(
        combine(allLoans, allShares, sharesByLoanId, ::Triple),
        combine(primaryUser, currentShamsiDate, ::Pair),
        combine(usePersianDigits, compactThousands, ::Pair),
        liquidityForecast
    ) { (loans, shares, groupedShares), (primary, curDate), (usePersian, compact), forecast ->
        val activeUserName = primary?.name ?: "کاربر من"
        SmartTipsEngine.generateTips(
            loans = loans,
            shares = shares,
            sharesByLoanId = groupedShares,
            activeUserName = activeUserName,
            curDate = curDate,
            usePersian = usePersian,
            compact = compact,
            forecast = forecast
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Tab-scoped immutable UI states to isolate Compose recompositions per tab
    val homeUiState: StateFlow<HomeUiState> = combine(
        combine(allLoans, allShares, sharesByLoanId, allUsers) { loans, shares, groupedShares, users ->
            HomeDataPart1(loans, shares, groupedShares, users)
        },
        combine(allInstallments, installmentsByLoanId, currentShamsiDate, arrearsPrompt) { installments, groupedInst, date, prompt ->
            HomeDataPart2(installments, groupedInst, date, prompt)
        },
        combine(financialOverview, smartFinancialTips, liquidityForecast) { overview, tips, forecast ->
            Triple(overview, tips, forecast)
        },
        combine(loanViewMode, usePersianDigits, compactThousands, ::Triple)
    ) { p1, p2, (overview, tips, forecast), (viewMode, persian, compact) ->
        HomeUiState(
            loans = p1.loans,
            allShares = p1.shares,
            sharesByLoanId = p1.sharesByLoanId,
            allUsers = p1.users,
            allInstallments = p2.installments,
            installmentsByLoanId = p2.installmentsByLoanId,
            currentShamsiDate = p2.date,
            overview = overview,
            smartTips = tips,
            liquidityForecast = forecast,
            viewMode = viewMode,
            usePersianDigits = persian,
            compactThousands = compact,
            arrearsPrompt = p2.arrearsPrompt
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    val receivablesUiState: StateFlow<ReceivablesUiState> = combine(
        personSummaries,
        primaryUser,
        currentShamsiDate,
        usePersianDigits,
        compactThousands
    ) { summaries, primary, curDate, persian, compact ->
        ReceivablesUiState(
            personSummaries = summaries,
            activeUserName = primary?.name ?: "من",
            currentShamsiDate = curDate,
            usePersianDigits = persian,
            compactThousands = compact
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ReceivablesUiState())

    val settingsUiState: StateFlow<SettingsUiState> = combine(
        combine(themeMode, themePreset, usePersianDigits, compactThousands) { mode, preset, persian, compact ->
            SettingsPrefsPart(mode, preset, persian, compact)
        },
        currentShamsiDate,
        allUsers,
        combine(reminderHour, reminderMinute, ::Pair)
    ) { prefs, curDate, users, (hour, minute) ->
        SettingsUiState(
            themeMode = prefs.themeMode,
            themePreset = prefs.themePreset,
            usePersianDigits = prefs.usePersianDigits,
            compactThousands = prefs.compactThousands,
            currentShamsiDate = curDate,
            users = users,
            reminderHour = hour,
            reminderMinute = minute
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SettingsUiState())

    private data class HomeDataPart1(
        val loans: List<Loan>,
        val shares: List<DebtorShare>,
        val sharesByLoanId: Map<Long, List<DebtorShare>>,
        val users: List<UserProfile>
    )

    private data class HomeDataPart2(
        val installments: List<LoanInstallment>,
        val installmentsByLoanId: Map<Long, List<LoanInstallment>>,
        val date: ShamsiDate,
        val arrearsPrompt: ArrearsPrompt?
    )

    private data class SettingsPrefsPart(
        val themeMode: AppThemeMode,
        val themePreset: ThemePreset,
        val usePersianDigits: Boolean,
        val compactThousands: Boolean
    )

    fun refreshCurrentShamsiDate() {
        val effective = ShamsiDateHelper.getEffectiveShamsiDate(appPreferences)
        if (effective != _currentShamsiDate.value) {
            _currentShamsiDate.value = effective
            viewModelScope.launch {
                runCatching { repository.syncAllLoansForDate(effective) }
            }
        }
    }

    fun syncDateWithSystem() {
        appPreferences.clearCustomDate()
        _isCustomDateActive.value = false
        val systemDate = ShamsiDateHelper.getSystemShamsiDate()
        _currentShamsiDate.value = systemDate
        viewModelScope.launch {
            runCatching { repository.syncAllLoansForDate(systemDate) }
        }
    }

    fun setCustomShamsiDate(date: ShamsiDate) {
        appPreferences.setCustomDate(date.year, date.month, date.day)
        _isCustomDateActive.value = true
        _currentShamsiDate.value = date
        viewModelScope.launch {
            runCatching { repository.syncAllLoansForDate(date) }
        }
    }

    fun setLoanViewMode(mode: LoanViewMode) {
        _loanViewMode.value = mode
        appPreferences.loanViewMode = mode
    }

    fun setPrimaryUser(userId: Long) {
        viewModelScope.launch {
            repository.setPrimaryUser(userId)
        }
    }

    fun saveUser(user: UserProfile) {
        viewModelScope.launch {
            try {
                repository.saveUser(user)
            } catch (e: Exception) {
                Log.w("VamyarViewModel", "saveUser رد شد: ${e.message}")
                _errorMessages.tryEmit(e.message ?: "خطا در ذخیره اطلاعات کاربر")
            }
        }
    }

    suspend fun checkCanDeleteUser(userId: Long): UserDeleteCheckResult =
        repository.checkCanDeleteUser(userId)

    fun deleteUser(userId: Long) {
        viewModelScope.launch {
            repository.deleteUser(userId)
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        _themeMode.value = mode
        appPreferences.themeMode = mode
    }

    fun setThemePreset(preset: ThemePreset) {
        _themePreset.value = preset
        appPreferences.themePreset = preset
    }

    fun setUsePersianDigits(usePersian: Boolean) {
        _usePersianDigits.value = usePersian
        appPreferences.usePersianDigits = usePersian
    }

    fun setCompactThousands(compact: Boolean) {
        _compactThousands.value = compact
        appPreferences.compactThousands = compact
    }

    fun dismissAppGuide() {
        _hasSeenAppGuide.value = true
        appPreferences.hasSeenAppGuide = true
    }

    fun toggleLoanCurrentMonthPaid(loan: Loan) {
        viewModelScope.launch {
            val cur = _currentShamsiDate.value
            when (val outcome = repository.payCurrentMonthSmart(loan, cur)) {
                is CurrentMonthPayOutcome.NeedsArrearsChoice -> {
                    _arrearsPrompt.value = ArrearsPrompt(loan, outcome.arrears)
                }
                else -> {}
            }
        }
    }

    fun payOnlyCurrentMonth(loan: Loan) {
        viewModelScope.launch {
            val cur = _currentShamsiDate.value
            repository.payInstallmentMonth(loan, cur.year, cur.month, cur)
            _arrearsPrompt.value = null
        }
    }

    fun payAllArrearsAndCurrent(loan: Loan) {
        viewModelScope.launch {
            repository.payArrearsAndCurrentMonth(loan, _currentShamsiDate.value)
            _arrearsPrompt.value = null
        }
    }

    fun dismissArrearsPrompt() {
        _arrearsPrompt.value = null
    }

    fun incrementPaidInstallment(loan: Loan) {
        viewModelScope.launch {
            repository.recordInstallmentPayment(loan, isIncrement = true, currentDate = _currentShamsiDate.value)
        }
    }

    fun decrementPaidInstallment(loan: Loan) {
        viewModelScope.launch {
            repository.recordInstallmentPayment(loan, isIncrement = false, currentDate = _currentShamsiDate.value)
        }
    }

    fun toggleInstallmentMonth(loan: Loan, year: Int, month: Int) {
        viewModelScope.launch {
            repository.toggleInstallmentMonth(loan, year, month, _currentShamsiDate.value)
        }
    }

    fun saveLoan(loan: Loan, shares: List<DebtorShare>, paidYearMonths: Set<Pair<Int, Int>>) {
        viewModelScope.launch {
            try {
                repository.saveLoanWithShares(loan, shares, paidYearMonths, _currentShamsiDate.value)
            } catch (e: Exception) {
                Log.w("VamyarViewModel", "saveLoan رد شد: ${e.message}")
                _errorMessages.tryEmit(e.message ?: "خطا در ذخیره اطلاعات وام")
            }
        }
    }

    fun deleteLoan(loanId: Long) {
        viewModelScope.launch {
            repository.deleteLoan(loanId)
        }
    }

    fun toggleDebtorPaid(shareId: Long, isPaid: Boolean) {
        viewModelScope.launch {
            val monthName = if (isPaid) _currentShamsiDate.value.monthName else ""
            repository.updateDebtorPaidStatus(shareId, isPaid, monthName)
        }
    }

    fun fullResetAllDataAndRecreateBaseUser() {
        viewModelScope.launch {
            repository.clearAllDataAndCreateDefaultBaseUser()
        }
    }

    suspend fun exportBackupJson(): String {
        val prefs = BackupPreferences(
            themeMode = _themeMode.value.name,
            themePreset = _themePreset.value.name,
            usePersianDigits = _usePersianDigits.value,
            compactThousands = _compactThousands.value,
            customYear = _currentShamsiDate.value.year,
            customMonth = _currentShamsiDate.value.month,
            customDay = _currentShamsiDate.value.day,
            isCustomDateEnabled = isCustomDateActive.value
        )
        return backupRestoreManager.exportBackupJson(prefs, _currentShamsiDate.value)
    }

    suspend fun prepareImportPreview(jsonString: String): Result<ImportPreview> =
        backupRestoreManager.prepareImportPreview(jsonString)

    suspend fun importBackupJson(jsonString: String, mode: ImportMode = ImportMode.REPLACE_ALL): Result<String> =
        backupRestoreManager.importBackupJson(jsonString, mode) { prefs ->
            setThemeMode(runCatching { AppThemeMode.valueOf(prefs.themeMode) }.getOrDefault(_themeMode.value))
            setThemePreset(runCatching { ThemePreset.valueOf(prefs.themePreset) }.getOrDefault(_themePreset.value))
            setUsePersianDigits(prefs.usePersianDigits)
            setCompactThousands(prefs.compactThousands)
            if (prefs.isCustomDateEnabled) {
                setCustomShamsiDate(ShamsiDate(prefs.customYear, prefs.customMonth, prefs.customDay))
            } else {
                syncDateWithSystem()
            }
        }

    fun setReminderTime(hour: Int, minute: Int) {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        appPreferences.reminderHour = safeHour
        appPreferences.reminderMinute = safeMinute
        _reminderHour.value = safeHour
        _reminderMinute.value = safeMinute
        NotificationHelper.scheduleDailyCheck(app)
    }

    fun sendTestNotification(context: Context) {
        val intent = Intent(context, InstallmentAlarmReceiver::class.java).apply {
            action = InstallmentAlarmReceiver.ACTION_TEST_NOTIFICATION
        }
        context.sendBroadcast(intent)
    }
}
