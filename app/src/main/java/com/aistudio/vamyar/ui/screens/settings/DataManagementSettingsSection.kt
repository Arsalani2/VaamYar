@file:OptIn(ExperimentalMaterial3Api::class)

package com.aistudio.vamyar.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.aistudio.vamyar.ui.theme.AppElevation
import com.aistudio.vamyar.util.CrashLogHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

internal fun LazyListScope.dataManagementSettingsSection(
    context: Context,
    coroutineScope: CoroutineScope,
    brandViolet: Color,
    brandIndigo: Color,
    usePersianDigits: Boolean,
    reminderTimeLabel: String,
    crashLogCount: Int,
    autoBackupSummary: String,
    crashSummary: String,
    showTroubleshootingExpanded: Boolean,
    onToggleTroubleshooting: () -> Unit,
    onCrashLogsCleared: () -> Unit,
    onLaunchExportDocument: (String) -> Unit,
    onLaunchImportDocument: () -> Unit,
    onExportBackup: suspend () -> String,
    onOpenReminderTimePicker: () -> Unit,
    onTestNotification: () -> Unit,
    onOpenOemBatteryGuide: () -> Unit,
    onOpenFullResetDialog: () -> Unit
) {
    // Card 1: Backup & Restore
    item {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("card_backup_restore"),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = AppElevation.Card), // فیکس bug.md/NB-55
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "پشتیبان‌گیری",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "خروجی استاندارد JSON همراه با هش SHA-256",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(brandViolet.copy(alpha = 0.1f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudDownload,
                            contentDescription = null,
                            tint = brandViolet,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "شامل: وام‌ها، طرفین حساب، اقساط و تنظیمات کلی",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                // Action 1: Save Backup (Gradient Button)
                Surface(
                    onClick = {
                        val timestamp = System.currentTimeMillis()
                        onLaunchExportDocument("VaamYar_Backup_${timestamp}.json")
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Transparent,
                    shadowElevation = AppElevation.Card, // فیکس bug.md/NB-55
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    listOf(brandViolet, brandIndigo)
                                )
                            )
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Save,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "ذخیره پشتیبان",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }

                // Action 2: Restore Data
                Surface(
                    onClick = {
                        onLaunchImportDocument()
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface, // فیکس bug.md/NB-45
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.FileOpen,
                            contentDescription = null,
                            tint = brandViolet,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "بازگردانی اطلاعات",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = brandViolet
                        )
                    }
                }

                // Action 3: Share Backup
                Surface(
                    onClick = {
                        coroutineScope.launch {
                            try {
                                val shareUri = withContext(Dispatchers.IO) {
                                    val backupDir = File(context.cacheDir, "backup").apply { mkdirs() }
                                    backupDir.listFiles()?.forEach { it.delete() }
                                    val backupFile = File(backupDir, "VaamYar_Backup_${System.currentTimeMillis()}.json")
                                    backupFile.writeText(onExportBackup(), Charsets.UTF_8)
                                    FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        backupFile
                                    )
                                }
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "application/json"
                                    putExtra(Intent.EXTRA_STREAM, shareUri)
                                    putExtra(Intent.EXTRA_SUBJECT, "فایل پشتیبان وام‌یار")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "ارسال و اشتراک فایل پشتیبان"))
                            } catch (e: Exception) {
                                Toast.makeText(context, "خطا در اشتراک‌گذاری: ${e.message}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "اشتراک‌گذاری فایل پشتیبان",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // فیکس bug.md/NB-62: «پشتیبان‌گیری خودکار هفتگی» (SB-07) از
                // کارتِ جدا به همین کارتِ پشتیبان‌گیری ادغام شد؛ متن هشدار
                // صادقانه هم حذف شد چون طبق NB-63 پشتیبان‌های خودکار دیگر در
                // حافظهٔ خصوصی برنامه نیستند و با حذف برنامه از بین نمی‌روند.
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Backup,
                        contentDescription = null,
                        tint = brandViolet,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "پشتیبان‌گیری خودکار هفتگی",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = autoBackupSummary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "هر هفته که برنامه را باز کنید، یک نسخهٔ پشتیبان کامل در پوشهٔ Documents/VaamYar گوشی ذخیره می‌شود (۳ نسخهٔ آخر می‌ماند) و با حذف برنامه از بین نمی‌رود.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    // Card 2: Data Management & Reset
    item {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("card_reset_management"),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = AppElevation.Card), // فیکس bug.md/NB-55
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "مدیریت داده‌ها و بازنشانی",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.outlineVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // فیکس bug.md/NB-66: دکمهٔ «پاکسازی وام‌ها (شروع خام برنامه)»
                // حذف شد — تنها مسیر بازنشانیِ باقی‌مانده «بازنشانی کامل» است
                // و کل زنجیرهٔ مردهٔ onClearAllLoans پاک‌سازی شد.

                // Full Reset Button
                Surface(
                    onClick = { onOpenFullResetDialog() },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface, // فیکس bug.md/NB-45
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.RestartAlt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "بازنشانی کامل",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    // فیکس bug.md/NB-66: کارت جداگانهٔ «بکاپ خودکار هفتگی» (Card 2.6)
    // حذف شد — محتوایش طبق NB-62 داخل کارت «پشتیبان‌گیری» ادغام شد.

    // Card 2.5: عیب‌یابی و گزارش خطا (فیکس bug.md/SB-04)
    item {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("card_troubleshooting"),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = AppElevation.Card), // فیکس bug.md/NB-55
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // فیکس bug.md/NB-65: هدر کارت عیب‌یابی بازشو/بسته‌شو شد —
                // کل هدر لمس‌پذیر است و جهت chevron وضعیت را نشان می‌دهد.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleTroubleshooting() },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "عیب‌یابی و گزارش خطا",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.outlineVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.BugReport,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Icon(
                        imageVector = if (showTroubleshootingExpanded) Icons.Default.KeyboardArrowUp
                        else Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // فیکس bug.md/NB-65: محتوای عیب‌یابی فقط در حالت باز دیده می‌شود
                AnimatedVisibility(visible = showTroubleshootingExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {

                // خلاصهٔ آخرین کرش (یا «هیچ خطایی ثبت نشده است.»)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (crashLogCount > 0) {
                            crashSummary
                        } else {
                            CrashLogHelper.NO_CRASH_RECORDED_TEXT
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                // اشتراک آخرین گزارش خطا — فقط با خواست کاربر و از طریق
                // FileProvider (متن لاگ هرگز خودکار به بیرون ارسال نمی‌شود).
                Surface(
                    onClick = {
                        val latest = CrashLogHelper.latestCrashLog(context)
                        if (latest != null) {
                            val shareUri = FileProvider.getUriForFile(
                                context,
                                "${context.packageName}.fileprovider",
                                latest
                            )
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_STREAM, shareUri)
                                putExtra(Intent.EXTRA_SUBJECT, "گزارش خطای وام‌یار")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(shareIntent, "اشتراک گزارش خطا"))
                        } else {
                            Toast.makeText(context, CrashLogHelper.NO_CRASH_RECORDED_TEXT, Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = crashLogCount > 0,
                    shape = RoundedCornerShape(16.dp),
                    color = brandViolet.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, brandViolet.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            tint = brandViolet,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "اشتراک گزارش خطا",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = brandViolet
                        )
                    }
                }

                // پاک‌کردن لاگ‌ها
                Surface(
                    onClick = {
                        if (CrashLogHelper.clearCrashLogs(context)) {
                            onCrashLogsCleared()
                            Toast.makeText(context, "لاگ‌های خطا پاک شدند", Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = crashLogCount > 0,
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "پاک‌کردن لاگ‌ها",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                    }
                }
            }
        }
    }

    // Card 3: Notifications & Daily Reminder Time
    item {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("card_notifications"),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = AppElevation.Card), // فیکس bug.md/NB-55
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "اعلان‌ها",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(brandViolet.copy(alpha = 0.1f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Notifications,
                            contentDescription = null,
                            tint = brandViolet,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Surface(
                    onClick = {
                        onTestNotification()
                        Toast.makeText(context, "اعلان آزمایشی سررسید با موفقیت ارسال شد", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = brandViolet,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.NotificationAdd,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "ارسال اعلان آزمایشی",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }

                // فیکس bug.md/SB-08: راهنمای اعلان/باتری گوشی‌های
                // تهاجمی (Xiaomi/Huawei/Samsung و…) — اگر exact alarm
                // رد شده باشد، هنگام باز کردن راهنما Toast صادقانه
                // می‌آید که یادآوری‌ها دیرتر ولی همچنان می‌رسند.
                Surface(
                    onClick = {
                        if (!NotificationHelper.canScheduleExact(context)) {
                            Toast.makeText(
                                context,
                                NotificationHelper.OEM_EXACT_ALARM_FALLBACK_TEXT,
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        onOpenOemBatteryGuide()
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = brandViolet.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, brandViolet.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 11.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.BatteryStd,
                            contentDescription = null,
                            tint = brandViolet,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "اعلان یادآوری نمی‌آید؟ (راهنمای باتری گوشی)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = brandViolet
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "ساعت اعلان روزانه سررسید",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Surface(
                        onClick = { onOpenReminderTimePicker() },
                        shape = RoundedCornerShape(12.dp),
                        color = brandViolet.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, brandViolet.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                tint = brandViolet,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = reminderTimeLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = brandViolet
                            )
                        }
                    }
                }
            }
        }
    }
}
