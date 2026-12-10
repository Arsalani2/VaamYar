@file:OptIn(ExperimentalMaterial3Api::class)

package com.aistudio.vamyar.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.aistudio.vamyar.data.UserDeleteCheckResult
import com.aistudio.vamyar.model.UserProfile
import com.aistudio.vamyar.ui.ImportMode
import com.aistudio.vamyar.ui.ImportPreview
import com.aistudio.vamyar.ui.dialogs.AddEditUserDialog
import com.aistudio.vamyar.ui.dialogs.ShamsiDatePickerDialog
import com.aistudio.vamyar.ui.screens.settings.FullResetConfirmDialog
import com.aistudio.vamyar.ui.screens.settings.ImportPreviewDialog
import com.aistudio.vamyar.ui.screens.settings.OemBatteryGuideDialog
import com.aistudio.vamyar.ui.screens.settings.ReminderTimePickerDialog
import com.aistudio.vamyar.ui.screens.settings.appearanceSettingsSection
import com.aistudio.vamyar.ui.screens.settings.dataManagementSettingsSection
import com.aistudio.vamyar.ui.screens.settings.dateSyncSettingsSection
import com.aistudio.vamyar.ui.screens.settings.usersSettingsSection
import com.aistudio.vamyar.ui.theme.AppThemeMode
import com.aistudio.vamyar.ui.theme.ThemePreset
import com.aistudio.vamyar.util.AutoBackupHelper
import com.aistudio.vamyar.util.BackupHelper
import com.aistudio.vamyar.util.CrashLogHelper
import com.aistudio.vamyar.util.NumberFormatter
import com.aistudio.vamyar.util.ShamsiDate

enum class SettingsCategory(val titleFa: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    USERS("کاربران", Icons.Default.People),
    DATE_SYNC("تقویم", Icons.Default.CalendarMonth),
    APPEARANCE("ظاهر", Icons.Default.Palette),
    DATA_MANAGEMENT("داده‌ها", Icons.Default.Storage)
}

@Composable
fun SettingsScreen(
    currentThemeMode: AppThemeMode,
    currentThemePreset: ThemePreset,
    usePersianDigits: Boolean,
    compactThousands: Boolean,
    currentShamsiDate: ShamsiDate,
    users: List<UserProfile>,
    onThemeModeChange: (AppThemeMode) -> Unit,
    onThemePresetChange: (ThemePreset) -> Unit,
    onDigitsChange: (Boolean) -> Unit,
    onCompactThousandsChange: (Boolean) -> Unit,
    onSetPrimaryUser: (Long) -> Unit,
    onSaveUser: (UserProfile) -> Unit,
    onCheckDeleteUser: suspend (Long) -> UserDeleteCheckResult,
    onConfirmDeleteUser: (Long) -> Unit,
    onSyncDateWithSystem: () -> Unit,
    onSetCustomDate: (ShamsiDate) -> Unit,
    onFullReset: () -> Unit = {},
    onTestNotification: () -> Unit,
    reminderHour: Int = 10,
    reminderMinute: Int = 0,
    onReminderTimeChange: (Int, Int) -> Unit = { _, _ -> },
    onExportBackup: suspend () -> String = { "" },
    onPreviewImport: suspend (String) -> Result<ImportPreview> = { Result.failure(IllegalStateException("پیش‌نمایش پشتیبانی نمی‌شود")) },
    onImportBackup: suspend (String, ImportMode) -> Result<String> = { _, _ -> Result.success("") },
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var selectedCategory by remember { mutableStateOf(SettingsCategory.USERS) }

    var userToEdit by remember { mutableStateOf<UserProfile?>(null) }
    var showAddUserDialog by remember { mutableStateOf(false) }

    var showFullResetConfirmDialog by remember { mutableStateOf(false) }
    var showDatePickerDialog by remember { mutableStateOf(false) }
    var showReminderTimePicker by remember { mutableStateOf(false) }
    var showOemBatteryGuide by remember { mutableStateOf(false) }

    val reminderTimeLabel = remember(reminderHour, reminderMinute, usePersianDigits) {
        NumberFormatter.formatClock(reminderHour, reminderMinute, usePersianDigits)
    }

    var pendingImport by remember { mutableStateOf<Pair<String, ImportPreview>?>(null) }
    var selectedImportMode by remember { mutableStateOf(ImportMode.REPLACE_ALL) }
    var importInProgress by remember { mutableStateOf(false) }
    var importPreviewInProgress by remember { mutableStateOf(false) }
    var previewJob by remember { mutableStateOf<Job?>(null) }

    // Async disk I/O for crash logs & auto-backup summary (never blocks Main thread)
    var crashLogCount by remember { mutableStateOf(0) }
    var crashSummary by remember { mutableStateOf(CrashLogHelper.NO_CRASH_RECORDED_TEXT) }
    var autoBackupSummary by remember { mutableStateOf("") }

    LaunchedEffect(usePersianDigits) {
        val (count, cSummary, abSummary) = withContext(Dispatchers.IO) {
            val c = CrashLogHelper.listCrashLogs(context).size
            val cs = if (c > 0) CrashLogHelper.latestCrashSummary(context, usePersianDigits) else CrashLogHelper.NO_CRASH_RECORDED_TEXT
            val abs = AutoBackupHelper.latestAutoBackupSummary(context, usePersianDigits)
            Triple(c, cs, abs)
        }
        crashLogCount = count
        crashSummary = cs
        autoBackupSummary = abs
    }

    var showTroubleshootingExpanded by remember { mutableStateOf(false) }

    val coroutineScope = rememberCoroutineScope()
    var userBlockedDeletionDialog by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    var userConfirmDeleteDialog by remember { mutableStateOf<UserProfile?>(null) }

    val brandViolet = MaterialTheme.colorScheme.primary
    val brandIndigo = MaterialTheme.colorScheme.secondary

    // Document Launchers for Backup Export & Import
    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val json = onExportBackup()
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        }
                    }
                    Toast.makeText(context, "فایل پشتیبان با موفقیت ذخیره شد", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(context, "خطا در ذخیره فایل پشتیبان: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            importPreviewInProgress = true
            previewJob = coroutineScope.launch {
                try {
                    val jsonString = withContext(Dispatchers.IO) {
                        val fileSize: Long? = context.contentResolver
                            .query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                                if (idx >= 0 && cursor.moveToFirst() && !cursor.isNull(idx)) cursor.getLong(idx) else null
                            }
                        if (fileSize != null && fileSize > BackupHelper.MAX_BACKUP_JSON_CHARS) {
                            return@withContext null
                        }
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            input.bufferedReader(Charsets.UTF_8).readText()
                        } ?: ""
                    }

                    if (jsonString == null) {
                        Toast.makeText(context, BackupHelper.ERR_BACKUP_INVALID_OR_TOO_LARGE, Toast.LENGTH_LONG).show()
                    } else if (jsonString.isNotBlank()) {
                        val previewResult = onPreviewImport(jsonString)
                        val preview = previewResult.getOrNull()
                        if (previewResult.isSuccess && preview != null) {
                            selectedImportMode = ImportMode.REPLACE_ALL
                            pendingImport = jsonString to preview
                        } else {
                            Toast.makeText(context, "خطا در خواندن پشتیبان: ${previewResult.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Toast.makeText(context, "خطا در خواندن فایل: ${e.message}", Toast.LENGTH_LONG).show()
                } finally {
                    importPreviewInProgress = false
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 8.dp)
    ) {
        // Top 4 Segmented Navigation Tabs
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier.padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingsCategory.values().forEach { category ->
                    val isSelected = selectedCategory == category
                    Surface(
                        onClick = { selectedCategory = category },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) brandViolet.copy(alpha = 0.12f) else Color.Transparent,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_tab_${category.name}")
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = category.icon,
                                contentDescription = category.titleFa,
                                tint = if (isSelected) brandViolet else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = category.titleFa,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) brandViolet else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(top = 10.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (selectedCategory) {
                SettingsCategory.USERS -> usersSettingsSection(
                    context = context,
                    coroutineScope = coroutineScope,
                    brandViolet = brandViolet,
                    users = users,
                    onSetPrimaryUser = onSetPrimaryUser,
                    onCheckDeleteUser = onCheckDeleteUser,
                    onAddUserClick = { showAddUserDialog = true },
                    onEditUser = { userToEdit = it },
                    onDeleteUserBlocked = { name, titles -> userBlockedDeletionDialog = name to titles },
                    onDeleteUserConfirm = { userConfirmDeleteDialog = it }
                )

                SettingsCategory.DATE_SYNC -> dateSyncSettingsSection(
                    context = context,
                    brandViolet = brandViolet,
                    brandIndigo = brandIndigo,
                    usePersianDigits = usePersianDigits,
                    currentShamsiDate = currentShamsiDate,
                    onSyncDateWithSystem = onSyncDateWithSystem,
                    onOpenDatePicker = { showDatePickerDialog = true }
                )

                SettingsCategory.APPEARANCE -> appearanceSettingsSection(
                    brandViolet = brandViolet,
                    currentThemeMode = currentThemeMode,
                    currentThemePreset = currentThemePreset,
                    usePersianDigits = usePersianDigits,
                    compactThousands = compactThousands,
                    onThemeModeChange = onThemeModeChange,
                    onThemePresetChange = onThemePresetChange,
                    onDigitsChange = onDigitsChange,
                    onCompactThousandsChange = onCompactThousandsChange
                )

                SettingsCategory.DATA_MANAGEMENT -> dataManagementSettingsSection(
                    context = context,
                    coroutineScope = coroutineScope,
                    brandViolet = brandViolet,
                    brandIndigo = brandIndigo,
                    usePersianDigits = usePersianDigits,
                    reminderTimeLabel = reminderTimeLabel,
                    crashLogCount = crashLogCount,
                    autoBackupSummary = autoBackupSummary,
                    crashSummary = crashSummary,
                    showTroubleshootingExpanded = showTroubleshootingExpanded,
                    onToggleTroubleshooting = { showTroubleshootingExpanded = !showTroubleshootingExpanded },
                    onCrashLogsCleared = {
                        crashLogCount = 0
                        crashSummary = CrashLogHelper.NO_CRASH_RECORDED_TEXT
                    },
                    onLaunchExportDocument = { filename -> createDocumentLauncher.launch(filename) },
                    onLaunchImportDocument = { openDocumentLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    onExportBackup = onExportBackup,
                    onOpenReminderTimePicker = { showReminderTimePicker = true },
                    onTestNotification = onTestNotification,
                    onOpenOemBatteryGuide = { showOemBatteryGuide = true },
                    onOpenFullResetDialog = { showFullResetConfirmDialog = true }
                )
            }
        }
    }

    // Modal: Virtual Shamsi Date Picker Dialog
    if (showDatePickerDialog) {
        ShamsiDatePickerDialog(
            initialDate = currentShamsiDate,
            usePersianDigits = usePersianDigits,
            onDismiss = { showDatePickerDialog = false },
            onDateSelected = { picked ->
                onSetCustomDate(picked)
                showDatePickerDialog = false
                Toast.makeText(context, "تاریخ برنامه به ${picked.formatted(usePersianDigits)} تغییر یافت", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showReminderTimePicker) {
        ReminderTimePickerDialog(
            context = context,
            reminderHour = reminderHour,
            reminderMinute = reminderMinute,
            usePersianDigits = usePersianDigits,
            onReminderTimeChange = onReminderTimeChange,
            onDismiss = { showReminderTimePicker = false }
        )
    }

    if (showOemBatteryGuide) {
        OemBatteryGuideDialog(
            context = context,
            usePersianDigits = usePersianDigits,
            onDismiss = { showOemBatteryGuide = false }
        )
    }

    // Modal: Blocked User Deletion Alert
    userBlockedDeletionDialog?.let { (personName, loanTitles) ->
        AlertDialog(
            onDismissRequest = { userBlockedDeletionDialog = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Text("عدم امکان حذف کاربر")
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("کاربر «$personName» در وام‌های زیر دارای سهم فعال است:")
                    loanTitles.forEach { title ->
                        Text("• $title", fontWeight = FontWeight.Bold, color = brandViolet)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "جهت جلوگیری از بهم‌ریختگی محاسبات، ابتدا این کاربر را از شراکت در وام‌های مذکور خارج کنید یا وام‌ها را ویرایش نمایید، سپس کاربر را حذف فرمایید.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = { userBlockedDeletionDialog = null }) {
                    Text("متوجه شدم")
                }
            }
        )
    }

    // Modal: Confirm User Deletion (safe)
    userConfirmDeleteDialog?.let { user ->
        AlertDialog(
            onDismissRequest = { userConfirmDeleteDialog = null },
            title = { Text("تایید حذف کاربر") },
            text = { Text("آیا از حذف کاربر «${user.name}» مطمئن هستید؟ این کاربر در هیچ وامی سهم ندارد.") },
            confirmButton = {
                Button(
                    onClick = {
                        onConfirmDeleteUser(user.id)
                        userConfirmDeleteDialog = null
                        Toast.makeText(context, "کاربر با موفقیت حذف شد", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("حذف کاربر")
                }
            },
            dismissButton = {
                TextButton(onClick = { userConfirmDeleteDialog = null }) {
                    Text("انصراف")
                }
            }
        )
    }

    // Modal: Add / Edit User Dialog
    if (showAddUserDialog) {
        AddEditUserDialog(
            userToEdit = null,
            existingUsers = users,
            onDismiss = { showAddUserDialog = false },
            onSave = { newUser ->
                onSaveUser(newUser)
                showAddUserDialog = false
                Toast.makeText(context, "کاربر ${newUser.name} با موفقیت افزوده شد", Toast.LENGTH_SHORT).show()
            }
        )
    }

    userToEdit?.let { user ->
        AddEditUserDialog(
            userToEdit = user,
            existingUsers = users,
            onDismiss = { userToEdit = null },
            onSave = { updatedUser ->
                onSaveUser(updatedUser)
                userToEdit = null
                Toast.makeText(context, "اطلاعات ${updatedUser.name} بروزرسانی شد", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showFullResetConfirmDialog) {
        FullResetConfirmDialog(
            context = context,
            onFullReset = onFullReset,
            onDismiss = { showFullResetConfirmDialog = false }
        )
    }

    if (importPreviewInProgress) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text("در حال آماده‌سازی پیش‌نمایش") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 3.dp
                    )
                    Spacer(Modifier.width(16.dp))
                    Text("در حال خواندن و بررسی فایل پشتیبان…")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    previewJob?.cancel()
                    previewJob = null
                    importPreviewInProgress = false
                }) {
                    Text("لغو")
                }
            }
        )
    }

    pendingImport?.let { (importJson, preview) ->
        ImportPreviewDialog(
            context = context,
            coroutineScope = coroutineScope,
            brandViolet = brandViolet,
            usePersianDigits = usePersianDigits,
            importJson = importJson,
            preview = preview,
            selectedImportMode = selectedImportMode,
            importInProgress = importInProgress,
            onSelectImportMode = { selectedImportMode = it },
            onImportInProgressChange = { importInProgress = it },
            onImportBackup = onImportBackup,
            onDismiss = { pendingImport = null }
        )
    }
}
