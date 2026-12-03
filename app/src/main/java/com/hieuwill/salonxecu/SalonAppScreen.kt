package com.hieuwill.salonxecu

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SalonAppScreen(viewModel: SalonViewModel) {
    val state by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val clipboard = LocalClipboardManager.current

    var showVehicleForm by remember { mutableStateOf(false) }
    var editingVehicle by remember { mutableStateOf<VehicleItem?>(null) }
    var detailVehicleId by remember { mutableStateOf<String?>(null) }
    var showOpExpenseDialog by remember { mutableStateOf(false) }
    var showCustomerDialog by remember { mutableStateOf(false) }

    val filePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) viewModel.importCsvFromUri(uri)
    }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeToast()
        }
    }

    val primaryColor = Color(state.accentPalette.primaryHex)
    val secondaryColor = Color(state.accentPalette.secondaryHex)
    val colorScheme = if (state.isDarkTheme) {
        darkColorScheme(primary = primaryColor, secondary = secondaryColor, background = Color(0xFF0B0F19), surface = Color(0xFF131926))
    } else {
        lightColorScheme(primary = primaryColor, secondary = secondaryColor, background = Color(0xFFF6F7FB), surface = Color.White)
    }

    MaterialTheme(colorScheme = colorScheme) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(state.salonInfo.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text(
                                if (state.salonInfo.address.isNotBlank()) state.salonInfo.address else "Quản lý mua bán ô tô & xe máy",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { viewModel.toggleTheme() }) {
                            Icon(if (state.isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode, contentDescription = "Đổi giao diện")
                        }
                        TextButton(onClick = { viewModel.selectTab("account") }) {
                            Text(if (state.cloudAuth.userEmail != null) "Đã đăng nhập" else "Tài khoản", fontSize = 12.sp)
                        }
                    }
                )
            },
            floatingActionButton = {
                if (state.activeTab == "inventory") {
                    ExtendedFloatingActionButton(
                        onClick = {
                            editingVehicle = null
                            showVehicleForm = true
                        },
                        icon = { Icon(Icons.Default.Add, contentDescription = null) },
                        text = { Text("Nhập xe") }
                    )
                }
            },
            bottomBar = {
                NavigationBar {
                    val tabs = listOf(
                        Triple("inventory", "Kho xe", Icons.Default.DirectionsCar),
                        Triple("operations", "Vận hành", Icons.Default.ReceiptLong),
                        Triple("customers", "Khách hàng", Icons.Default.People),
                        Triple("reports", "Báo cáo", Icons.Default.BarChart),
                        Triple("account", "Tài khoản", Icons.Default.AccountCircle)
                    )
                    tabs.forEach { (key, label, icon) ->
                        NavigationBarItem(
                            selected = state.activeTab == key,
                            onClick = { viewModel.selectTab(key) },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label, fontSize = 10.sp) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                when (state.activeTab) {
                    "inventory" -> InventoryTabView(
                        state = state,
                        onPrevMonth = { viewModel.stepMonth(-1) },
                        onNextMonth = { viewModel.stepMonth(1) },
                        onAllMonths = { viewModel.updateMonth(state.selectedMonth, allMonths = true) },
                        onSearchChange = viewModel::updateSearchQuery,
                        onFilterChange = viewModel::updateStatusFilter,
                        onOpenDetail = { detailVehicleId = it },
                        onEditVehicle = {
                            editingVehicle = it
                            showVehicleForm = true
                        }
                    )
                    "operations" -> OperationsTabView(
                        state = state,
                        onAddClick = { showOpExpenseDialog = true },
                        onAddCategory = viewModel::addOpCategory,
                        onDeleteOp = viewModel::deleteOpExpense
                    )
                    "customers" -> CustomersTabView(
                        state = state,
                        onAddClick = { showCustomerDialog = true },
                        onDeleteCustomer = viewModel::deleteCustomer
                    )
                    "reports" -> ReportsTabView(
                        state = state,
                        onExportCsv = {
                            val csv = viewModel.exportCsvString()
                            clipboard.setText(AnnotatedString(csv))
                            viewModel.showToast("Đã sao chép dữ liệu CSV ra bộ nhớ tạm")
                        },
                        onImportFile = { filePickerLauncher.launch("*/*") }
                    )
                    "account" -> AccountTabView(
                        state = state,
                        viewModel = viewModel,
                        onPickFile = { filePickerLauncher.launch("*/*") }
                    )
                }
            }
        }

        if (showVehicleForm) {
            VehicleFormDialog(
                initialVehicle = editingVehicle,
                onDismiss = { showVehicleForm = false },
                onSave = { v ->
                    viewModel.upsertVehicle(v)
                    showVehicleForm = false
                }
            )
        }

        val currentDetail = state.vehicles.firstOrNull { it.id == detailVehicleId }
        if (currentDetail != null) {
            VehicleDetailDialog(
                vehicle = currentDetail,
                onDismiss = { detailVehicleId = null },
                onAddExpense = { exp -> viewModel.addCarExpense(currentDetail.id, exp) },
                onAddPayment = { pay -> viewModel.addBuyerPayment(currentDetail.id, pay) },
                onSaveSale = { updated -> viewModel.upsertVehicle(updated) },
                onDelete = {
                    viewModel.deleteVehicle(currentDetail.id)
                    detailVehicleId = null
                }
            )
        }

        if (showOpExpenseDialog) {
            AddOpExpenseDialog(
                categories = state.opCategories,
                onDismiss = { showOpExpenseDialog = false },
                onSave = { item ->
                    viewModel.upsertOpExpense(item)
                    showOpExpenseDialog = false
                }
            )
        }

        if (showCustomerDialog) {
            AddCustomerDialog(
                vehicles = state.vehicles,
                onDismiss = { showCustomerDialog = false },
                onSave = { cust ->
                    viewModel.upsertCustomer(cust)
                    showCustomerDialog = false
                }
            )
        }
    }
}

@Composable
private fun InventoryTabView(
    state: SalonUiState,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onAllMonths: () -> Unit,
    onSearchChange: (String) -> Unit,
    onFilterChange: (String) -> Unit,
    onOpenDetail: (String) -> Unit,
    onEditVehicle: (VehicleItem) -> Unit
) {
    val filtered = remember(state.vehicles, state.searchQuery, state.statusFilter, state.selectedMonth, state.allMonths) {
        state.vehicles.filter { v ->
            val matchFilter = when (state.statusFilter) {
                "selling" -> v.status != "sold"
                "sold" -> v.status == "sold"
                "jv" -> v.isJv
                else -> true
            }
            val q = state.searchQuery.trim().lowercase()
            val matchSearch = q.isEmpty() || listOf(v.name, v.plate, v.vin, v.engineNo, v.sellerName, v.buyerName)
                .any { it.lowercase().contains(q) }
            val matchMonth = state.allMonths || dateToMonthKey(v.importDate) == state.selectedMonth ||
                (v.status == "sold" && dateToMonthKey(v.sellDate) == state.selectedMonth)
            matchFilter && matchSearch && matchMonth
        }
    }

    val totalCapital = filtered.sumOf { computeVehicleSettlement(it).totalCapital }
    val soldRevenue = filtered.filter { it.status == "sold" }.sumOf { it.sellPrice }
    val netProfit = filtered.filter { it.status == "sold" }.sumOf { computeVehicleSettlement(it).myProfit }
    val stockCount = filtered.count { it.status != "sold" }

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiBox("Tổng vốn", formatMoney(totalCapital), "${filtered.size} xe", Modifier.weight(1f))
                    KpiBox("Doanh thu bán", formatMoney(soldRevenue), "${filtered.count { it.status == "sold" }} đã bán", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiBox("Lãi của mình", formatMoney(netProfit), "Ròng sau chi phí", Modifier.weight(1f))
                    KpiBox("Tồn kho", "$stockCount xe", if (state.allMonths) "Tất cả tháng" else state.selectedMonth, Modifier.weight(1f))
                }
            }
        }

        item {
            Card {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onPrevMonth) { Icon(Icons.Default.ChevronLeft, contentDescription = "Tháng trước") }
                            Text(if (state.allMonths) "Tất cả tháng" else state.selectedMonth, fontWeight = FontWeight.Bold)
                            IconButton(onClick = onNextMonth) { Icon(Icons.Default.ChevronRight, contentDescription = "Tháng sau") }
                        }
                        FilterChip(selected = state.allMonths, onClick = onAllMonths, label = { Text("Tất cả tháng") })
                    }
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        placeholder = { Text("Tìm tên xe, biển số, số khung/máy, chủ xe...") }
                    )
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("all" to "Tất cả", "selling" to "Đang bán", "sold" to "Đã bán", "jv" to "Xe chung vốn").forEach { (key, title) ->
                            FilterChip(
                                selected = state.statusFilter == key,
                                onClick = { onFilterChange(key) },
                                label = { Text(title) }
                            )
                        }
                    }
                }
            }
        }

        items(filtered, key = { it.id }) { v ->
            val st = computeVehicleSettlement(v)
            Card(modifier = Modifier.fillMaxWidth().clickable { onOpenDetail(v.id) }) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("${v.name} ${if (v.plate.isNotBlank()) "• ${v.plate}" else ""}", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        AssistChip(
                            onClick = { onOpenDetail(v.id) },
                            label = { Text(if (v.status == "sold") "Đã bán" else "Đang bán") }
                        )
                    }
                    Text("Nhập: ${v.importDate.ifBlank { "-" }} ${if (v.isJv) "• Chung vốn" else ""}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HorizontalDivider()
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Column {
                            Text("Vốn/Mua", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatMoney(st.totalCapital), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        }
                        Column {
                            Text("Chi phí", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatMoney(st.totalExp), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        }
                        Column {
                            Text(if (v.status == "sold") "Lãi mình" else "Giá bán", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatMoney(if (v.status == "sold") st.myProfit else v.sellPrice), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { onEditVehicle(v) }) { Text("Sửa") }
                        TextButton(onClick = { onOpenDetail(v.id) }) { Text("Chi tiết & Quyết toán") }
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiBox(title: String, value: String, subtitle: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(title, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun OperationsTabView(
    state: SalonUiState,
    onAddClick: () -> Unit,
    onAddCategory: (String) -> Unit,
    onDeleteOp: (String) -> Unit
) {
    var newCat by remember { mutableStateOf("") }
    val totalOp = state.opExpenses.sumOf { it.amount }
    val totalCarExp = state.vehicles.sumOf { getVehicleExpensesTotal(it) }

    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Chi phí vận hành salon", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Button(onClick = onAddClick) { Text("+ Thêm chi phí") }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiBox("Tổng chi vận hành", formatMoney(totalOp), "${state.opExpenses.size} khoản", Modifier.weight(1f))
                KpiBox("Chi phí gắn xe", formatMoney(totalCarExp), "Tổng các xe", Modifier.weight(1f))
            }
        }
        item {
            Card {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Quản lý hạng mục chi", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = newCat, onValueChange = { newCat = it }, modifier = Modifier.weight(1f), singleLine = true, placeholder = { Text("Thêm hạng mục mới...") })
                        Button(onClick = {
                            onAddCategory(newCat)
                            newCat = ""
                        }) { Text("Thêm") }
                    }
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.opCategories.forEach { cat -> AssistChip(onClick = {}, label = { Text(cat) }) }
                    }
                }
            }
        }
        items(state.opExpenses, key = { it.id }) { e ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${e.category} • ${formatMoney(e.amount)}", fontWeight = FontWeight.Bold)
                        Text("${e.date} ${if (e.note.isNotBlank()) "• ${e.note}" else ""}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { onDeleteOp(e.id) }) { Icon(Icons.Default.Delete, contentDescription = "Xóa") }
                }
            }
        }
    }
}

@Composable
private fun CustomersTabView(
    state: SalonUiState,
    onAddClick: () -> Unit,
    onDeleteCustomer: (String) -> Unit
) {
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("Quản lý khách hàng (CRM)", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Button(onClick = onAddClick) { Text("+ Thêm khách hàng") }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiBox("Tổng khách", "${state.customers.size}", "Hồ sơ CRM", Modifier.weight(1f))
                KpiBox("Khách Hot", "${state.customers.count { it.status == "hot" }}", "Ưu tiên chốt", Modifier.weight(1f))
                KpiBox("Đã mua", "${state.customers.count { it.status == "bought" }}", "Chốt xe", Modifier.weight(1f))
            }
        }
        items(state.customers, key = { it.id }) { c ->
            val carName = state.vehicles.firstOrNull { it.id == c.interestedVehicleId }?.name
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("${c.name} • ${c.phone}", fontWeight = FontWeight.Bold)
                        AssistChip(onClick = {}, label = { Text(c.status.uppercase()) })
                    }
                    if (c.address.isNotBlank()) Text("Địa chỉ: ${c.address}", fontSize = 12.sp)
                    if (carName != null) Text("Xe quan tâm: $carName", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                    if (c.reminderAt.isNotBlank()) Text("Nhắc hẹn: ${c.reminderAt}", fontSize = 12.sp)
                    c.noteHistory.lastOrNull()?.let { Text("Ghi chú mới nhất: ${it.content}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        TextButton(onClick = { onDeleteCustomer(c.id) }) { Text("Xóa") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportsTabView(
    state: SalonUiState,
    onExportCsv: () -> Unit,
    onImportFile: () -> Unit
) {
    val sold = state.vehicles.filter { it.status == "sold" }
    val revenue = sold.sumOf { it.sellPrice }
    val grossProfit = sold.sumOf { computeVehicleSettlement(it).myProfit }
    val opCost = state.opExpenses.sumOf { it.amount }
    val netProfit = grossProfit - opCost

    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onExportCsv) { Text("Xuất CSV") }
                OutlinedButton(onClick = onImportFile) { Text("Nhập CSV / Dữ liệu") }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiBox("Doanh thu bán", formatMoney(revenue), "${sold.size} xe bán", Modifier.weight(1f))
                    KpiBox("Lãi gộp xe", formatMoney(grossProfit), "Phần của mình", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiBox("Chi vận hành", formatMoney(opCost), "Tổng chi salon", Modifier.weight(1f))
                    KpiBox("Lợi nhuận ròng", formatMoney(netProfit), "Sau vận hành", Modifier.weight(1f))
                }
            }
        }
        items(sold, key = { it.id }) { v ->
            val st = computeVehicleSettlement(v)
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text(v.name, fontWeight = FontWeight.Bold)
                        Text("Bán: ${formatMoney(st.sellPrice)} • Chi: ${formatMoney(st.totalExp)}", fontSize = 12.sp)
                    }
                    Text("Lãi: ${formatMoney(st.myProfit)}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun AccountTabView(
    state: SalonUiState,
    viewModel: SalonViewModel,
    onPickFile: () -> Unit
) {
    var email by remember { mutableStateOf(state.cloudAuth.userEmail ?: "") }
    var password by remember { mutableStateOf("") }
    var sbUrl by remember { mutableStateOf(state.cloudAuth.supabaseUrl) }
    var sbKey by remember { mutableStateOf(state.cloudAuth.supabaseAnonKey) }
    var salonName by remember { mutableStateOf(state.salonInfo.name) }
    var salonPhone by remember { mutableStateOf(state.salonInfo.phone) }
    var salonAddr by remember { mutableStateOf(state.salonInfo.address) }

    Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tài khoản & Đồng bộ đám mây (Supabase)", fontWeight = FontWeight.Bold)
                Text("Trạng thái: ${state.cloudAuth.syncStatus} ${state.cloudAuth.userEmail?.let { "• $it" } ?: ""}", fontSize = 12.sp)
                OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email tài khoản") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Mật khẩu") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { viewModel.signInSupabase(email, password) }) { Text("Đăng nhập") }
                    OutlinedButton(onClick = { viewModel.signOutSupabase() }) { Text("Đăng xuất") }
                }
                HorizontalDivider()
                OutlinedTextField(value = sbUrl, onValueChange = { sbUrl = it }, label = { Text("Supabase Project URL") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = sbKey, onValueChange = { sbKey = it }, label = { Text("Supabase Anon Key") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Button(onClick = { viewModel.updateSupabaseConfig(sbUrl, sbKey) }) { Text("Lưu cấu hình máy chủ") }
            }
        }

        Card {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Bảng màu chủ đạo", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    AccentPalette.entries.forEach { pal ->
                        val selected = state.accentPalette == pal
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { viewModel.setAccentPalette(pal) }) {
                            Box(
                                modifier = Modifier.size(32.dp).clip(CircleShape).background(Color(pal.primaryHex))
                                    .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                            )
                            Text(pal.label, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        Card {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Thông tin Salon", fontWeight = FontWeight.Bold)
                OutlinedTextField(value = salonName, onValueChange = { salonName = it }, label = { Text("Tên salon") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = salonPhone, onValueChange = { salonPhone = it }, label = { Text("Số điện thoại / Hotline") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = salonAddr, onValueChange = { salonAddr = it }, label = { Text("Địa chỉ salon") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Button(onClick = { viewModel.updateSalonInfo(SalonInfo(salonName, salonPhone, salonAddr, state.salonInfo.logo)) }) {
                    Text("Lưu thông tin salon")
                }
            }
        }

        Card {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Lưu trữ nội bộ & Nhập/Xuất", fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = onPickFile) { Text("Nhập dữ liệu từ tệp (.csv)") }
                Text("Tên app: Salon Xe Cũ • Tác giả: Hiếu Will • Phiên bản: v2.3.5.5", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun VehicleFormDialog(
    initialVehicle: VehicleItem?,
    onDismiss: () -> Unit,
    onSave: (VehicleItem) -> Unit
) {
    var step by remember { mutableStateOf(1) }
    var name by remember { mutableStateOf(initialVehicle?.name ?: "") }
    var variant by remember { mutableStateOf(initialVehicle?.variant ?: "") }
    var year by remember { mutableStateOf(initialVehicle?.year ?: "") }
    var plate by remember { mutableStateOf(initialVehicle?.plate ?: "") }
    var color by remember { mutableStateOf(initialVehicle?.color ?: "") }
    var vin by remember { mutableStateOf(initialVehicle?.vin ?: "") }
    var engineNo by remember { mutableStateOf(initialVehicle?.engineNo ?: "") }
    var importDate by remember {
        mutableStateOf(initialVehicle?.importDate?.ifBlank { null } ?: LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")))
    }
    var buyPriceStr by remember { mutableStateOf(if ((initialVehicle?.buyPrice ?: 0.0) > 0) initialVehicle!!.buyPrice.toLong().toString() else "") }
    var isJv by remember { mutableStateOf(initialVehicle?.isJv ?: false) }
    var partnerName by remember { mutableStateOf(initialVehicle?.jv?.partnerName ?: "") }
    var myCapStr by remember { mutableStateOf(initialVehicle?.jv?.myCapital?.toLong()?.toString() ?: "") }
    var partnerCapStr by remember { mutableStateOf(initialVehicle?.jv?.partnerCapital?.toLong()?.toString() ?: "") }
    var note by remember { mutableStateOf(initialVehicle?.note ?: "") }
    var sellerName by remember { mutableStateOf(initialVehicle?.sellerName ?: "") }
    var sellerPhone by remember { mutableStateOf(initialVehicle?.sellerPhone ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialVehicle == null) "Nhập xe mới (Bước $step/3)" : "Sửa thông tin xe (Bước $step/3)") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (step) {
                    1 -> {
                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Tên xe / Dòng xe *") }, singleLine = true)
                        OutlinedTextField(value = variant, onValueChange = { variant = it }, label = { Text("Phiên bản") }, singleLine = true)
                        OutlinedTextField(value = year, onValueChange = { year = it }, label = { Text("Năm SX") }, singleLine = true)
                        OutlinedTextField(value = plate, onValueChange = { plate = it.uppercase() }, label = { Text("Biển số") }, singleLine = true)
                        OutlinedTextField(value = color, onValueChange = { color = it }, label = { Text("Màu sắc") }, singleLine = true)
                        OutlinedTextField(value = vin, onValueChange = { vin = it }, label = { Text("Số khung (VIN)") }, singleLine = true)
                        OutlinedTextField(value = engineNo, onValueChange = { engineNo = it }, label = { Text("Số máy") }, singleLine = true)
                    }
                    2 -> {
                        OutlinedTextField(value = importDate, onValueChange = { importDate = it }, label = { Text("Ngày nhập (dd/MM/yyyy)") }, singleLine = true)
                        OutlinedTextField(value = buyPriceStr, onValueChange = { buyPriceStr = it }, label = { Text("Giá mua vào (đ)") }, singleLine = true)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = isJv, onCheckedChange = { isJv = it })
                            Text("Xe chung vốn")
                        }
                        if (isJv) {
                            OutlinedTextField(value = partnerName, onValueChange = { partnerName = it }, label = { Text("Đối tác chung vốn") }, singleLine = true)
                            OutlinedTextField(value = myCapStr, onValueChange = { myCapStr = it }, label = { Text("Vốn góp của mình") }, singleLine = true)
                            OutlinedTextField(value = partnerCapStr, onValueChange = { partnerCapStr = it }, label = { Text("Vốn góp đối tác") }, singleLine = true)
                        }
                        OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Ghi chú") })
                    }
                    3 -> {
                        OutlinedTextField(value = sellerName, onValueChange = { sellerName = it }, label = { Text("Chủ xe cũ") }, singleLine = true)
                        OutlinedTextField(value = sellerPhone, onValueChange = { sellerPhone = it }, label = { Text("SĐT chủ xe cũ") }, singleLine = true)
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (step > 1) {
                    TextButton(onClick = { step -= 1 }) { Text("Trước") }
                }
                if (step < 3) {
                    Button(onClick = { step += 1 }) { Text("Tiếp") }
                } else {
                    Button(onClick = {
                        if (name.isBlank()) return@Button
                        val buyVal = parseMoneyInput(buyPriceStr)
                        val myCap = parseMoneyInput(myCapStr).let { if (it > 0) it else buyVal }
                        val partnerCap = parseMoneyInput(partnerCapStr)
                        onSave(
                            (initialVehicle ?: VehicleItem(id = "car_${UUID.randomUUID()}", name = name.trim())).copy(
                                name = name.trim(),
                                variant = variant.trim(),
                                year = year.trim(),
                                plate = plate.trim().uppercase(),
                                color = color.trim(),
                                vin = vin.trim(),
                                engineNo = engineNo.trim(),
                                importDate = importDate.trim(),
                                buyPrice = if (isJv && (myCap + partnerCap) > 0) myCap + partnerCap else buyVal,
                                isJv = isJv,
                                jv = if (isJv) JvConfig(partnerName.trim(), myCap, partnerCap, "capital", 50.0) else null,
                                note = note.trim(),
                                sellerName = sellerName.trim(),
                                sellerPhone = sellerPhone.trim()
                            )
                        )
                    }) { Text("Lưu xe") }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Đóng") } }
    )
}

@Composable
private fun VehicleDetailDialog(
    vehicle: VehicleItem,
    onDismiss: () -> Unit,
    onAddExpense: (CarExpenseItem) -> Unit,
    onAddPayment: (BuyerPaymentItem) -> Unit,
    onSaveSale: (VehicleItem) -> Unit,
    onDelete: () -> Unit
) {
    val st = computeVehicleSettlement(vehicle)
    var expTitle by remember { mutableStateOf("") }
    var expAmount by remember { mutableStateOf("") }
    var isSold by remember { mutableStateOf(vehicle.status == "sold") }
    var sellPriceStr by remember { mutableStateOf(if (vehicle.sellPrice > 0) vehicle.sellPrice.toLong().toString() else "") }
    var buyerName by remember { mutableStateOf(vehicle.buyerName) }
    var buyerPhone by remember { mutableStateOf(vehicle.buyerPhone) }
    var payAmountStr by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${vehicle.name} ${if (vehicle.plate.isNotBlank()) "• ${vehicle.plate}" else ""}") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Vốn mua: ${formatMoney(st.totalCapital)} • Chi phí xe: ${formatMoney(st.totalExp)}", fontWeight = FontWeight.SemiBold)
                Text("Lãi của mình: ${formatMoney(st.myProfit)} • Thu về tổng: ${formatMoney(st.myTotalReturn)}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                if (st.isJv) {
                    Text("Đối tác (${vehicle.jv?.partnerName ?: ""}): Vốn ${formatMoney(st.partnerCapital)} • Lãi ${formatMoney(st.partnerProfit)}", fontSize = 12.sp)
                }
                HorizontalDivider()
                Text("Thêm chi phí xe", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                OutlinedTextField(value = expTitle, onValueChange = { expTitle = it }, label = { Text("Nội dung chi") }, singleLine = true)
                OutlinedTextField(value = expAmount, onValueChange = { expAmount = it }, label = { Text("Số tiền (đ)") }, singleLine = true)
                Button(onClick = {
                    val amt = parseMoneyInput(expAmount)
                    if (expTitle.isNotBlank() && amt > 0) {
                        onAddExpense(CarExpenseItem("exp_${UUID.randomUUID()}", expTitle.trim(), amt, LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")), "me"))
                        expTitle = ""; expAmount = ""
                    }
                }) { Text("+ Thêm chi phí xe") }

                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isSold, onCheckedChange = { isSold = it })
                    Text("Đã bán xe")
                }
                if (isSold) {
                    OutlinedTextField(value = sellPriceStr, onValueChange = { sellPriceStr = it }, label = { Text("Giá bán (đ)") }, singleLine = true)
                    OutlinedTextField(value = buyerName, onValueChange = { buyerName = it }, label = { Text("Tên khách mua") }, singleLine = true)
                    OutlinedTextField(value = buyerPhone, onValueChange = { buyerPhone = it }, label = { Text("SĐT khách mua") }, singleLine = true)
                    OutlinedTextField(value = payAmountStr, onValueChange = { payAmountStr = it }, label = { Text("Ghi nhận khoản thanh toán mới") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = {
                            onSaveSale(
                                vehicle.copy(
                                    status = "sold",
                                    sellDate = vehicle.sellDate.ifBlank { LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) },
                                    sellPrice = parseMoneyInput(sellPriceStr),
                                    buyerName = buyerName.trim(),
                                    buyerPhone = buyerPhone.trim()
                                )
                            )
                        }) { Text("Lưu bán xe") }
                        OutlinedButton(onClick = {
                            val pAmt = parseMoneyInput(payAmountStr)
                            if (pAmt > 0) {
                                onAddPayment(BuyerPaymentItem("pay_${UUID.randomUUID()}", pAmt, LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")), "Thanh toán"))
                                payAmountStr = ""
                            }
                        }) { Text("+ Thanh toán") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDelete) { Text("Xóa xe", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Đóng") } }
    )
}

@Composable
private fun AddOpExpenseDialog(
    categories: List<String>,
    onDismiss: () -> Unit,
    onSave: (OpExpenseItem) -> Unit
) {
    var selectedCat by remember { mutableStateOf(categories.firstOrNull() ?: "Khác") }
    var amountStr by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Thêm chi phí vận hành") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Hạng mục: $selectedCat", fontWeight = FontWeight.SemiBold)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.forEach { cat ->
                        FilterChip(selected = selectedCat == cat, onClick = { selectedCat = cat }, label = { Text(cat) })
                    }
                }
                OutlinedTextField(value = amountStr, onValueChange = { amountStr = it }, label = { Text("Số tiền (đ)") }, singleLine = true)
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Nội dung") })
            }
        },
        confirmButton = {
            Button(onClick = {
                val amt = parseMoneyInput(amountStr)
                if (amt > 0) {
                    onSave(OpExpenseItem("op_${UUID.randomUUID()}", LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")), selectedCat, amt, note.trim()))
                }
            }) { Text("Lưu") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}

@Composable
private fun AddCustomerDialog(
    vehicles: List<VehicleItem>,
    onDismiss: () -> Unit,
    onSave: (CustomerItem) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("interested") }
    var noteText by remember { mutableStateOf("") }
    var selectedCarId by remember { mutableStateOf(vehicles.firstOrNull()?.id ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Thêm khách hàng CRM") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Tên khách hàng *") }, singleLine = true)
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Số điện thoại") }, singleLine = true)
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Địa chỉ") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("hot" to "Hot", "interested" to "Quan tâm", "bought" to "Đã mua", "dropped" to "Bong").forEach { (k, lbl) ->
                        FilterChip(selected = status == k, onClick = { status = k }, label = { Text(lbl) })
                    }
                }
                OutlinedTextField(value = noteText, onValueChange = { noteText = it }, label = { Text("Nội dung trao đổi") })
                if (vehicles.isNotEmpty()) {
                    Text("Xe quan tâm:", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    vehicles.take(5).forEach { v ->
                        FilterChip(
                            selected = selectedCarId == v.id,
                            onClick = { selectedCarId = v.id },
                            label = { Text("${v.name} (${v.plate})") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (name.isBlank()) return@Button
                val notes = if (noteText.isNotBlank()) listOf(CustomerNoteEntry("n_${UUID.randomUUID()}", LocalDate.now().toString(), noteText.trim())) else emptyList()
                onSave(
                    CustomerItem(
                        id = "cust_${UUID.randomUUID()}",
                        name = name.trim(),
                        phone = phone.trim(),
                        address = address.trim(),
                        status = status,
                        callDate = LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")),
                        interestedVehicleId = selectedCarId,
                        noteHistory = notes
                    )
                )
            }) { Text("Lưu khách") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}
