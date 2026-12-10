package com.aistudio.vamyar.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aistudio.vamyar.data.AppDatabase
import com.aistudio.vamyar.model.LoanShareCalculator
import com.aistudio.vamyar.util.AppPreferences
import com.aistudio.vamyar.util.MonthlyRolloverHelper
import com.aistudio.vamyar.util.NumberFormatter
import com.aistudio.vamyar.util.ShamsiDateHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

class InstallmentAlarmReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_CHECK_INSTALLMENTS = "com.aistudio.vamyar.CHECK_INSTALLMENTS"
        const val ACTION_TEST_NOTIFICATION = "com.aistudio.vamyar.TEST_NOTIFICATION"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == ACTION_TEST_NOTIFICATION) {
            NotificationHelper.showNotification(
                context = context,
                title = "تست اعلان وام‌یار 🔔",
                message = "اعلان‌های سررسید اقساط با موفقیت فعال هستند و به موقع شما را مطلع خواهند کرد."
            )
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                MonthlyRolloverHelper.rolloverIfNeeded(context)

                val db = AppDatabase.getDatabase(context)
                val loans = db.loanDao().getAllActiveLoans().firstOrNull() ?: emptyList()
                val prefs = AppPreferences(context)
                val usePersianDigits = prefs.usePersianDigits
                val compactThousands = prefs.compactThousands
                val currentShamsi = ShamsiDateHelper.getEffectiveShamsiDate(prefs)
                val today = currentShamsi.day

                val daysInCurrentMonth = ShamsiDateHelper.getDaysInShamsiMonth(currentShamsi.year, currentShamsi.month)
                val tomorrowIsNextMonth = today >= daysInCurrentMonth
                val tomorrowDay = if (tomorrowIsNextMonth) 1 else today + 1
                val tomorrowMonthName = if (tomorrowIsNextMonth) {
                    ShamsiDateHelper.getMonthName(if (currentShamsi.month == 12) 1 else currentShamsi.month + 1)
                } else {
                    currentShamsi.monthName
                }

                val activeLoans = loans.filter { !it.isCompleted }
                val tomorrowYear = if (tomorrowIsNextMonth) {
                    if (currentShamsi.month == 12) currentShamsi.year + 1 else currentShamsi.year
                } else {
                    currentShamsi.year
                }
                val tomorrowMonth = if (tomorrowIsNextMonth) {
                    if (currentShamsi.month == 12) 1 else currentShamsi.month + 1
                } else {
                    currentShamsi.month
                }
                val dueToday = activeLoans.filter {
                    !it.isCurrentMonthPaid &&
                        ShamsiDateHelper.effectiveDueDay(currentShamsi.year, currentShamsi.month, it.dueDay) == today
                }
                val dueTomorrow = activeLoans.filter {
                    ShamsiDateHelper.effectiveDueDay(tomorrowYear, tomorrowMonth, it.dueDay) == tomorrowDay &&
                        (tomorrowIsNextMonth || !it.isCurrentMonthPaid)
                }

                if (dueToday.isNotEmpty()) {
                    val titles = dueToday.joinToString("، ") { it.title }
                    val totalAmount = dueToday.sumOf { loan ->
                        if (loan.hasPartners) {
                            val shares = db.debtorShareDao().getSharesForLoanOnce(loan.id)
                            LoanShareCalculator.computeMyShare(loan, shares)
                        } else {
                            loan.monthlyAmount
                        }
                    }
                    NotificationHelper.showNotification(
                        context = context,
                        title = "سررسید قسط امروز (${NumberFormatter.formatNumber(today, usePersianDigits)} ${currentShamsi.monthName})",
                        message = "امروز موعد پرداخت $titles به مبلغ ${NumberFormatter.formatPrice(totalAmount, usePersian = usePersianDigits, compactThousands = compactThousands)} است.",
                        id = 1002
                    )
                }
                if (dueTomorrow.isNotEmpty()) {
                    val titles = dueTomorrow.joinToString("، ") { it.title }
                    NotificationHelper.showNotification(
                        context = context,
                        title = "یادآوری: سررسید فردا (${NumberFormatter.formatNumber(tomorrowDay, usePersianDigits)} $tomorrowMonthName) ⏰",
                        message = "فردا موعد پرداخت $titles فرا می‌رسد.",
                        id = 1003
                    )
                }
            } catch (_: Exception) {
            } finally {
                NotificationHelper.scheduleDailyCheck(context)
                pendingResult.finish()
            }
        }
    }
}
