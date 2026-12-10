package com.aistudio.vamyar.ui.dialogs

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aistudio.vamyar.model.DebtorShare
import com.aistudio.vamyar.model.Loan
import com.aistudio.vamyar.model.LoanInstallment
import com.aistudio.vamyar.model.UserProfile
import com.aistudio.vamyar.ui.components.InstallmentNodesView
import com.aistudio.vamyar.ui.components.PriceInputField
import com.aistudio.vamyar.util.InputLimits
import com.aistudio.vamyar.util.LoanIconDisplay
import com.aistudio.vamyar.util.LoanIconHelper
import com.aistudio.vamyar.util.NumberFormatter
import com.aistudio.vamyar.util.PersianNameNormalizer
import com.aistudio.vamyar.util.ShamsiDate
import com.aistudio.vamyar.util.ShamsiDateHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import com.aistudio.vamyar.ui.dialogs.loan.StepOneFinancialContent
import com.aistudio.vamyar.ui.dialogs.loan.StepThreeConfirmationContent
import com.aistudio.vamyar.ui.dialogs.loan.StepTwoEmblemContent
import com.aistudio.vamyar.ui.dialogs.loan.StepperIndicator

/**
 * بازطراحی صفحه ثبت وام جدید بر مبنای دیزاین سیستم مینیمال ۳ مرحله‌ای (Stepper):
 * - گام ۱: اطلاعات مالی وام (مبلغ هر قسط، تعداد اقساط و تاریخ اولین سررسید)
 * - گام ۲: نام و نماد وام (عنوان، پیش‌نمایش آیکون، انتخاب شکل، گالری و پالت رنگی)
 * - گام ۳: شراکت و تایید نهایی (حالت تک‌نفره/چندنفره، سهم شرکا، خلاصه بازپرداخت و جدول اقساط)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditLoanDialog(
    loanToEdit: Loan? = null,
    // فیکس bug.md/UI-07: پیش‌پرکردن ویزارد از الگوهای آمادهٔ صفحهٔ خانه
    presetTitle: String? = null,
    presetMonths: Int? = null,
    presetIconName: String? = null,
    initialShares: List<DebtorShare> = emptyList(),
    initialInstallments: List<LoanInstallment> = emptyList(),
    allUsers: List<UserProfile> = emptyList(),
    allLoanTitles: List<String> = emptyList(),
    currentShamsiDate: ShamsiDate,
    usePersianDigits: Boolean = true,
    compactThousands: Boolean = false,
    onDismiss: () -> Unit,
    onAddNewUser: (UserProfile) -> Unit,
    onSave: (Loan, List<DebtorShare>, Set<Pair<Int, Int>>) -> Unit
) {
    val context = LocalContext.current
    val iconScope = rememberCoroutineScope()

    var currentStep by remember { mutableIntStateOf(1) }

    // State: Title, duration, color
    // فیکس bug.md/UI-07: مقدار اولیه از الگوی آماده (اگر پاس شده باشد)
    var title by remember { mutableStateOf(loanToEdit?.title ?: presetTitle ?: "") }
    var totalMonthsText by remember { mutableStateOf((loanToEdit?.totalMonths ?: presetMonths ?: 12).toString()) }
    var selectedColor by remember { mutableLongStateOf(loanToEdit?.colorHex ?: 0xFF00685FL) }

    // State: Icon & Shape & Custom Image
    var selectedIconName by remember { mutableStateOf(loanToEdit?.iconName ?: presetIconName ?: "account_balance") }
    var selectedIconShape by remember { mutableStateOf(loanToEdit?.iconShape ?: "ROUNDED_SQUARE") }
    var customIconPath by remember { mutableStateOf(loanToEdit?.customIconPath) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            iconScope.launch {
                val saved = withContext(Dispatchers.IO) {
                    LoanIconHelper.saveCustomIconImage(context, uri)
                }
                if (saved != null) {
                    val older = customIconPath
                    if (older != null && older != saved) {
                        withContext(Dispatchers.IO) { LoanIconHelper.deleteCustomIconFile(older) }
                    }
                    customIconPath = saved
                }
            }
        }
    }

    // Start Date
    var startDate by remember {
        mutableStateOf(
            if (loanToEdit != null) ShamsiDate(loanToEdit.startYear, loanToEdit.startMonth, loanToEdit.dueDay)
            else currentShamsiDate
        )
    }

    var showCalendarPicker by remember { mutableStateOf(false) }

    // Monthly Amount Digits
    var monthlyAmountDigits by remember {
        mutableStateOf(
            if (loanToEdit != null && loanToEdit.monthlyAmount > 0)
                loanToEdit.monthlyAmount.toString()
            else ""
        )
    }

    val rawMonthlyAmount = monthlyAmountDigits.toLongOrNull() ?: 0L

    val totalMonths = remember(totalMonthsText) {
        NumberFormatter.parseInt(totalMonthsText).coerceIn(1, 120)
    }

    val durationError = InputLimits.validateDurationMonths(totalMonthsText)
    val titleError = InputLimits.validateTitle(title)
        ?: InputLimits.validateUniqueTitle(
            raw = title,
            existingTitles = allLoanTitles,
            selfKey = loanToEdit?.let { PersianNameNormalizer.matchKey(it.title) }
        )

    val autoElapsed = remember(startDate.year, startDate.month, startDate.day, currentShamsiDate.year, currentShamsiDate.month, currentShamsiDate.day, totalMonths) {
        ShamsiDateHelper.calculateElapsedInstallments(
            startYear = startDate.year,
            startMonth = startDate.month,
            startDay = startDate.day,
            curYear = currentShamsiDate.year,
            curMonth = currentShamsiDate.month,
            curDay = currentShamsiDate.day,
            totalMonths = totalMonths
        )
    }

    var paidYearMonths by remember {
        mutableStateOf(initialInstallments.map { it.year to it.month }.toSet())
    }

    // Partnership Shares
    val sharesList = remember {
        mutableStateListOf<DebtorShare>().apply {
            addAll(initialShares)
        }
    }

    var isSharedMode by remember {
        mutableStateOf(sharesList.isNotEmpty() || (loanToEdit?.hasPartners == true))
    }

    var showAddPartnerDialog by remember { mutableStateOf(false) }
    var showCreateUserDialog by remember { mutableStateOf(false) }
    var showScheduleTable by remember { mutableStateOf(false) }

    val hasPartners = isSharedMode && sharesList.isNotEmpty()
    val othersTotalShare = if (isSharedMode) sharesList.sumOf { it.shareAmount } else 0L
    val calculatedMyShare = if (hasPartners) {
        (rawMonthlyAmount - othersTotalShare).coerceAtLeast(0L)
    } else {
        rawMonthlyAmount
    }

    val sharesExceedMonthly = hasPartners && othersTotalShare > rawMonthlyAmount
    val primaryUserName = allUsers.firstOrNull { it.isPrimary }?.name?.trim()

    val overdueYearMonths = remember(totalMonths, startDate.year, startDate.month, currentShamsiDate.year, currentShamsiDate.month, paidYearMonths) {
        val curTotal = currentShamsiDate.year * 12 + (currentShamsiDate.month - 1)
        (1..totalMonths).mapNotNull { k ->
            val m = ShamsiDateHelper.installmentMonth(startDate.year, startDate.month, k)
            val key = m.year to m.month
            if (m.year * 12 + (m.month - 1) < curTotal && key !in paidYearMonths) key else null
        }.toSet()
    }

    val unpaidArrivedMonths = remember(autoElapsed, startDate.year, startDate.month, paidYearMonths) {
        (1..autoElapsed).mapNotNull { k ->
            val m = ShamsiDateHelper.installmentMonth(startDate.year, startDate.month, k)
            val key = m.year to m.month
            if (key !in paidYearMonths) key else null
        }.toSet()
    }

    val paidInRangeCount = paidYearMonths.count { (y, m) ->
        val n = ShamsiDateHelper.installmentNumberForMonth(startDate.year, startDate.month, y, m)
        n != null && n in 1..totalMonths
    }

    val endDate = remember(startDate, totalMonths) {
        ShamsiDateHelper.calculateEndDate(startDate.year, startDate.month, totalMonths)
    }

    // Modern 6 Minimal Palettes from Design Tokens + Presets
    val paletteOptions = listOf(
        0xFF00685FL to "زمردی",
        0xFF283044L to "سرمه‌ای",
        0xFFB45309L to "کهربایی",
        0xFFB90538L to "یاقوتی",
        0xFF4338CAL to "نیلی",
        0xFF475569L to "دودی",
        0xFF1976D2L to "آبی"
    )

    BackHandler {
        if (currentStep > 1) {
            currentStep--
        } else {
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.96f),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                // Header (Top Navigation Anchor)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "بستن",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Text(
                        text = if (loanToEdit == null) "ثبت وام جدید" else "ویرایش وام",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = LoanIconHelper.getIconVector(selectedIconName),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(bottom = 12.dp))

                // Stepper Header Bar
                StepperIndicator(
                    currentStep = currentStep,
                    usePersianDigits = usePersianDigits
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Animated Multi-Step Body
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    AnimatedContent(
                        targetState = currentStep,
                        transitionSpec = {
                            if (targetState > initialState) {
                                (slideInHorizontally(animationSpec = tween(280)) { width -> -width } + fadeIn(animationSpec = tween(280))).togetherWith(
                                    slideOutHorizontally(animationSpec = tween(280)) { width -> width } + fadeOut(animationSpec = tween(280))
                                )
                            } else {
                                (slideInHorizontally(animationSpec = tween(280)) { width -> width } + fadeIn(animationSpec = tween(280))).togetherWith(
                                    slideOutHorizontally(animationSpec = tween(280)) { width -> -width } + fadeOut(animationSpec = tween(280))
                                )
                            }
                        },
                        label = "AddLoanStepAnimation"
                    ) { step ->
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            when (step) {
                                1 -> {
                                    StepOneFinancialContent(
                                        monthlyAmountDigits = monthlyAmountDigits,
                                        onMonthlyAmountDigitsChange = { monthlyAmountDigits = it },
                                        rawMonthlyAmount = rawMonthlyAmount,
                                        totalMonthsText = totalMonthsText,
                                        onTotalMonthsTextChange = { totalMonthsText = it },
                                        totalMonths = totalMonths,
                                        durationError = durationError,
                                        startDate = startDate,
                                        onOpenCalendarPicker = { showCalendarPicker = true },
                                        usePersianDigits = usePersianDigits,
                                        compactThousands = compactThousands
                                    )
                                }
                                2 -> {
                                    StepTwoEmblemContent(
                                        title = title,
                                        onTitleChange = { title = it },
                                        titleError = titleError,
                                        selectedIconName = selectedIconName,
                                        onSelectIconName = {
                                            selectedIconName = it
                                            customIconPath = null
                                        },
                                        selectedIconShape = selectedIconShape,
                                        onSelectIconShape = { selectedIconShape = it },
                                        customIconPath = customIconPath,
                                        onPickFromGallery = {
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        onDeleteCustomIcon = {
                                            // فیکس bug.md/SB-05: حذف فایل آیکون از دیسک نباید روی
                                            // main thread انجام شود (StrictMode DiskWrite) — اول state
                                            // فوری به‌روز می‌شود و حذف روی Dispatchers.IO می‌رود.
                                            val pathToDelete = customIconPath
                                            customIconPath = null
                                            if (pathToDelete != null) {
                                                iconScope.launch {
                                                    withContext(Dispatchers.IO) {
                                                        LoanIconHelper.deleteCustomIconFile(pathToDelete)
                                                    }
                                                }
                                            }
                                        },
                                        selectedColor = selectedColor,
                                        onSelectColor = { selectedColor = it },
                                        paletteOptions = paletteOptions
                                    )
                                }
                                3 -> {
                                    StepThreeConfirmationContent(
                                        title = title,
                                        rawMonthlyAmount = rawMonthlyAmount,
                                        totalMonths = totalMonths,
                                        endDate = endDate,
                                        isSharedMode = isSharedMode,
                                        onToggleSharedMode = { isSharedMode = it },
                                        sharesList = sharesList,
                                        calculatedMyShare = calculatedMyShare,
                                        othersTotalShare = othersTotalShare,
                                        sharesExceedMonthly = sharesExceedMonthly,
                                        onAddPartnerClick = { showAddPartnerDialog = true },
                                        onRemovePartner = { index -> sharesList.removeAt(index) },
                                        showScheduleTable = showScheduleTable,
                                        onToggleScheduleTable = { showScheduleTable = !showScheduleTable },
                                        paidInRangeCount = paidInRangeCount,
                                        startDate = startDate,
                                        selectedColor = selectedColor,
                                        currentShamsiDate = currentShamsiDate,
                                        paidYearMonths = paidYearMonths,
                                        overdueYearMonths = overdueYearMonths,
                                        unpaidArrivedMonths = unpaidArrivedMonths,
                                        onNodeClick = { clickedInstallment ->
                                            val m = ShamsiDateHelper.installmentMonth(startDate.year, startDate.month, clickedInstallment)
                                            val key = m.year to m.month
                                            paidYearMonths = if (key in paidYearMonths) paidYearMonths - key else paidYearMonths + key
                                        },
                                        onMarkAllUnpaidArrived = {
                                            paidYearMonths = paidYearMonths + unpaidArrivedMonths
                                        },
                                        usePersianDigits = usePersianDigits,
                                        compactThousands = compactThousands
                                    )
                                }
                            }
                        }
                    }
                }

                // Sticky Bottom Action Footer
                HorizontalDivider(modifier = Modifier.padding(top = 10.dp, bottom = 12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when (currentStep) {
                        1 -> {
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("انصراف و خروج")
                            }

                            Button(
                                onClick = { currentStep = 2 },
                                enabled = rawMonthlyAmount > 0L && durationError == null,
                                modifier = Modifier
                                    .weight(1.5f)
                                    .heightIn(min = 48.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("مرحله بعد", fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    // فیکس bug.md/NB-57: در چیدمان RTL فلشِ «بعدی» باید به سمت چپ اشاره کند
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        2 -> {
                            OutlinedButton(
                                onClick = { currentStep = 1 },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    // فیکس bug.md/NB-57: در چیدمان RTL فلشِ «بازگشت» باید به سمت راست اشاره کند
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("بازگشت")
                            }

                            Button(
                                onClick = { currentStep = 3 },
                                enabled = titleError == null && title.trim().isNotBlank(),
                                modifier = Modifier
                                    .weight(1.5f)
                                    .heightIn(min = 48.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("مرحله بعد", fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    // فیکس bug.md/NB-57: در چیدمان RTL فلشِ «بعدی» باید به سمت چپ اشاره کند
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        3 -> {
                            OutlinedButton(
                                onClick = { currentStep = 2 },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    // فیکس bug.md/NB-57: در چیدمان RTL فلشِ «بازگشت» باید به سمت راست اشاره کند
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("بازگشت")
                            }

                            Button(
                                enabled = !sharesExceedMonthly && titleError == null && durationError == null && rawMonthlyAmount > 0L && title.isNotBlank(),
                                onClick = {
                                    val finalShares = if (isSharedMode) sharesList.toList() else emptyList()
                                    val loan = (loanToEdit ?: Loan(
                                        title = title.ifBlank { "وام جدید" },
                                        dueDay = startDate.day,
                                        monthlyAmount = rawMonthlyAmount,
                                        totalMonths = totalMonths,
                                        paidMonths = paidInRangeCount
                                    )).copy(
                                        title = title.ifBlank { "وام جدید" },
                                        dueDay = startDate.day,
                                        monthlyAmount = rawMonthlyAmount,
                                        totalMonths = totalMonths,
                                        paidMonths = paidInRangeCount,
                                        isCurrentMonthPaid = (currentShamsiDate.year to currentShamsiDate.month) in paidYearMonths,
                                        startYear = startDate.year,
                                        startMonth = startDate.month,
                                        endYear = endDate.year,
                                        endMonth = endDate.month,
                                        myShareAmount = if (isSharedMode) calculatedMyShare else rawMonthlyAmount,
                                        hasPartners = isSharedMode && finalShares.isNotEmpty(),
                                        colorHex = selectedColor,
                                        iconName = selectedIconName,
                                        iconShape = selectedIconShape,
                                        customIconPath = customIconPath
                                    )

                                    onSave(loan, finalShares, paidYearMonths)
                                },
                                modifier = Modifier
                                    .weight(1.8f)
                                    .heightIn(min = 48.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("ذخیره و ثبت نهایی وام", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }

    // Calendar Picker Dialog
    if (showCalendarPicker) {
        ShamsiDatePickerDialog(
            initialDate = startDate,
            usePersianDigits = usePersianDigits,
            onDismiss = { showCalendarPicker = false },
            onDateSelected = { pickedDate ->
                startDate = pickedDate
                showCalendarPicker = false
            }
        )
    }

    // Add Partner Modal Dialog
    if (showAddPartnerDialog) {
        val partnerCandidates = allUsers.filter { !it.isPrimary }
        var selectedUserName by remember { mutableStateOf(partnerCandidates.firstOrNull()?.name ?: "") }
        var partnerAmountDigits by remember { mutableStateOf("") }
        var partnerDesc by remember { mutableStateOf("") }

        val partnerName = selectedUserName.trim()
        val partnerAmount = partnerAmountDigits.toLongOrNull() ?: 0L
        val partnerNameError: String? = when {
            partnerCandidates.isEmpty() -> null
            partnerName.isBlank() -> "نام شریک را انتخاب کنید."
            !InputLimits.isDefinedPartner(partnerName, partnerCandidates.map { it.name }) ->
                "شریک باید از کاربران تعریف‌شده انتخاب شود؛ ابتدا با دکمهٔ «+ کاربر جدید» ثبتش کنید."
            primaryUserName != null && PersianNameNormalizer.namesMatch(partnerName, primaryUserName) ->
                "«$partnerName» کاربر مبناست؛ سهم او به‌صورت خودکار از باقی‌مانده‌ی قسط محاسبه می‌شود و نمی‌تواند شریکِ همین وام ثبت شود."
            sharesList.any { PersianNameNormalizer.namesMatch(it.personName.trim(), partnerName) } ->
                "«$partnerName» قبلاً شریکِ همین وام ثبت شده است؛ برای تغییر مبلغ، سهم قبلی را حذف و دوباره ثبت کنید."
            else -> null
        }
        val partnerAmountError: String? = when {
            partnerAmount <= 0L -> "مبلغ سهم شریک باید بزرگ‌تر از صفر باشد."
            partnerAmount + othersTotalShare > rawMonthlyAmount ->
                "مجموع سهم شرکا (${NumberFormatter.formatPrice(partnerAmount + othersTotalShare, withUnit = true, usePersian = usePersianDigits, compactThousands = compactThousands)}) از مبلغ کل قسط ماهانه (${NumberFormatter.formatPrice(rawMonthlyAmount, withUnit = true, usePersian = usePersianDigits, compactThousands = compactThousands)}) بیشتر می‌شود؛ سهم کاربر مبنا نمی‌تواند منفی باشد."
            else -> null
        }

        AlertDialog(
            onDismissRequest = { showAddPartnerDialog = false },
            title = { Text("تعریف سهم شریک") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("انتخاب فرد:", style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { showCreateUserDialog = true }) {
                            Text("+ کاربر جدید", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    if (partnerCandidates.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(partnerCandidates, key = { it.id }) { user ->
                                val isSelected = selectedUserName == user.name
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { selectedUserName = user.name },
                                    label = { Text(user.name) },
                                    shape = RoundedCornerShape(8.dp)
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "هنوز کاربری غیر از کاربر مبنا تعریف نشده؛ با دکمهٔ «+ کاربر جدید» شریک را ثبت کنید.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    partnerNameError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    PriceInputField(
                        rawDigitsValue = partnerAmountDigits,
                        onRawDigitsChange = { partnerAmountDigits = it },
                        label = "مبلغ سهم شریک (تومان)",
                        placeholder = "مثلاً: ۸۰۰,۰۰۰",
                        usePersianDigits = usePersianDigits,
                        compactThousands = compactThousands,
                        modifier = Modifier.fillMaxWidth(),
                        isError = partnerAmountError != null,
                        errorText = partnerAmountError
                    )

                    OutlinedTextField(
                        value = partnerDesc,
                        onValueChange = { partnerDesc = it },
                        label = { Text("یادداشت / توضیحات") },
                        placeholder = { Text("توضیحات اختیاری...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = partnerCandidates.isNotEmpty() && partnerNameError == null && partnerAmountError == null,
                    onClick = {
                        val partnerPublicId = partnerCandidates
                            .firstOrNull { PersianNameNormalizer.namesMatch(it.name.trim(), partnerName) }
                            ?.publicId?.takeIf { it.isNotBlank() } ?: ""
                        sharesList.add(
                            DebtorShare(
                                loanId = loanToEdit?.id ?: 0L,
                                loanTitle = title.ifBlank { "وام جدید" },
                                personName = partnerName,
                                shareAmount = partnerAmount,
                                dueDay = startDate.day,
                                shareDescription = partnerDesc.trim(),
                                ownerPublicId = partnerPublicId
                            )
                        )
                        showAddPartnerDialog = false
                    }
                ) {
                    Text("ثبت سهم")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showAddPartnerDialog = false }) {
                    Text("انصراف")
                }
            }
        )

        if (showCreateUserDialog) {
            AddEditUserDialog(
                userToEdit = null,
                existingUsers = allUsers,
                onDismiss = { showCreateUserDialog = false },
                onSave = { newUser ->
                    onAddNewUser(newUser)
                    selectedUserName = newUser.name.trim()
                    showCreateUserDialog = false
                }
            )
        }
    }
}

