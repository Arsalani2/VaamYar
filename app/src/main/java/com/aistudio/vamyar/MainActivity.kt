package com.aistudio.vamyar

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aistudio.vamyar.ui.MainViewModel
import com.aistudio.vamyar.ui.TipType
import com.aistudio.vamyar.ui.dialogs.AddEditUserDialog
import com.aistudio.vamyar.ui.dialogs.AppGuideDialog
import com.aistudio.vamyar.ui.dialogs.UserSwitcherModalDialog
import com.aistudio.vamyar.ui.screens.HomeScreen
import com.aistudio.vamyar.ui.screens.ReceivablesScreen
import com.aistudio.vamyar.ui.screens.SettingsScreen
import com.aistudio.vamyar.ui.theme.MyApplicationTheme
import com.aistudio.vamyar.util.FontScaleLock

enum class AppTab(
    val titleFa: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("اقساط", Icons.Filled.AccountBalance, Icons.Outlined.AccountBalance),
    RECEIVABLES("مطالبات", Icons.Filled.People, Icons.Outlined.People),
    SETTINGS("تنظیمات", Icons.Filled.Settings, Icons.Outlined.Settings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: MainViewModel = viewModel()
            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            val themePreset by viewModel.themePreset.collectAsStateWithLifecycle()

            MyApplicationTheme(
                themeMode = themeMode,
                preset = themePreset
            ) {
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                    LocalDensity provides Density(density.density, FontScaleLock.clamp(density.fontScale))
                ) {
                    VamyarMainApp(viewModel = viewModel)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VamyarMainApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    var selectedTab by remember { mutableStateOf(AppTab.HOME) }
    var showUserPickerModal by remember { mutableStateOf(false) }
    var showAddUserFromSwitcher by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasPermission) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.errorMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    BackHandler(enabled = selectedTab != AppTab.HOME) {
        selectedTab = AppTab.HOME
    }

    // Only collect minimal shell-level state at the root to avoid whole-app recompositions
    val primaryUser by viewModel.primaryUser.collectAsStateWithLifecycle()
    val hasSeenAppGuide by viewModel.hasSeenAppGuide.collectAsStateWithLifecycle()

    val activeUserName = primaryUser?.name ?: "من"
    val activeUserColor = primaryUser?.avatarColorHex ?: 0xFF10B981L

    if (!hasSeenAppGuide) {
        AppGuideDialog(
            onDismiss = { viewModel.dismissAppGuide() }
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountBalance,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "وام‌یار",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Black,
                                lineHeight = 18.sp
                            )
                            Text(
                                text = "مدیریت هوشمند اقساط",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                fontSize = 10.sp
                            )
                        }
                    }
                },
                actions = {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .minimumInteractiveComponentSize()
                            .clickable { showUserPickerModal = true }
                            .testTag("user_switcher_pill")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(Color(activeUserColor))
                            )
                            Text(
                                text = "مبنا: $activeUserName",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = "تغییر کاربر",
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
                modifier = Modifier.testTag("bottom_nav_bar")
            ) {
                AppTab.entries.forEach { tab ->
                    val isSelected = selectedTab == tab
                    NavigationBarItem(
                        selected = isSelected,
                        onClick = {
                            if (selectedTab != tab) {
                                selectedTab = tab
                            }
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        ),
                        icon = {
                            Icon(
                                imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.titleFa
                            )
                        },
                        label = {
                            Text(
                                text = tab.titleFa,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 11.sp
                            )
                        },
                        modifier = Modifier.testTag("nav_tab_${tab.name}")
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(220)) + scaleIn(initialScale = 0.97f, animationSpec = tween(220)))
                        .togetherWith(fadeOut(animationSpec = tween(180)))
                },
                label = "tabTransition"
            ) { targetTab ->
                when (targetTab) {
                    AppTab.HOME -> {
                        val homeState by viewModel.homeUiState.collectAsStateWithLifecycle()
                        HomeScreen(
                            loans = homeState.loans,
                            allShares = homeState.allShares,
                            sharesByLoanId = homeState.sharesByLoanId,
                            allUsers = homeState.allUsers,
                            allInstallments = homeState.allInstallments,
                            installmentsByLoanId = homeState.installmentsByLoanId,
                            currentShamsiDate = homeState.currentShamsiDate,
                            overview = homeState.overview,
                            smartTips = homeState.smartTips,
                            liquidityForecast = homeState.liquidityForecast,
                            viewMode = homeState.viewMode,
                            onViewModeChange = viewModel::setLoanViewMode,
                            usePersianDigits = homeState.usePersianDigits,
                            compactThousands = homeState.compactThousands,
                            onTogglePaidThisMonth = viewModel::toggleLoanCurrentMonthPaid,
                            onIncrementPaid = viewModel::incrementPaidInstallment,
                            onDecrementPaid = viewModel::decrementPaidInstallment,
                            onToggleInstallmentMonth = viewModel::toggleInstallmentMonth,
                            arrearsPrompt = homeState.arrearsPrompt,
                            onPayOnlyCurrentMonth = viewModel::payOnlyCurrentMonth,
                            onPayAllArrears = viewModel::payAllArrearsAndCurrent,
                            onDismissArrearsPrompt = viewModel::dismissArrearsPrompt,
                            onSaveLoan = viewModel::saveLoan,
                            onDeleteLoan = viewModel::deleteLoan,
                            onAddNewUser = viewModel::saveUser,
                            onTipAction = { tip ->
                                if (tip.type == TipType.COLLECTION_REMINDER) {
                                    selectedTab = AppTab.RECEIVABLES
                                }
                            }
                        )
                    }

                    AppTab.RECEIVABLES -> {
                        val recState by viewModel.receivablesUiState.collectAsStateWithLifecycle()
                        ReceivablesScreen(
                            personSummaries = recState.personSummaries,
                            activeUserName = recState.activeUserName,
                            currentShamsiDate = recState.currentShamsiDate,
                            usePersianDigits = recState.usePersianDigits,
                            compactThousands = recState.compactThousands,
                            onToggleSharePaid = viewModel::toggleDebtorPaid
                        )
                    }

                    AppTab.SETTINGS -> {
                        val settingsState by viewModel.settingsUiState.collectAsStateWithLifecycle()
                        SettingsScreen(
                            currentThemeMode = settingsState.themeMode,
                            currentThemePreset = settingsState.themePreset,
                            usePersianDigits = settingsState.usePersianDigits,
                            compactThousands = settingsState.compactThousands,
                            currentShamsiDate = settingsState.currentShamsiDate,
                            users = settingsState.users,
                            onThemeModeChange = viewModel::setThemeMode,
                            onThemePresetChange = viewModel::setThemePreset,
                            onDigitsChange = viewModel::setUsePersianDigits,
                            onCompactThousandsChange = viewModel::setCompactThousands,
                            onSetPrimaryUser = viewModel::setPrimaryUser,
                            onSaveUser = viewModel::saveUser,
                            onCheckDeleteUser = viewModel::checkCanDeleteUser,
                            onConfirmDeleteUser = viewModel::deleteUser,
                            onSyncDateWithSystem = viewModel::syncDateWithSystem,
                            onSetCustomDate = viewModel::setCustomShamsiDate,
                            onFullReset = viewModel::fullResetAllDataAndRecreateBaseUser,
                            onTestNotification = { viewModel.sendTestNotification(context) },
                            reminderHour = settingsState.reminderHour,
                            reminderMinute = settingsState.reminderMinute,
                            onReminderTimeChange = viewModel::setReminderTime,
                            onExportBackup = viewModel::exportBackupJson,
                            onPreviewImport = viewModel::prepareImportPreview,
                            onImportBackup = viewModel::importBackupJson
                        )
                    }
                }
            }
        }
    }

    if (showUserPickerModal || showAddUserFromSwitcher) {
        val allUsers by viewModel.allUsers.collectAsStateWithLifecycle()
        if (showUserPickerModal) {
            UserSwitcherModalDialog(
                users = allUsers,
                currentPrimaryUser = primaryUser,
                onSelectUser = { userId ->
                    viewModel.setPrimaryUser(userId)
                    showUserPickerModal = false
                },
                onAddNewUser = {
                    showUserPickerModal = false
                    showAddUserFromSwitcher = true
                },
                onDismiss = { showUserPickerModal = false }
            )
        }

        if (showAddUserFromSwitcher) {
            AddEditUserDialog(
                userToEdit = null,
                existingUsers = allUsers,
                onDismiss = { showAddUserFromSwitcher = false },
                onSave = { newUser ->
                    viewModel.saveUser(newUser.copy(isPrimary = true))
                    showAddUserFromSwitcher = false
                }
            )
        }
    }
}
