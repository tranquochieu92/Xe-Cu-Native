package com.salonxecu.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.salonxecu.app.data.AuthSession
import com.salonxecu.app.domain.SettlementCalculator
import com.salonxecu.app.model.*
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: MainViewModel) {
    val state by vm.state.collectAsState()
    val session by vm.session.collectAsState()
    val statusMessage by vm.statusMessage.collectAsState()

    var currentTab by remember { mutableIntStateOf(0) }
    var showAddVehicleDialog by remember { mutableStateOf(false) }
    var showAddOpDialog by remember { mutableStateOf(false) }
    var showAddCustomerDialog by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusMessage) {
        statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearMessage()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(state.salonName, fontWeight = FontWeight.Bold)
                        Text(
                            if (session != null) "Cloud: ${session?.email}" else "Chế độ Offline",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                },
                actions = {
                    if (session != null) {
                        IconButton(onClick = { vm.syncCloudNow() }) {
                            Icon(Icons.Default.Sync, contentDescription = "Đồng bộ")
                        }
                    }
                    IconButton(onClick = { vm.toggleDarkMode() }) {
                        Icon(
                            if (state.darkMode) Icons.Default.LightMode else Icons.Default.DarkMode,
                            contentDescription = "Giao diện"
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            when (currentTab) {
                0 -> FloatingActionButton(onClick = { showAddVehicleDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Nhập xe")
                }
                1 -> FloatingActionButton(onClick = { showAddOpDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Thêm chi phí")
                }
                2 -> FloatingActionButton(onClick = { showAddCustomerDialog = true }) {
                    Icon(Icons.Default.PersonAdd, contentDescription = "Thêm khách")
                }
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = currentTab == 0,
                    onClick = { currentTab = 0 },
                    icon = { Icon(Icons.Default.DirectionsCar, null) },
                    label = { Text("Kho xe") }
                )
                NavigationBarItem(
                    selected = currentTab == 1,
                    onClick = { currentTab = 1 },
                    icon = { Icon(Icons.Default.ReceiptLong, null) },
                    label = { Text("Vận hành") }
                )
                NavigationBarItem(
                    selected = currentTab == 2,
                    onClick = { currentTab = 2 },
                    icon = { Icon(Icons.Default.People, null) },
                    label = { Text("Khách hàng") }
                )
                NavigationBarItem(
                    selected = currentTab == 3,
                    onClick = { currentTab = 3 },
                    icon = { Icon(Icons.Default.BarChart, null) },
                    label = { Text("Báo cáo") }
                )
                NavigationBarItem(
                    selected = currentTab == 4,
                    onClick = { currentTab = 4 },
                    icon = { Icon(Icons.Default.Settings, null) },
                    label = { Text("Tài khoản") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            when (currentTab) {
                0 -> InventoryTab(
                    vehicles = state.vehicles,
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    onMarkSold = { v ->
                        vm.upsertVehicle(
                            v.copy(
                                status = "sold",
                                soldPrice = if (v.soldPrice > 0) v.soldPrice else v.expectedPrice,
                                soldDate = LocalDate.now().toString()
                            )
                        )
                    },
                    onDelete = { vm.deleteVehicle(it) }
                )
                1 -> OperationsTab(
                    expenses = state.opExpenses,
                    onDelete = { vm.deleteOpExpense(it) }
                )
                2 -> CustomersTab(customers = state.customers)
                3 -> ReportsTab(state = state)
                4 -> SettingsTab(
                    salonName = state.salonName,
                    session = session,
                    onSaveSalonName = { vm.updateSalonName(it) },
                    onSignIn = { url, key, email, pass -> vm.signInCloud(url, key, email, pass) },
                    onSignOut = { vm.signOutCloud() }
                )
            }
        }
    }

    if (showAddVehicleDialog) {
        AddVehicleDialog(
            onDismiss = { showAddVehicleDialog = false },
            onSave = {
                vm.upsertVehicle(it)
                showAddVehicleDialog = false
            }
        )
    }

    if (showAddOpDialog) {
        AddOpExpenseDialog(
            categories = state.opCategories,
            onDismiss = { showAddOpDialog = false },
            onSave = {
                vm.addOpExpense(it)
                showAddOpDialog = false
            }
        )
    }

    if (showAddCustomerDialog) {
        AddCustomerDialog(
            onDismiss = { showAddCustomerDialog = false },
            onSave = {
                vm.upsertCustomer(it)
                showAddCustomerDialog = false
            }
        )
    }
}

@Composable
private fun InventoryTab(
    vehicles: List<Vehicle>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onMarkSold: (Vehicle) -> Unit,
    onDelete: (String) -> Unit
) {
    val inStock = vehicles.filter { it.status != "sold" }
    val sold = vehicles.filter { it.status == "sold" }
    val capitalInStock = inStock.sumOf { SettlementCalculator.compute(it).totalCost }
    val totalProfit = sold.sumOf { SettlementCalculator.compute(it).myProfit }

    val filtered = vehicles.filter {
        searchQuery.isBlank() ||
            it.name.contains(searchQuery, ignoreCase = true) ||
            it.plate.contains(searchQuery, ignoreCase = true)
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard("Xe tồn kho", "${inStock.size} xe", Modifier.weight(1f))
                KpiCard("Vốn đọng", SettlementCalculator.formatMoney(capitalInStock), Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiCard("Đã bán", "${sold.size} xe", Modifier.weight(1f))
                KpiCard("Lãi ròng của tôi", SettlementCalculator.formatMoney(totalProfit), Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                label = { Text("Tìm tên xe, biển số...") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }

        items(filtered, key = { it.id }) { v ->
            val settlement = SettlementCalculator.compute(v)
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${v.name} ${v.year}", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        AssistChip(
                            onClick = {},
                            label = {
                                Text(
                                    when (v.status) {
                                        "sold" -> "Đã bán"
                                        "deposit" -> "Nhận cọc"
                                        else -> "Tồn kho"
                                    }
                                )
                            }
                        )
                    }
                    if (v.plate.isNotBlank()) Text("Biển số: ${v.plate}", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(6.dp))
                    Text("Giá nhập: ${SettlementCalculator.formatMoney(v.buyPrice)} • Tổng vốn: ${SettlementCalculator.formatMoney(settlement.totalCost)}")
                    Text(
                        if (v.status == "sold")
                            "Giá bán: ${SettlementCalculator.formatMoney(v.soldPrice)} • Lãi của tôi: ${SettlementCalculator.formatMoney(settlement.myProfit)}"
                        else
                            "Dự kiến bán: ${SettlementCalculator.formatMoney(v.expectedPrice)} • Lãi dự kiến: ${SettlementCalculator.formatMoney(settlement.myProfit)}",
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (v.status != "sold") {
                            OutlinedButton(onClick = { onMarkSold(v) }) {
                                Text("Chốt bán")
                            }
                        }
                        TextButton(onClick = { onDelete(v.id) }) {
                            Text("Xóa", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiCard(title: String, value: String, modifier: Modifier = Modifier) {
    ElevatedCard(modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun OperationsTab(expenses: List<OpExpense>, onDelete: (String) -> Unit) {
    val total = expenses.sumOf { it.amount }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            KpiCard("Tổng chi phí vận hành", SettlementCalculator.formatMoney(total), Modifier.fillMaxWidth())
        }
        items(expenses, key = { it.id }) { exp ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(14.dp).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(exp.title, fontWeight = FontWeight.Bold)
                        Text("${exp.category} • ${exp.date}", style = MaterialTheme.typography.bodySmall)
                        Text(SettlementCalculator.formatMoney(exp.amount), color = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { onDelete(exp.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Xóa")
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomersTab(customers: List<Customer>) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(customers, key = { it.id }) { c ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(c.name, fontWeight = FontWeight.Bold)
                    if (c.phone.isNotBlank()) Text("SĐT: ${c.phone}")
                    if (c.note.isNotBlank()) Text("Nhu cầu: ${c.note}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun ReportsTab(state: AppState) {
    val soldVehicles = state.vehicles.filter { it.status == "sold" }
    val grossProfit = soldVehicles.sumOf { SettlementCalculator.compute(it).myProfit }
    val opTotal = state.opExpenses.sumOf { it.amount }
    val netSalonProfit = grossProfit - opTotal

    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        KpiCard("Tổng lãi gộp bán xe (phần tôi)", SettlementCalculator.formatMoney(grossProfit), Modifier.fillMaxWidth())
        KpiCard("Tổng chi phí vận hành salon", SettlementCalculator.formatMoney(opTotal), Modifier.fillMaxWidth())
        KpiCard("Lợi nhuận ròng thực tế", SettlementCalculator.formatMoney(netSalonProfit), Modifier.fillMaxWidth())
    }
}

@Composable
private fun SettingsTab(
    salonName: String,
    session: AuthSession?,
    onSaveSalonName: (String) -> Unit,
    onSignIn: (String, String, String, String) -> Unit,
    onSignOut: () -> Unit
) {
    var nameInput by remember(salonName) { mutableStateOf(salonName) }
    var urlInput by remember { mutableStateOf("https://YOUR_PROJECT.supabase.co") }
    var keyInput by remember { mutableStateOf("") }
    var emailInput by remember { mutableStateOf("") }
    var passInput by remember { mutableStateOf("") }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Thông tin Salon", fontWeight = FontWeight.Bold)
            OutlinedTextField(value = nameInput, onValueChange = { nameInput = it }, label = { Text("Tên Salon") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Button(onClick = { onSaveSalonName(nameInput) }) { Text("Lưu tên Salon") }
        }
        item {
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))
            Text("Đồng bộ Cloud (Supabase)", fontWeight = FontWeight.Bold)
            if (session != null) {
                Text("Đang đăng nhập: ${session.email}")
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onSignOut) { Text("Đăng xuất") }
            } else {
                OutlinedTextField(value = urlInput, onValueChange = { urlInput = it }, label = { Text("Supabase URL") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = keyInput, onValueChange = { keyInput = it }, label = { Text("Supabase Anon Key") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = emailInput, onValueChange = { emailInput = it }, label = { Text("Email") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = passInput, onValueChange = { passInput = it }, label = { Text("Mật khẩu") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Button(onClick = { onSignIn(urlInput, keyInput, emailInput, passInput) }) {
                    Text("Đăng nhập & Đồng bộ")
                }
            }
        }
    }
}

@Composable
private fun AddVehicleDialog(onDismiss: () -> Unit, onSave: (Vehicle) -> Unit) {
    var name by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("") }
    var plate by remember { mutableStateOf("") }
    var buyPrice by remember { mutableStateOf("") }
    var expectedPrice by remember { mutableStateOf("") }
    var isCoInvest by remember { mutableStateOf(false) }
    var myCap by remember { mutableStateOf("") }
    var partnerCap by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nhập xe mới") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Tên xe (VD: Vios G)") })
                OutlinedTextField(value = year, onValueChange = { year = it }, label = { Text("Đời xe") })
                OutlinedTextField(value = plate, onValueChange = { plate = it }, label = { Text("Biển số") })
                OutlinedTextField(value = buyPrice, onValueChange = { buyPrice = it }, label = { Text("Giá nhập (VNĐ)") })
                OutlinedTextField(value = expectedPrice, onValueChange = { expectedPrice = it }, label = { Text("Giá dự kiến bán (VNĐ)") })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isCoInvest, onCheckedChange = { isCoInvest = it })
                    Text("Xe chung vốn với đối tác")
                }
                if (isCoInvest) {
                    OutlinedTextField(value = myCap, onValueChange = { myCap = it }, label = { Text("Vốn của tôi (VNĐ)") })
                    OutlinedTextField(value = partnerCap, onValueChange = { partnerCap = it }, label = { Text("Vốn đối tác (VNĐ)") })
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (name.isNotBlank()) {
                    onSave(
                        Vehicle(
                            name = name.trim(),
                            year = year.trim(),
                            plate = plate.trim(),
                            buyDate = LocalDate.now().toString(),
                            buyPrice = buyPrice.toDoubleOrNull() ?: 0.0,
                            expectedPrice = expectedPrice.toDoubleOrNull() ?: 0.0,
                            isCoInvest = isCoInvest,
                            myCapital = myCap.toDoubleOrNull() ?: 0.0,
                            partnerCapital = partnerCap.toDoubleOrNull() ?: 0.0
                        )
                    )
                }
            }) { Text("Lưu xe") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}

@Composable
private fun AddOpExpenseDialog(categories: List<String>, onDismiss: () -> Unit, onSave: (OpExpense) -> Unit) {
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    val category = categories.firstOrNull() ?: "Chi phí khác"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Thêm chi phí vận hành") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Nội dung chi") })
                OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Số tiền (VNĐ)") })
            }
        },
        confirmButton = {
            Button(onClick = {
                if (title.isNotBlank()) {
                    onSave(
                        OpExpense(
                            title = title.trim(),
                            category = category,
                            amount = amount.toDoubleOrNull() ?: 0.0,
                            date = LocalDate.now().toString()
                        )
                    )
                }
            }) { Text("Lưu") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}

@Composable
private fun AddCustomerDialog(onDismiss: () -> Unit, onSave: (Customer) -> Unit) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Thêm khách hàng") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Tên khách hàng") })
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Số điện thoại") })
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Xe quan tâm / Ghi chú") })
            }
        },
        confirmButton = {
            Button(onClick = {
                if (name.isNotBlank()) {
                    onSave(Customer(name = name.trim(), phone = phone.trim(), note = note.trim()))
                }
            }) { Text("Lưu") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}
