package com.aistudio.vamyar.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.ViewStream
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aistudio.vamyar.model.DebtorShare
import com.aistudio.vamyar.model.Loan
import com.aistudio.vamyar.model.LoanInstallment
import com.aistudio.vamyar.model.UserProfile
import com.aistudio.vamyar.ui.ArrearsPrompt
import com.aistudio.vamyar.ui.FinancialOverview
import com.aistudio.vamyar.ui.SmartFinancialTip
import com.aistudio.vamyar.ui.TipType
import com.aistudio.vamyar.ui.components.FinancialSummaryCard
import com.aistudio.vamyar.ui.components.LoanItemCard
import com.aistudio.vamyar.ui.components.LoanViewMode
import com.aistudio.vamyar.ui.components.SmartFinancialAdvisorCard
import com.aistudio.vamyar.ui.dialogs.AddEditLoanDialog
import com.aistudio.vamyar.ui.screens.home.ArrearsChoiceDialog
import com.aistudio.vamyar.ui.screens.home.DeleteLoanConfirmDialog
import com.aistudio.vamyar.ui.screens.home.HomeEmptyState
import com.aistudio.vamyar.ui.screens.home.LiquidityForecastDialog
import com.aistudio.vamyar.ui.theme.AppElevation
import com.aistudio.vamyar.util.LiquidityForecast
import com.aistudio.vamyar.util.ShamsiDate

@Composable
fun HomeScreen(
    loans: List<Loan>,
    allShares: List<DebtorShare>,
    allUsers: List<UserProfile>,
    allInstallments: List<LoanInstallment>,
    currentShamsiDate: ShamsiDate,
    overview: FinancialOverview,
    smartTips: List<SmartFinancialTip>,
    viewMode: LoanViewMode,
    onViewModeChange: (LoanViewMode) -> Unit,
    usePersianDigits: Boolean,
    compactThousands: Boolean,
    onTogglePaidThisMonth: (Loan) -> Unit,
    onIncrementPaid: (Loan) -> Unit,
    onDecrementPaid: (Loan) -> Unit,
    onToggleInstallmentMonth: (Loan, year: Int, month: Int) -> Unit,
    arrearsPrompt: ArrearsPrompt?,
    onPayOnlyCurrentMonth: (Loan) -> Unit,
    onPayAllArrears: (Loan) -> Unit,
    onDismissArrearsPrompt: () -> Unit,
    onSaveLoan: (Loan, List<DebtorShare>, Set<Pair<Int, Int>>) -> Unit,
    onDeleteLoan: (Long) -> Unit,
    onAddNewUser: (UserProfile) -> Unit,
    onTipAction: ((SmartFinancialTip) -> Unit)? = null,
    liquidityForecast: LiquidityForecast? = null,
    sharesByLoanId: Map<Long, List<DebtorShare>> = remember(allShares) { allShares.groupBy { it.loanId } },
    installmentsByLoanId: Map<Long, List<LoanInstallment>> = remember(allInstallments) { allInstallments.groupBy { it.loanId } },
    modifier: Modifier = Modifier
) {
    var loanToEdit by remember { mutableStateOf<Loan?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var pendingTemplate by remember { mutableStateOf<Triple<String, Int, String>?>(null) }
    var loanToDelete by remember { mutableStateOf<Loan?>(null) }
    var showLiquidityDialog by remember { mutableStateOf(false) }

    val allLoanTitles = remember(loans) { loans.map { it.title } }

    Box(modifier = modifier.fillMaxSize()) {
        if (viewMode == LoanViewMode.SQUARE && loans.isNotEmpty()) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 88.dp)
            ) {
                item(key = "summary_card", span = { GridItemSpan(2) }) {
                    FinancialSummaryCard(
                        overview = overview,
                        currentShamsiDate = currentShamsiDate,
                        usePersianDigits = usePersianDigits,
                        compactThousands = compactThousands
                    )
                }

                if (smartTips.isNotEmpty()) {
                    item(key = "smart_advisor", span = { GridItemSpan(2) }) {
                        SmartFinancialAdvisorCard(
                            tips = smartTips,
                            onActionClick = { tip ->
                                if (tip.type == TipType.LIQUIDITY_FORECAST) {
                                    showLiquidityDialog = true
                                } else {
                                    onTipAction?.invoke(tip)
                                }
                            }
                        )
                    }
                }

                item(key = "view_mode_selector", span = { GridItemSpan(2) }) {
                    ViewModeSelectorRow(
                        currentMode = viewMode,
                        onModeChange = onViewModeChange
                    )
                }

                items(loans, key = { it.id }) { loan ->
                    LoanItemCard(
                        loan = loan,
                        viewMode = LoanViewMode.SQUARE,
                        currentShamsiDate = currentShamsiDate,
                        debtorShares = sharesByLoanId[loan.id].orEmpty(),
                        installments = installmentsByLoanId[loan.id].orEmpty(),
                        usePersianDigits = usePersianDigits,
                        compactThousands = compactThousands,
                        onTogglePaidThisMonth = { onTogglePaidThisMonth(loan) },
                        onIncrementPaid = { onIncrementPaid(loan) },
                        onDecrementPaid = { onDecrementPaid(loan) },
                        onToggleInstallmentMonth = { year, month ->
                            onToggleInstallmentMonth(loan, year, month)
                        },
                        onEdit = { loanToEdit = loan },
                        onDelete = { loanToDelete = loan }
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 88.dp)
            ) {
                item(key = "summary_card") {
                    FinancialSummaryCard(
                        overview = overview,
                        currentShamsiDate = currentShamsiDate,
                        usePersianDigits = usePersianDigits,
                        compactThousands = compactThousands
                    )
                }

                if (smartTips.isNotEmpty()) {
                    item(key = "smart_advisor") {
                        SmartFinancialAdvisorCard(
                            tips = smartTips,
                            onActionClick = { tip ->
                                if (tip.type == TipType.LIQUIDITY_FORECAST) {
                                    showLiquidityDialog = true
                                } else {
                                    onTipAction?.invoke(tip)
                                }
                            }
                        )
                    }
                }

                if (loans.isNotEmpty()) {
                    item(key = "view_mode_selector") {
                        ViewModeSelectorRow(
                            currentMode = viewMode,
                            onModeChange = onViewModeChange
                        )
                    }
                }

                if (loans.isEmpty()) {
                    item(key = "empty_state") {
                        HomeEmptyState(
                            usePersianDigits = usePersianDigits,
                            onAddClick = { showAddDialog = true },
                            onSelectTemplate = { title, months, iconName ->
                                pendingTemplate = Triple(title, months, iconName)
                                showAddDialog = true
                            }
                        )
                    }
                } else {
                    items(loans, key = { it.id }) { loan ->
                        LoanItemCard(
                            loan = loan,
                            viewMode = viewMode,
                            currentShamsiDate = currentShamsiDate,
                            debtorShares = sharesByLoanId[loan.id].orEmpty(),
                            installments = installmentsByLoanId[loan.id].orEmpty(),
                            usePersianDigits = usePersianDigits,
                            compactThousands = compactThousands,
                            onTogglePaidThisMonth = { onTogglePaidThisMonth(loan) },
                            onIncrementPaid = { onIncrementPaid(loan) },
                            onDecrementPaid = { onDecrementPaid(loan) },
                            onToggleInstallmentMonth = { year, month ->
                                onToggleInstallmentMonth(loan, year, month)
                            },
                            onEdit = { loanToEdit = loan },
                            onDelete = { loanToDelete = loan }
                        )
                    }
                }
            }
        }

        // Floating Action Button
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
        ) {
            Surface(
                onClick = { showAddDialog = true },
                shape = RoundedCornerShape(18.dp),
                color = Color.Transparent,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .size(56.dp)
                    .testTag("add_loan_fab")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "افزودن وام",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }

    arrearsPrompt?.let { prompt ->
        ArrearsChoiceDialog(
            prompt = prompt,
            usePersianDigits = usePersianDigits,
            onPayAllArrears = onPayAllArrears,
            onPayOnlyCurrentMonth = onPayOnlyCurrentMonth,
            onDismiss = onDismissArrearsPrompt
        )
    }

    if (showAddDialog) {
        AddEditLoanDialog(
            loanToEdit = null,
            presetTitle = pendingTemplate?.first,
            presetMonths = pendingTemplate?.second,
            presetIconName = pendingTemplate?.third,
            initialShares = emptyList(),
            allUsers = allUsers,
            allLoanTitles = allLoanTitles,
            currentShamsiDate = currentShamsiDate,
            usePersianDigits = usePersianDigits,
            compactThousands = compactThousands,
            onDismiss = { showAddDialog = false; pendingTemplate = null },
            onAddNewUser = onAddNewUser,
            onSave = { newLoan, shares, paidYearMonths ->
                onSaveLoan(newLoan, shares, paidYearMonths)
                showAddDialog = false
                pendingTemplate = null
            }
        )
    }

    loanToEdit?.let { loan ->
        AddEditLoanDialog(
            loanToEdit = loan,
            initialShares = sharesByLoanId[loan.id].orEmpty(),
            initialInstallments = installmentsByLoanId[loan.id].orEmpty(),
            allUsers = allUsers,
            allLoanTitles = allLoanTitles,
            currentShamsiDate = currentShamsiDate,
            usePersianDigits = usePersianDigits,
            compactThousands = compactThousands,
            onDismiss = { loanToEdit = null },
            onAddNewUser = onAddNewUser,
            onSave = { updatedLoan, shares, paidYearMonths ->
                onSaveLoan(updatedLoan, shares, paidYearMonths)
                loanToEdit = null
            }
        )
    }

    loanToDelete?.let { loan ->
        DeleteLoanConfirmDialog(
            loan = loan,
            usePersianDigits = usePersianDigits,
            onConfirmDelete = { id ->
                onDeleteLoan(id)
                loanToDelete = null
            },
            onDismiss = { loanToDelete = null }
        )
    }

    if (showLiquidityDialog && liquidityForecast != null) {
        LiquidityForecastDialog(
            liquidityForecast = liquidityForecast,
            usePersianDigits = usePersianDigits,
            compactThousands = compactThousands,
            onDismiss = { showLiquidityDialog = false }
        )
    }
}

@Composable
fun ViewModeSelectorRow(
    currentMode: LoanViewMode,
    onModeChange: (LoanViewMode) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "فهرست اقساط",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.onSurface
        )

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.padding(2.dp)
        ) {
            Row(
                modifier = Modifier.padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ViewModePillButton(
                    selected = currentMode == LoanViewMode.RECTANGLE,
                    icon = Icons.Default.ViewStream,
                    label = "فهرست",
                    onClick = { onModeChange(LoanViewMode.RECTANGLE) }
                )
                ViewModePillButton(
                    selected = currentMode == LoanViewMode.SQUARE,
                    icon = Icons.Default.GridView,
                    label = "مربعی",
                    onClick = { onModeChange(LoanViewMode.SQUARE) }
                )
                ViewModePillButton(
                    selected = currentMode == LoanViewMode.CHART,
                    icon = Icons.Default.PieChart,
                    label = "نموداری",
                    onClick = { onModeChange(LoanViewMode.CHART) }
                )
            }
        }
    }
}

@Composable
private fun ViewModePillButton(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(9.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
        shadowElevation = AppElevation.Card,
        modifier = Modifier.minimumInteractiveComponentSize()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}
