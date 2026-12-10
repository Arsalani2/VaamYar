package com.aistudio.vamyar

import android.app.Application
import android.util.Log
import com.aistudio.vamyar.data.AppDatabase
import com.aistudio.vamyar.data.LoanRepository
import com.aistudio.vamyar.notification.NotificationHelper
import com.aistudio.vamyar.util.AppPreferences
import com.aistudio.vamyar.util.AutoBackupHelper
import com.aistudio.vamyar.util.CrashLogHelper
import com.aistudio.vamyar.util.MonthlyRolloverHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class VamyarApp : Application() {

    lateinit var repository: LoanRepository
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()

        CrashLogHelper.installDefaultHandler(this)

        val database = AppDatabase.getDatabase(this)
        repository = LoanRepository(
            loanDao = database.loanDao(),
            debtorShareDao = database.debtorShareDao(),
            paymentRecordDao = database.paymentRecordDao(),
            userProfileDao = database.userProfileDao(),
            database = database,
            appPreferences = AppPreferences(this)
        )

        NotificationHelper.createNotificationChannel(this)

        appScope.launch {
            runCatching {
                NotificationHelper.scheduleDailyCheck(this@VamyarApp)
                MonthlyRolloverHelper.rolloverIfNeeded(this@VamyarApp)
                repository.checkAndSeedInitialData()
                repository.backfillMissingPublicIds()
                AutoBackupHelper.performAutoBackupIfNeeded(this@VamyarApp, repository)
            }.onFailure { e ->
                Log.e("VamyarApp", "Startup initialization failed", e)
            }
        }
    }
}
