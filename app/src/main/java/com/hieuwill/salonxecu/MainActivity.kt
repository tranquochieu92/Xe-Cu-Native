package com.hieuwill.salonxecu

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.hieuwill.salonxecu.data.*
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

data class PaletteOption(
    val id: String,
    val label: String,
    val lightPrimary: Color,
    val darkPrimary: Color
)

private val PALETTE_OPTIONS = listOf(
    PaletteOption("violet", "Tím Violet", Color(0xFF6D28D9), Color(0xFF8B5CF6)),
    PaletteOption("ocean", "Xanh Biển", Color(0xFF0284C7), Color(0xFF38BDF8)),
    PaletteOption("emerald", "Xanh Ngọc", Color(0xFF059669), Color(0xFF34D399)),
    PaletteOption("amber", "Cam Hổ Phách", Color(0xFFD97706), Color(0xFFFBBF24)),
    PaletteOption("rose", "Đỏ Ruby", Color(0xFFE11D48), Color(0xFFFB7185)),
    PaletteOption("indigo", "Xanh Chàm", Color(0xFF4338CA), Color(0xFF818CF8))
)

fun decodeBase64Image(base64OrDataUri: String): ImageBitmap? {
    if (base64OrDataUri.isBlank()) return null
    return runCatching {
        val rawB64 = base64OrDataUri.substringAfter(",", base64OrDataUri)
        val bytes = Base64.decode(rawB64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}

fun encodeUriToCompressedBase64(context: Context, uri: Uri, maxDim: Int = 1100, quality: Int = 76): String? {
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val original = BitmapFactory.decodeStream(input) ?: return null
            val w = original.width
            val h = original.height
            val scale = minOf(1f, maxDim.toFloat() / maxOf(w, h).toFloat())
            val targetW = (w * scale).toInt().coerceAtLeast(1)
            val targetH = (h * scale).toInt().coerceAtLeast(1)
            val resized = if (scale < 1f) Bitmap.createScaledBitmap(original, targetW, targetH, true) else original
            val out = ByteArrayOutputStream()
            resized.compress(Bitmap.CompressFormat.JPEG, quality, out)
            val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            "data:image/jpeg;base64,$b64"
        }
    }.getOrNull()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = SalonRepository(this)
        setContent {
            SalonXeCuNativeApp(activity = this, repo = repo)
        }
    }

    fun setImmersiveFullscreen(enable: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (enable) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SalonXeCuNativeApp(activity: MainActivity, repo: SalonRepository) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var state by remember { mutableStateOf<SalonAppState?>(null) }
    var isFullscreen by remember { mutableStateOf(false) }
    var activeDetailVehicleId by remember { mutableStateOf<String?>(null) }
    var editingVehicleId by remember { mutableStateOf<String?>(null) }
    var showVehicleFormDialog by remember { mutableStateOf(false) }
    var showOpExpDialog by remember { mutableStateOf(false) }
    var editingOpExpId by remember { mutableStateOf<String?>(null) }
    var showCustomerDialog by remember { mutableStateOf(false) }
    var editingCustomerId by remember { mutableStateOf<String?>(null) }
    var lightboxImageData by remember { mutableStateOf<Pair<String, String>?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        val loaded = repo.loadState()
        state = loaded
        if (loaded.displayPref.autoFullscreenOnOpen) {
            activity.setImmersiveFullscreen(true)
            isFullscreen = true
        }
    }

    val current = state ?: return

    fun commitState(mutator: (SalonAppState) -> SalonAppState) {
        val updated = mutator(current)
        state = updated
        scope.launch {
            repo.saveState(updated, touchTime = true)
        }
    }

    fun toast(msg: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    val isDark = current.theme == "dark"
    val palette = PALETTE_OPTIONS.firstOrNull { it.id == current.accentColor } ?: PALETTE_OPTIONS.first()
    val primaryColor = if (isDark) palette.darkPrimary else palette.lightPrimary

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = primaryColor,
            background = Color(0xFF0B0F19),
            surface = Color(0xFF131926),
            surfaceVariant = Color(0xFF1A2234),
            onPrimary = Color.White,
            onBackground = Color(0xFFF8FAFC),
            onSurface = Color(0xFFF8FAFC),
            onSurfaceVariant = Color(0xFF94A3B8),
            outline = Color(0xFF242E44)
        )
    } else {
        lightColorScheme(
            primary = primaryColor,
            background = Color(0xFFF6F7FB),
            surface = Color.White,
            surfaceVariant = Color(0xFFF1F3F9),
            onPrimary = Color.White,
            onBackground = Color(0xFF0F172A),
            onSurface = Color(0xFF0F172A),
            onSurfaceVariant = Color(0xFF64748B),
            outline = Color(0xFFE2E8F0)
        )
    }

    val exportXlsxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val bytes = repo.buildXlsxBytes(current)
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                toast("Đã xuất file Excel (.xlsx) thành công")
            }
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val txt = repo.exportJsonString(current)
                context.contentResolver.openOutputStream(uri)?.use { it.write(txt.toByteArray(Charsets.UTF_8)) }
                toast("Đã xuất tệp sao lưu JSON thành công")
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
                repo.parseJsonString(content)
                    .onSuccess { imported ->
                        val merged = imported.copy(
                            theme = current.theme,
                            accentColor = current.accentColor,
                            displayPref = current.displayPref,
                            cloudAuth = current.cloudAuth
                        )
                        state = merged
                        repo.saveState(merged, touchTime = true)
                        toast("Đã nhập dữ liệu từ JSON thành công")
                    }
                    .onFailure { toast("Lỗi đọc tệp JSON: ${it.message}") }
            }
        }
    }

    MaterialTheme(colorScheme = colorScheme) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val logoBmp = remember(current.salon.logo) { decodeBase64Image(current.salon.logo) }
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(primaryColor),
                                contentAlignment = Alignment.Center
                            ) {
                                if (logoBmp != null) {
                                    Image(
                                        bitmap = logoBmp,
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    Text(
                                        text = current.salon.name.take(2).uppercase().ifBlank { "SX" },
                                        color = Color.White,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = current.salon.name.ifBlank { "Salon Xe Cũ" },
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Quản lý mua bán ô tô & xe máy • v2.3.5.5",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            val next = !isFullscreen
                            activity.setImmersiveFullscreen(next)
                            isFullscreen = next
                            toast(if (next) "Đã bật toàn màn hình" else "Đã tắt toàn màn hình")
                        }) {
                            Icon(
                                imageVector = if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                contentDescription = "Toàn màn hình"
                            )
                        }
                        IconButton(onClick = {
                            scope.launch {
                                repo.syncWithSupabase(current)
                                    .onSuccess { synced ->
                                        state = synced
                                        repo.saveState(synced, touchTime = false)
                                        toast("Đã đồng bộ dữ liệu với Supabase")
                                    }
                                    .onFailure { toast(it.message ?: "Chưa đồng bộ được") }
                            }
                        }) {
                            Icon(Icons.Default.Sync, contentDescription = "Đồng bộ")
                        }
                        IconButton(onClick = {
                            commitState { it.copy(theme = if (it.theme == "dark") "light" else "dark") }
                        }) {
                            Icon(
                                imageVector = if (isDark) Icons.Default.LightMode else Icons.Default.DarkMode,
                                contentDescription = "Đổi giao diện"
                            )
                        }
                    }
                )
            },
            floatingActionButton = {
                if (current.uiFilter.activeTab == "inventory") {
                    ExtendedFloatingActionButton(
                        onClick = {
                            editingVehicleId = null
                            showVehicleFormDialog = true
                        },
                        containerColor = primaryColor,
                        contentColor = Color.White,
                        icon = { Icon(Icons.Default.Add, contentDescription = null) },
                        text = { Text("Nhập xe", fontWeight = FontWeight.Bold) }
                    )
                }
            },
            bottomBar = {
                val tab = current.uiFilter.activeTab
                NavigationBar {
                    NavigationBarItem(
                        selected = tab == "inventory",
                        onClick = { commitState { it.copy(uiFilter = it.uiFilter.copy(activeTab = "inventory")) } },
                        icon = { Icon(Icons.Default.DirectionsCar, contentDescription = null) },
                        label = { Text("Kho xe", fontSize = 11.sp) }
                    )
                    NavigationBarItem(
                        selected = tab == "operations",
                        onClick = { commitState { it.copy(uiFilter = it.uiFilter.copy(activeTab = "operations")) } },
                        icon = { Icon(Icons.Default.AccountBalanceWallet, contentDescription = null) },
                        label = { Text("Vận hành", fontSize = 11.sp) }
                    )
                    NavigationBarItem(
                        selected = tab == "customers",
                        onClick = { commitState { it.copy(uiFilter = it.uiFilter.copy(activeTab = "customers")) } },
                        icon = { Icon(Icons.Default.People, contentDescription = null) },
                        label = { Text("Khách hàng", fontSize = 11.sp) }
                    )
                    NavigationBarItem(
                        selected = tab == "reports",
                        onClick = { commitState { it.copy(uiFilter = it.uiFilter.copy(activeTab = "reports")) } },
                        icon = { Icon(Icons.Default.BarChart, contentDescription = null) },
                        label = { Text("Báo cáo", fontSize = 11.sp) }
                    )
                    NavigationBarItem(
                        selected = tab == "account",
                        onClick = { commitState { it.copy(uiFilter = it.uiFilter.copy(activeTab = "account")) } },
                        icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        label = { Text("Tài khoản", fontSize = 11.sp) }
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (current.uiFilter.activeTab) {
                    "inventory" -> InventoryTabScreen(
                        state = current,
                        primaryColor = primaryColor,
                        onUpdateFilter = { fn -> commitState { it.copy(uiFilter = fn(it.uiFilter)) } },
                        onOpenVehicleDetail = { vId -> activeDetailVehicleId = vId },
                        onEditVehicle = { vId ->
                            editingVehicleId = vId
                            showVehicleFormDialog = true
                        }
                    )

                    "operations" -> OperationsTabScreen(
                        state = current,
                        primaryColor = primaryColor,
                        onUpdateFilter = { fn -> commitState { it.copy(uiFilter = fn(it.uiFilter)) } },
                        onOpenAddOp = {
                            editingOpExpId = null
                            showOpExpDialog = true
                        },
                        onEditOp = { expId ->
                            editingOpExpId = expId
                            showOpExpDialog = true
                        },
                        onDeleteOp = { expId ->
                            commitState { s -> s.copy(opExpenses = s.opExpenses.filterNot { it.id == expId }) }
                            toast("Đã xóa chi phí vận hành")
                        },
                        onAddCategory = { cat ->
                            val clean = cat.trim()
                            if (clean.isNotBlank() && clean !in current.opCategories) {
                                commitState { it.copy(opCategories = it.opCategories + clean) }
                                toast("Đã thêm danh mục: $clean")
                            }
                        },
                        onRemoveCategory = { cat ->
                            commitState { it.copy(opCategories = it.opCategories.filterNot { it == cat }) }
                        },
                        onPreviewImage = { title, b64 -> lightboxImageData = title to b64 }
                    )

                    "customers" -> CustomersTabScreen(
                        state = current,
                        primaryColor = primaryColor,
                        onUpdateFilter = { fn -> commitState { it.copy(uiFilter = fn(it.uiFilter)) } },
                        onOpenAddCustomer = {
                            editingCustomerId = null
                            showCustomerDialog = true
                        },
                        onEditCustomer = { cId ->
                            editingCustomerId = cId
                            showCustomerDialog = true
                        },
                        onDeleteCustomer = { cId ->
                            commitState { s -> s.copy(customers = s.customers.filterNot { it.id == cId }) }
                            toast("Đã xóa khách hàng")
                        }
                    )

                    "reports" -> ReportsTabScreen(
                        state = current,
                        primaryColor = primaryColor,
                        onUpdateFilter = { fn -> commitState { it.copy(uiFilter = fn(it.uiFilter)) } },
                        onExportExcel = {
                            exportXlsxLauncher.launch("SalonXeCu_${Formatters.todayDDMMYYYY().replace("/", "-")}.xlsx")
                        },
                        onExportJson = {
                            exportJsonLauncher.launch("SalonXeCu_Backup_${Formatters.todayDDMMYYYY().replace("/", "-")}.json")
                        }
                    )

                    "account" -> AccountTabScreen(
                        state = current,
                        primaryColor = primaryColor,
                        onUpdateState = { fn -> commitState(fn) },
                        onImportJson = { importJsonLauncher.launch(arrayOf("application/json", "text/*")) },
                        onExportExcel = {
                            exportXlsxLauncher.launch("SalonXeCu_${Formatters.todayDDMMYYYY().replace("/", "-")}.xlsx")
                        },
                        onExportJson = {
                            exportJsonLauncher.launch("SalonXeCu_Backup_${Formatters.todayDDMMYYYY().replace("/", "-")}.json")
                        },
                        onAuthAction = { email, pw, isSignUp ->
                            scope.launch {
                                repo.signInSupabase(
                                    supabaseUrl = current.cloudAuth.supabaseUrl,
                                    anonKey = current.cloudAuth.supabaseAnonKey,
                                    email = email,
                                    password = pw,
                                    isSignUp = isSignUp
                                ).onSuccess { newAuth ->
                                    commitState { it.copy(cloudAuth = newAuth) }
                                    toast(if (isSignUp) "Đăng ký tài khoản thành công" else "Đăng nhập thành công")
                                }.onFailure { toast(it.message ?: "Lỗi xác thực") }
                            }
                        },
                        onSyncNow = {
                            scope.launch {
                                repo.syncWithSupabase(current)
                                    .onSuccess { synced ->
                                        state = synced
                                        repo.saveState(synced, touchTime = false)
                                        toast("Đồng bộ đám mây thành công")
                                    }
                                    .onFailure { toast(it.message ?: "Đồng bộ thất bại") }
                            }
                        },
                        onToast = ::toast
                    )
                }
            }
        }

        if (showVehicleFormDialog) {
            val existing = current.vehicles.firstOrNull { it.id == editingVehicleId }
            VehicleFormModal(
                existing = existing,
                primaryColor = primaryColor,
                onDismiss = { showVehicleFormDialog = false },
                onSave = { savedRec ->
                    commitState { s ->
                        val exists = s.vehicles.any { it.id == savedRec.id }
                        val nextList = if (exists) {
                            s.vehicles.map { if (it.id == savedRec.id) savedRec else it }
                        } else {
                            listOf(savedRec) + s.vehicles
                        }
                        s.copy(vehicles = nextList)
                    }
                    showVehicleFormDialog = false
                    toast(if (existing != null) "Đã cập nhật thông tin xe" else "Đã nhập xe mới vào kho")
                },
                onToast = ::toast
            )
        }

        val detailVehicle = current.vehicles.firstOrNull { it.id == activeDetailVehicleId }
        if (detailVehicle != null) {
            VehicleDetailModal(
                vehicle = detailVehicle,
                categories = current.opCategories,
                primaryColor = primaryColor,
                onDismiss = { activeDetailVehicleId = null },
                onEdit = {
                    editingVehicleId = detailVehicle.id
                    activeDetailVehicleId = null
                    showVehicleFormDialog = true
                },
                onDelete = {
                    commitState { s -> s.copy(vehicles = s.vehicles.filterNot { it.id == detailVehicle.id }) }
                    activeDetailVehicleId = null
                    toast("Đã xóa xe khỏi danh sách")
                },
                onUpdateVehicle = { updatedV ->
                    commitState { s ->
                        s.copy(vehicles = s.vehicles.map { if (it.id == updatedV.id) updatedV else it })
                    }
                },
                onPreviewImage = { title, b64 -> lightboxImageData = title to b64 },
                onToast = ::toast
            )
        }

        if (showOpExpDialog) {
            val existingExp = current.opExpenses.firstOrNull { it.id == editingOpExpId }
            OpExpenseModal(
                existing = existingExp,
                categories = current.opCategories,
                primaryColor = primaryColor,
                onDismiss = { showOpExpDialog = false },
                onSave = { savedExp ->
                    commitState { s ->
                        val nextCats = if (savedExp.category !in s.opCategories) {
                            s.opCategories + savedExp.category
                        } else {
                            s.opCategories
                        }
                        val nextList = if (s.opExpenses.any { it.id == savedExp.id }) {
                            s.opExpenses.map { if (it.id == savedExp.id) savedExp else it }
                        } else {
                            listOf(savedExp) + s.opExpenses
                        }
                        s.copy(opCategories = nextCats, opExpenses = nextList)
                    }
                    showOpExpDialog = false
                    toast("Đã lưu chi phí vận hành")
                },
                onToast = ::toast
            )
        }

        if (showCustomerDialog) {
            val existingCust = current.customers.firstOrNull { it.id == editingCustomerId }
            CustomerFormModal(
                existing = existingCust,
                sellingVehicles = current.vehicles.filter { it.status == "selling" },
                primaryColor = primaryColor,
                onDismiss = { showCustomerDialog = false },
                onSave = { savedCust ->
                    commitState { s ->
                        val nextList = if (s.customers.any { it.id == savedCust.id }) {
                            s.customers.map { if (it.id == savedCust.id) savedCust else it }
                        } else {
                            listOf(savedCust) + s.customers
                        }
                        s.copy(customers = nextList)
                    }
                    showCustomerDialog = false
                    toast("Đã lưu thông tin khách hàng")
                },
                onToast = ::toast
            )
        }

        lightboxImageData?.let { (caption, b64) ->
            val bmp = remember(b64) { decodeBase64Image(b64) }
            Dialog(
                onDismissRequest = { lightboxImageData = null },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.94f),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(caption, color = Color.White, fontWeight = FontWeight.SemiBold)
                            IconButton(onClick = { lightboxImageData = null }) {
                                Icon(Icons.Default.Close, contentDescription = "Đóng", tint = Color.White)
                            }
                        }
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = caption,
                                    modifier = Modifier.fillMaxWidth(),
                                    contentScale = ContentScale.Fit
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun InventoryTabScreen(
    state: SalonAppState,
    primaryColor: Color,
    onUpdateFilter: ((UiFilterState) -> UiFilterState) -> Unit,
    onOpenVehicleDetail: (String) -> Unit,
    onEditVehicle: (String) -> Unit
) {
    val ui = state.uiFilter
    val months = remember(state.vehicles, state.opExpenses, ui.selectedMonth) {
        val set = linkedSetOf(Formatters.currentMonthKey())
        if (ui.selectedMonth.isNotBlank()) set.add(ui.selectedMonth)
        state.vehicles.forEach {
            set.add(Formatters.dateToMonthKey(it.importDate))
            if (it.sellDate.isNotBlank()) set.add(Formatters.dateToMonthKey(it.sellDate))
        }
        state.opExpenses.forEach { set.add(Formatters.dateToMonthKey(it.date)) }
        set.sortedDescending()
    }

    val filteredVehicles = remember(state.vehicles, ui) {
        val q = ui.searchQuery.trim().lowercase()
        state.vehicles.filter { v ->
            val vMonth = Formatters.dateToMonthKey(v.importDate)
            val sMonth = if (v.sellDate.isNotBlank()) Formatters.dateToMonthKey(v.sellDate) else ""
            val matchMonth = ui.allMonths || vMonth == ui.selectedMonth || (v.status == "sold" && sMonth == ui.selectedMonth)
            val matchStatus = when (ui.statusFilter) {
                "selling" -> v.status != "sold"
                "sold" -> v.status == "sold"
                "jv" -> v.jv.enabled
                else -> true
            }
            val hay = listOf(v.name, v.variant, v.plate, v.vin, v.engineNo, v.sellerName, v.buyerName)
                .joinToString(" ")
                .lowercase()
            val matchQuery = q.isEmpty() || hay.contains(q)
            matchMonth && matchStatus && matchQuery
        }
    }

    val activeStock = state.vehicles.filter { it.status != "sold" }
    val stockCapital = activeStock.sumOf { SalonCalculator.settle(it).myCapital + SalonCalculator.settle(it).partnerCapital }
    val soldInList = filteredVehicles.filter { it.status == "sold" }
    val soldProfit = soldInList.sumOf { SalonCalculator.settle(it).netProfit }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiMiniCard("Xe đang bán", "${activeStock.size} xe", "Đang tồn kho", primaryColor, Modifier.weight(1f))
                    KpiMiniCard("Vốn tồn kho", Formatters.formatMoney(stockCapital), "Mua vào + vốn góp", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiMiniCard("Xe đã bán (lọc)", "${soldInList.size} xe", "Theo bộ lọc hiện tại", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                    KpiMiniCard(
                        label = "Lãi xe đã bán",
                        value = Formatters.formatMoney(soldProfit),
                        sub = "Sau trừ chi phí xe",
                        valueColor = if (soldProfit >= 0L) Color(0xFF059669) else Color(0xFFDC2626),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val curIdx = months.indexOf(ui.selectedMonth).coerceAtLeast(0)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    val nextIdx = (curIdx + 1).coerceAtMost(months.lastIndex)
                                    onUpdateFilter { it.copy(allMonths = false, selectedMonth = months[nextIdx]) }
                                },
                                modifier = Modifier.size(32.dp)
                            ) { Icon(Icons.Default.ChevronLeft, contentDescription = null) }
                            Text(
                                text = if (ui.allMonths) "Tất cả tháng" else Formatters.monthKeyLabel(ui.selectedMonth),
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                            IconButton(
                                onClick = {
                                    val prevIdx = (curIdx - 1).coerceAtLeast(0)
                                    onUpdateFilter { it.copy(allMonths = false, selectedMonth = months[prevIdx]) }
                                },
                                modifier = Modifier.size(32.dp)
                            ) { Icon(Icons.Default.ChevronRight, contentDescription = null) }
                        }

                        FilterChip(
                            selected = ui.allMonths,
                            onClick = { onUpdateFilter { it.copy(allMonths = !it.allMonths) } },
                            label = { Text("Tất cả tháng", fontSize = 12.sp) }
                        )
                    }

                    OutlinedTextField(
                        value = ui.searchQuery,
                        onValueChange = { txt -> onUpdateFilter { it.copy(searchQuery = txt) } },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("Tìm tên xe, biển số, số khung/máy, chủ xe...", fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        shape = RoundedCornerShape(11.dp)
                    )

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val chips = listOf(
                            "all" to "Tất cả",
                            "selling" to "Đang bán",
                            "sold" to "Đã bán",
                            "jv" to "Xe chung vốn"
                        )
                        chips.forEach { (key, label) ->
                            FilterChip(
                                selected = ui.statusFilter == key,
                                onClick = { onUpdateFilter { it.copy(statusFilter = key) } },
                                label = { Text(label, fontSize = 12.sp) }
                            )
                        }
                    }
                }
            }
        }

        if (filteredVehicles.isEmpty()) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text("Chưa có xe nào phù hợp bộ lọc", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            items(filteredVehicles, key = { it.id }) { v ->
                val s = SalonCalculator.settle(v)
                val thumb = remember(v.photos) { v.photos.firstOrNull()?.let(::decodeBase64Image) }
                Card(
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenVehicleDetail(v.id) }
                ) {
                    Column(modifier = Modifier.padding(11.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(11.dp), verticalAlignment = Alignment.Top) {
                            Box(
                                modifier = Modifier
                                    .size(80.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                if (thumb != null) {
                                    Image(bitmap = thumb, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                } else {
                                    Icon(Icons.Default.DirectionsCar, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = "${v.name} ${if (v.year > 0) "(${v.year})" else ""}".trim(),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Surface(
                                        color = if (s.isSold) Color(0x1F059669) else Color(0x1F0284C7),
                                        shape = CircleShape
                                    ) {
                                        Text(
                                            text = if (s.isSold) "Đã bán" else "Đang bán",
                                            color = if (s.isSold) Color(0xFF059669) else Color(0xFF0284C7),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }

                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (v.plate.isNotBlank()) {
                                        Text(v.plate, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (v.importDate.isNotBlank()) {
                                        Text("• Nhập ${v.importDate}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (v.jv.enabled) {
                                        Surface(color = primaryColor.copy(alpha = 0.14f), shape = CircleShape) {
                                            Text(
                                                text = "Chung vốn${if (v.jv.partnerName.isNotBlank()) ": ${v.jv.partnerName}" else ""}",
                                                color = primaryColor,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Giá mua", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(Formatters.formatMoney(v.buyPrice), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Chi phí xe", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(Formatters.formatMoney(s.totalExp), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(if (s.isSold) "Lãi ròng" else "Giá bán dự kiến", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    text = if (s.isSold) Formatters.formatMoney(s.netProfit) else (if (v.sellPrice > 0L) Formatters.formatMoney(v.sellPrice) else "Chưa chốt"),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (s.isSold) (if (s.netProfit >= 0L) Color(0xFF059669) else Color(0xFFDC2626)) else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = { onEditVehicle(v.id) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                                Text("Sửa xe", fontSize = 12.sp)
                            }
                            TextButton(onClick = { onOpenVehicleDetail(v.id) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                                Text("Chi tiết & Chốt bán", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = primaryColor)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OperationsTabScreen(
    state: SalonAppState,
    primaryColor: Color,
    onUpdateFilter: ((UiFilterState) -> UiFilterState) -> Unit,
    onOpenAddOp: () -> Unit,
    onEditOp: (String) -> Unit,
    onDeleteOp: (String) -> Unit,
    onAddCategory: (String) -> Unit,
    onRemoveCategory: (String) -> Unit,
    onPreviewImage: (String, String) -> Unit
) {
    val ui = state.uiFilter
    var newCatText by remember { mutableStateOf("") }
    val filtered = remember(state.opExpenses, ui.opMonth, ui.opCategory) {
        state.opExpenses.filter { e ->
            val matchM = ui.opMonth == "all" || ui.opMonth.isBlank() || Formatters.dateToMonthKey(e.date) == ui.opMonth
            val matchC = ui.opCategory == "all" || ui.opCategory.isBlank() || e.category == ui.opCategory
            matchM && matchC
        }
    }
    val totalAmt = filtered.sumOf { it.amount }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Chi phí vận hành salon", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Button(onClick = onOpenAddOp, colors = ButtonDefaults.buttonColors(containerColor = primaryColor)) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Thêm chi phí", fontSize = 12.sp)
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiMiniCard("Tổng chi phí lọc", Formatters.formatMoney(totalAmt), "${filtered.size} khoản chi", Color(0xFFDC2626), Modifier.weight(1f))
                KpiMiniCard("Danh mục chi", "${state.opCategories.size} mục", "Có thể tùy chỉnh", primaryColor, Modifier.weight(1f))
            }
        }

        item {
            Card(shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = ui.opMonth == "all",
                            onClick = { onUpdateFilter { it.copy(opMonth = "all") } },
                            label = { Text("Tất cả tháng", fontSize = 12.sp) }
                        )
                        FilterChip(
                            selected = ui.opMonth == Formatters.currentMonthKey(),
                            onClick = { onUpdateFilter { it.copy(opMonth = Formatters.currentMonthKey()) } },
                            label = { Text(Formatters.monthKeyLabel(Formatters.currentMonthKey()), fontSize = 12.sp) }
                        )
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = ui.opCategory == "all",
                            onClick = { onUpdateFilter { it.copy(opCategory = "all") } },
                            label = { Text("Tất cả hạng mục", fontSize = 12.sp) }
                        )
                        state.opCategories.forEach { cat ->
                            FilterChip(
                                selected = ui.opCategory == cat,
                                onClick = { onUpdateFilter { it.copy(opCategory = cat) } },
                                label = { Text(cat, fontSize = 12.sp) }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newCatText,
                            onValueChange = { newCatText = it },
                            placeholder = { Text("Thêm danh mục mới...", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                if (newCatText.isNotBlank()) {
                                    onAddCategory(newCatText)
                                    newCatText = ""
                                }
                            }
                        ) { Text("Thêm", fontSize = 12.sp) }
                    }
                }
            }
        }

        items(filtered, key = { it.id }) { exp ->
            Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(exp.category, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            Text("${exp.date}${if (exp.note.isNotBlank()) " • ${exp.note}" else ""}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(Formatters.formatMoney(exp.amount), fontWeight = FontWeight.ExtraBold, color = Color(0xFFDC2626))
                    }
                    if (exp.photos.isNotEmpty()) {
                        Row(
                            modifier = Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            exp.photos.forEachIndexed { idx, p ->
                                val bmp = remember(p) { decodeBase64Image(p) }
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { onPreviewImage("${exp.category} #${idx + 1}", p) },
                                        contentScale = ContentScale.Crop
                                    )
                                }
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { onEditOp(exp.id) }) { Text("Sửa", fontSize = 12.sp) }
                        TextButton(onClick = { onDeleteOp(exp.id) }) { Text("Xóa", fontSize = 12.sp, color = Color(0xFFDC2626)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomersTabScreen(
    state: SalonAppState,
    primaryColor: Color,
    onUpdateFilter: ((UiFilterState) -> UiFilterState) -> Unit,
    onOpenAddCustomer: () -> Unit,
    onEditCustomer: (String) -> Unit,
    onDeleteCustomer: (String) -> Unit
) {
    val ui = state.uiFilter
    val filtered = remember(state.customers, ui.custSearch, ui.custStatusFilter, ui.custVehicleFilterId) {
        val q = ui.custSearch.trim().lowercase()
        state.customers.filter { c ->
            val matchSt = ui.custStatusFilter == "all" || c.status == ui.custStatusFilter
            val matchCar = ui.custVehicleFilterId.isBlank() || c.interestedVehicleId == ui.custVehicleFilterId
            val notesStr = c.notes.joinToString(" ") { it.text } + " " + c.note
            val hay = "${c.name} ${c.phone} ${c.address} ${c.interestedVehicleName} $notesStr".lowercase()
            val matchQ = q.isEmpty() || hay.contains(q)
            matchSt && matchCar && matchQ
        }
    }

    val hotCount = state.customers.count { it.status == "hot" }
    val boughtCount = state.customers.count { it.status == "bought" }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Quản lý khách hàng (CRM)", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Button(onClick = onOpenAddCustomer, colors = ButtonDefaults.buttonColors(containerColor = primaryColor)) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Thêm khách", fontSize = 12.sp)
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                KpiMiniCard("Khách Hot", "$hotCount khách", "Chốt cơ hội cao", Color(0xFFDC2626), Modifier.weight(1f))
                KpiMiniCard("Đã mua xe", "$boughtCount khách", "Tổng ${state.customers.size} khách", Color(0xFF059669), Modifier.weight(1f))
            }
        }

        if (ui.custVehicleFilterId.isNotBlank()) {
            item {
                val carLabel = state.vehicles.firstOrNull { it.id == ui.custVehicleFilterId }?.name ?: ui.custVehicleFilterId
                Surface(
                    color = primaryColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Đang lọc khách quan tâm xe: $carLabel", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = primaryColor, modifier = Modifier.weight(1f))
                        TextButton(onClick = { onUpdateFilter { it.copy(custVehicleFilterId = "") } }) {
                            Text("Bỏ lọc", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ui.custSearch,
                        onValueChange = { txt -> onUpdateFilter { it.copy(custSearch = txt) } },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("Tìm tên khách, SĐT, địa chỉ, trao đổi...", fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) }
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "all" to "Tất cả",
                            "hot" to "🔥 Hot",
                            "interested" to "⭐ Quan tâm",
                            "bought" to "✅ Đã mua",
                            "dropped" to "❌ Bong"
                        ).forEach { (stKey, stLabel) ->
                            FilterChip(
                                selected = ui.custStatusFilter == stKey,
                                onClick = { onUpdateFilter { it.copy(custStatusFilter = stKey) } },
                                label = { Text(stLabel, fontSize = 12.sp) }
                            )
                        }
                    }
                }
            }
        }

        items(filtered, key = { it.id }) { c ->
            Card(shape = RoundedCornerShape(13.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(c.name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("${c.phone}${if (c.address.isNotBlank()) " • ${c.address}" else ""}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Surface(color = primaryColor.copy(alpha = 0.14f), shape = CircleShape) {
                            Text(
                                text = when (c.status) {
                                    "hot" -> "🔥 Hot"
                                    "bought" -> "✅ Đã mua"
                                    "dropped" -> "❌ Bong"
                                    else -> "⭐ Quan tâm"
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    if (c.interestedVehicleName.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.clickable {
                                if (c.interestedVehicleId.isNotBlank()) {
                                    onUpdateFilter { it.copy(custVehicleFilterId = c.interestedVehicleId) }
                                }
                            }
                        ) {
                            Text(
                                text = "Xe quan tâm: ${c.interestedVehicleName}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    val latestNote = c.notes.lastOrNull()?.let { "[${it.time}] ${it.text}" } ?: c.note
                    if (latestNote.isNotBlank()) {
                        Text(latestNote, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { onEditCustomer(c.id) }) { Text("Sửa / Ghi chú", fontSize = 12.sp) }
                        TextButton(onClick = { onDeleteCustomer(c.id) }) { Text("Xóa", fontSize = 12.sp, color = Color(0xFFDC2626)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportsTabScreen(
    state: SalonAppState,
    primaryColor: Color,
    onUpdateFilter: ((UiFilterState) -> UiFilterState) -> Unit,
    onExportExcel: () -> Unit,
    onExportJson: () -> Unit
) {
    val curMonth = Formatters.currentMonthKey()
    val periodMonth = state.uiFilter.reportValue.ifBlank { curMonth }
    val soldInMonth = state.vehicles.filter {
        it.status == "sold" && Formatters.dateToMonthKey(it.sellDate.ifBlank { it.importDate }) == periodMonth
    }
    val revenue = soldInMonth.sumOf { it.sellPrice }
    val grossProfit = soldInMonth.sumOf { SalonCalculator.settle(it).netProfit }
    val opCost = state.opExpenses.filter { Formatters.dateToMonthKey(it.date) == periodMonth }.sumOf { it.amount }
    val finalNet = grossProfit - opCost

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Báo cáo tài chính & quyết toán", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = onExportExcel, colors = ButtonDefaults.buttonColors(containerColor = primaryColor)) {
                        Text("Xuất Excel", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = onExportJson) {
                        Text("Sao lưu JSON", fontSize = 12.sp)
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Kỳ đang xem: ${Formatters.monthKeyLabel(periodMonth)}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = periodMonth == curMonth,
                            onClick = { onUpdateFilter { it.copy(reportValue = curMonth) } },
                            label = { Text("Tháng hiện tại", fontSize = 12.sp) }
                        )
                        state.vehicles.map { Formatters.dateToMonthKey(it.sellDate.ifBlank { it.importDate }) }
                            .distinct()
                            .take(4)
                            .forEach { mk ->
                                FilterChip(
                                    selected = periodMonth == mk,
                                    onClick = { onUpdateFilter { it.copy(reportValue = mk) } },
                                    label = { Text(mk, fontSize = 12.sp) }
                                )
                            }
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryRow("Số xe đã bán trong kỳ", "${soldInMonth.size} xe")
                    SummaryRow("Doanh thu bán xe", Formatters.formatMoney(revenue))
                    SummaryRow("Lợi nhuận gộp từ xe", Formatters.formatMoney(grossProfit))
                    SummaryRow("Chi phí vận hành salon", Formatters.formatMoney(opCost))
                    HorizontalDivider()
                    SummaryRow(
                        label = "Lợi nhuận thực tế sau vận hành",
                        value = Formatters.formatMoney(finalNet),
                        valueColor = if (finalNet >= 0L) Color(0xFF059669) else Color(0xFFDC2626)
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountTabScreen(
    state: SalonAppState,
    primaryColor: Color,
    onUpdateState: ((SalonAppState) -> SalonAppState) -> Unit,
    onImportJson: () -> Unit,
    onExportExcel: () -> Unit,
    onExportJson: () -> Unit,
    onAuthAction: (String, String, Boolean) -> Unit,
    onSyncNow: () -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    var email by remember { mutableStateOf(state.cloudAuth.userEmail.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var salonName by remember { mutableStateOf(state.salon.name) }
    var salonPhone by remember { mutableStateOf(state.salon.phone) }
    var salonAddr by remember { mutableStateOf(state.salon.address) }

    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            encodeUriToCompressedBase64(context, uri, maxDim = 420, quality = 80)?.let { b64 ->
                onUpdateState { it.copy(salon = it.salon.copy(logo = b64)) }
                onToast("Đã cập nhật logo salon")
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Tài khoản & Đồng bộ đám mây (Supabase)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        text = if (!state.cloudAuth.userEmail.isNullOrBlank()) {
                            "Đang đăng nhập: ${state.cloudAuth.userEmail}"
                        } else {
                            "Chưa đăng nhập tài khoản đám mây (đang lưu máy cục bộ)"
                        },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email tài khoản") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Mật khẩu") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onAuthAction(email, password, false) },
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                        ) { Text("Đăng nhập", fontSize = 12.sp) }
                        OutlinedButton(onClick = { onAuthAction(email, password, true) }) {
                            Text("Đăng ký", fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = onSyncNow) {
                            Text("Đồng bộ ngay", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Giao diện & Bảng màu", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = state.theme == "light",
                            onClick = { onUpdateState { it.copy(theme = "light") } },
                            label = { Text("Chế độ Sáng") }
                        )
                        FilterChip(
                            selected = state.theme == "dark",
                            onClick = { onUpdateState { it.copy(theme = "dark") } },
                            label = { Text("Chế độ Tối") }
                        )
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PALETTE_OPTIONS.forEach { opt ->
                            val dotCol = if (state.theme == "dark") opt.darkPrimary else opt.lightPrimary
                            FilterChip(
                                selected = state.accentColor == opt.id,
                                onClick = { onUpdateState { it.copy(accentColor = opt.id) } },
                                leadingIcon = {
                                    Box(modifier = Modifier.size(14.dp).clip(CircleShape).background(dotCol))
                                },
                                label = { Text(opt.label, fontSize = 12.sp) }
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Thông tin Salon", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    OutlinedTextField(value = salonName, onValueChange = { salonName = it }, label = { Text("Tên salon") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = salonPhone, onValueChange = { salonPhone = it }, label = { Text("Hotline") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = salonAddr, onValueChange = { salonAddr = it }, label = { Text("Địa chỉ") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onUpdateState {
                                    it.copy(salon = it.salon.copy(name = salonName.trim().ifBlank { "Salon Xe Cũ" }, phone = salonPhone.trim(), address = salonAddr.trim()))
                                }
                                onToast("Đã lưu thông tin salon")
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                        ) { Text("Lưu thông tin", fontSize = 12.sp) }
                        OutlinedButton(onClick = { logoPicker.launch("image/*") }) {
                            Text("Chọn Logo", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(14.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Sao lưu, Khôi phục & Xuất Excel", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onExportExcel, colors = ButtonDefaults.buttonColors(containerColor = primaryColor)) {
                            Text("Xuất .xlsx", fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = onExportJson) {
                            Text("Xuất JSON", fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = onImportJson) {
                            Text("Nhập JSON", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VehicleFormModal(
    existing: VehicleRecord?,
    primaryColor: Color,
    onDismiss: () -> Unit,
    onSave: (VehicleRecord) -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    var step by remember { mutableStateOf(1) }
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var variant by remember { mutableStateOf(existing?.variant.orEmpty()) }
    var yearText by remember { mutableStateOf(existing?.year?.takeIf { it > 0 }?.toString().orEmpty()) }
    var plate by remember { mutableStateOf(existing?.plate.orEmpty()) }
    var color by remember { mutableStateOf(existing?.color.orEmpty()) }
    var vin by remember { mutableStateOf(existing?.vin.orEmpty()) }
    var engineNo by remember { mutableStateOf(existing?.engineNo.orEmpty()) }
    var importDate by remember { mutableStateOf(existing?.importDate?.ifBlank { Formatters.todayDDMMYYYY() } ?: Formatters.todayDDMMYYYY()) }
    var buyPriceText by remember { mutableStateOf(existing?.buyPrice?.takeIf { it > 0L }?.toString().orEmpty()) }
    var isJv by remember { mutableStateOf(existing?.jv?.enabled ?: false) }
    var partnerName by remember { mutableStateOf(existing?.jv?.partnerName.orEmpty()) }
    var myCapText by remember { mutableStateOf(existing?.jv?.myCapital?.takeIf { it > 0L }?.toString().orEmpty()) }
    var partnerCapText by remember { mutableStateOf(existing?.jv?.partnerCapital?.takeIf { it > 0L }?.toString().orEmpty()) }
    var profitMode by remember { mutableStateOf(existing?.jv?.profitMode ?: "capital") }
    var myProfitPctText by remember { mutableStateOf((existing?.jv?.myProfitPct ?: 50.0).toString()) }
    var note by remember { mutableStateOf(existing?.note.orEmpty()) }
    var sellerName by remember { mutableStateOf(existing?.sellerName.orEmpty()) }
    var sellerPhone by remember { mutableStateOf(existing?.sellerPhone.orEmpty()) }
    var photos by remember { mutableStateOf(existing?.photos ?: emptyList()) }
    var sellerIdPhotos by remember { mutableStateOf(existing?.sellerIdPhotos ?: emptyList()) }

    val carPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        val added = uris.mapNotNull { encodeUriToCompressedBase64(context, it) }
        if (added.isNotEmpty()) photos = photos + added
    }

    val idPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        val added = uris.mapNotNull { encodeUriToCompressedBase64(context, it) }
        if (added.isNotEmpty()) sellerIdPhotos = sellerIdPhotos + added
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.96f).fillMaxHeight(0.9f),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(if (existing != null) "Chỉnh sửa xe" else "Nhập xe mới", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = null) }
                }
                HorizontalDivider()

                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1 to "1. Xe", 2 to "2. Vốn", 3 to "3. Ảnh & Chủ").forEach { (sNum, sLabel) ->
                            FilterChip(
                                selected = step == sNum,
                                onClick = { step = sNum },
                                label = { Text(sLabel, fontSize = 11.5.sp) }
                            )
                        }
                    }

                    when (step) {
                        1 -> {
                            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Tên xe / Dòng xe *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = variant, onValueChange = { variant = it }, label = { Text("Phiên bản") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = yearText, onValueChange = { yearText = it }, label = { Text("Năm SX") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = plate, onValueChange = { plate = it }, label = { Text("Biển số") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = color, onValueChange = { color = it }, label = { Text("Màu sắc") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = vin, onValueChange = { vin = it }, label = { Text("Số khung") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = engineNo, onValueChange = { engineNo = it }, label = { Text("Số máy") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                        }

                        2 -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = importDate, onValueChange = { importDate = it }, label = { Text("Ngày nhập *") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = buyPriceText, onValueChange = { buyPriceText = it }, label = { Text("Giá mua vào *") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { isJv = !isJv }) {
                                Checkbox(checked = isJv, onCheckedChange = { isJv = it })
                                Text("Đây là xe chung vốn", fontWeight = FontWeight.SemiBold)
                            }
                            if (isJv) {
                                OutlinedTextField(value = partnerName, onValueChange = { partnerName = it }, label = { Text("Salon / Đối tác chung vốn") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(value = myCapText, onValueChange = { myCapText = it }, label = { Text("Vốn của mình") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(value = partnerCapText, onValueChange = { partnerCapText = it }, label = { Text("Vốn đối tác") }, singleLine = true, modifier = Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    FilterChip(selected = profitMode == "capital", onClick = { profitMode = "capital" }, label = { Text("Chia theo vốn", fontSize = 12.sp) })
                                    FilterChip(selected = profitMode == "custom", onClick = { profitMode = "custom" }, label = { Text("Chia % tự chọn", fontSize = 12.sp) })
                                }
                                if (profitMode == "custom") {
                                    OutlinedTextField(value = myProfitPctText, onValueChange = { myProfitPctText = it }, label = { Text("Tỷ lệ lãi của mình (%)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                }
                            }
                            OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Ghi chú tình trạng xe") }, modifier = Modifier.fillMaxWidth())
                        }

                        3 -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = sellerName, onValueChange = { sellerName = it }, label = { Text("Tên chủ xe cũ") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = sellerPhone, onValueChange = { sellerPhone = it }, label = { Text("SĐT chủ cũ") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                            Button(onClick = { carPhotoPicker.launch("image/*") }) { Text("Chọn ảnh xe (${photos.size})", fontSize = 12.sp) }
                            Button(onClick = { idPhotoPicker.launch("image/*") }) { Text("Chọn ảnh CCCD / Giấy tờ (${sellerIdPhotos.size})", fontSize = 12.sp) }
                        }
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (step > 1) {
                        OutlinedButton(onClick = { step -= 1 }) { Text("Quay lại") }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (step < 3) {
                            Button(
                                onClick = { step += 1 },
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                            ) { Text("Tiếp theo") }
                        }
                        Button(
                            onClick = {
                                if (name.trim().isEmpty()) {
                                    onToast("Vui lòng nhập tên xe")
                                    return@Button
                                }
                                val buyVal = Formatters.parseMoney(buyPriceText)
                                val myCapVal = Formatters.parseMoney(myCapText)
                                val partnerCapVal = Formatters.parseMoney(partnerCapText)
                                val record = (existing ?: VehicleRecord(id = Formatters.newId("v"))).copy(
                                    name = name.trim(),
                                    variant = variant.trim(),
                                    year = yearText.trim().toIntOrNull() ?: 0,
                                    plate = plate.trim().uppercase(),
                                    color = color.trim(),
                                    vin = vin.trim().uppercase(),
                                    engineNo = engineNo.trim().uppercase(),
                                    importDate = importDate.trim().ifBlank { Formatters.todayDDMMYYYY() },
                                    buyPrice = buyVal,
                                    note = note.trim(),
                                    sellerName = sellerName.trim(),
                                    sellerPhone = sellerPhone.trim(),
                                    photos = photos,
                                    sellerIdPhotos = sellerIdPhotos,
                                    jv = JointVentureInfo(
                                        enabled = isJv,
                                        partnerName = partnerName.trim(),
                                        myCapital = if (isJv) myCapVal else buyVal,
                                        partnerCapital = if (isJv) partnerCapVal else 0L,
                                        profitMode = profitMode,
                                        myProfitPct = myProfitPctText.toDoubleOrNull() ?: 50.0
                                    )
                                )
                                onSave(record)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669))
                        ) { Text("Lưu xe") }
                    }
                }
            }
        }
    }
}

@Composable
private fun VehicleDetailModal(
    vehicle: VehicleRecord,
    categories: List<String>,
    primaryColor: Color,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onUpdateVehicle: (VehicleRecord) -> Unit,
    onPreviewImage: (String, String) -> Unit,
    onToast: (String) -> Unit
) {
    var tab by remember { mutableStateOf("overview") }
    var expCat by remember { mutableStateOf(categories.firstOrNull() ?: "Khác") }
    var expAmtText by remember { mutableStateOf("") }
    var expNote by remember { mutableStateOf("") }
    var sellPriceText by remember { mutableStateOf(if (vehicle.sellPrice > 0L) vehicle.sellPrice.toString() else "") }
    var buyerName by remember { mutableStateOf(vehicle.buyerName) }
    var buyerPhone by remember { mutableStateOf(vehicle.buyerPhone) }
    var isSold by remember { mutableStateOf(vehicle.status == "sold") }
    val settlement = remember(vehicle) { SalonCalculator.settle(vehicle) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.96f).fillMaxHeight(0.9f),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(vehicle.name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("${vehicle.plate} • Nhập ${vehicle.importDate}", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = onEdit) { Text("Sửa xe") }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = null) }
                }
                HorizontalDivider()

                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = tab == "overview", onClick = { tab = "overview" }, label = { Text("Tổng quan & Ảnh", fontSize = 12.sp) })
                        FilterChip(selected = tab == "expenses", onClick = { tab = "expenses" }, label = { Text("Chi phí & Vốn", fontSize = 12.sp) })
                        FilterChip(selected = tab == "sale", onClick = { tab = "sale" }, label = { Text("Chốt bán", fontSize = 12.sp) })
                    }

                    when (tab) {
                        "overview" -> {
                            SummaryRow("Giá mua vào", Formatters.formatMoney(vehicle.buyPrice))
                            SummaryRow("Tổng chi phí xe", Formatters.formatMoney(settlement.totalExp))
                            SummaryRow("Lãi ròng dự kiến / chốt", Formatters.formatMoney(settlement.netProfit))
                            if (vehicle.photos.isNotEmpty()) {
                                Text("Ảnh xe (${vehicle.photos.size})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    vehicle.photos.forEachIndexed { idx, p ->
                                        decodeBase64Image(p)?.let { bmp ->
                                            Image(
                                                bitmap = bmp,
                                                contentDescription = null,
                                                modifier = Modifier.size(84.dp).clip(RoundedCornerShape(10.dp)).clickable { onPreviewImage("${vehicle.name} #${idx + 1}", p) },
                                                contentScale = ContentScale.Crop
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        "expenses" -> {
                            if (vehicle.jv.enabled) {
                                Card(shape = RoundedCornerShape(12.dp)) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("Quyết toán chung vốn (${vehicle.jv.partnerName.ifBlank { "Đối tác" }})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        SummaryRow("Vốn của mình (${String.format("%.1f", settlement.myCapitalPct)}%)", Formatters.formatMoney(settlement.myCapital))
                                        SummaryRow("Vốn đối tác (${String.format("%.1f", settlement.partnerCapitalPct)}%)", Formatters.formatMoney(settlement.partnerCapital))
                                        SummaryRow("Lãi của mình (${String.format("%.1f", settlement.myProfitPct)}%)", Formatters.formatMoney(settlement.myProfit))
                                        SummaryRow("Lãi đối tác", Formatters.formatMoney(settlement.partnerProfit))
                                        SummaryRow("Tổng thu hồi của mình", Formatters.formatMoney(settlement.myTotalReturn))
                                        SummaryRow("Tổng thu hồi đối tác", Formatters.formatMoney(settlement.partnerTotalReturn))
                                    }
                                }
                            }

                            OutlinedTextField(value = expCat, onValueChange = { expCat = it }, label = { Text("Hạng mục chi") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = expAmtText, onValueChange = { expAmtText = it }, label = { Text("Số tiền chi (VNĐ)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = expNote, onValueChange = { expNote = it }, label = { Text("Ghi chú chi phí") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Button(
                                onClick = {
                                    val amt = Formatters.parseMoney(expAmtText)
                                    if (amt <= 0L) {
                                        onToast("Vui lòng nhập số tiền chi hợp lệ")
                                        return@Button
                                    }
                                    val newExp = VehicleExpense(
                                        id = Formatters.newId("exp"),
                                        date = Formatters.todayDDMMYYYY(),
                                        category = expCat.trim().ifBlank { "Khác" },
                                        amount = amt,
                                        note = expNote.trim()
                                    )
                                    onUpdateVehicle(vehicle.copy(expenses = vehicle.expenses + newExp))
                                    expAmtText = ""
                                    expNote = ""
                                    onToast("Đã thêm chi phí xe")
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                            ) { Text("Thêm chi phí xe", fontSize = 12.sp) }

                            vehicle.expenses.forEach { e ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${e.date} • ${e.category}${if (e.note.isNotBlank()) " (${e.note})" else ""}", fontSize = 12.sp, modifier = Modifier.weight(1f))
                                    Text(Formatters.formatMoney(e.amount), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        "sale" -> {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { isSold = !isSold }) {
                                Checkbox(checked = isSold, onCheckedChange = { isSold = it })
                                Text("Đánh dấu xe đã chốt bán", fontWeight = FontWeight.Bold)
                            }
                            OutlinedTextField(value = sellPriceText, onValueChange = { sellPriceText = it }, label = { Text("Giá bán (VNĐ)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = buyerName, onValueChange = { buyerName = it }, label = { Text("Tên khách mua") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = buyerPhone, onValueChange = { buyerPhone = it }, label = { Text("SĐT khách mua") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Button(
                                onClick = {
                                    val sPrice = Formatters.parseMoney(sellPriceText)
                                    onUpdateVehicle(
                                        vehicle.copy(
                                            status = if (isSold || sPrice > 0L) "sold" else "selling",
                                            sellPrice = sPrice,
                                            sellDate = if ((isSold || sPrice > 0L) && vehicle.sellDate.isBlank()) Formatters.todayDDMMYYYY() else vehicle.sellDate,
                                            buyerName = buyerName.trim(),
                                            buyerPhone = buyerPhone.trim()
                                        )
                                    )
                                    onToast("Đã lưu thông tin chốt bán")
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669))
                            ) { Text("Lưu chốt bán") }
                        }
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = onDelete) { Text("Xóa xe", color = Color(0xFFDC2626)) }
                    TextButton(onClick = onDismiss) { Text("Đóng") }
                }
            }
        }
    }
}

@Composable
private fun OpExpenseModal(
    existing: OpExpenseRecord?,
    categories: List<String>,
    primaryColor: Color,
    onDismiss: () -> Unit,
    onSave: (OpExpenseRecord) -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    var date by remember { mutableStateOf(existing?.date?.ifBlank { Formatters.todayDDMMYYYY() } ?: Formatters.todayDDMMYYYY()) }
    var category by remember { mutableStateOf(existing?.category ?: (categories.firstOrNull() ?: "Khác")) }
    var amountText by remember { mutableStateOf(existing?.amount?.takeIf { it > 0L }?.toString().orEmpty()) }
    var note by remember { mutableStateOf(existing?.note.orEmpty()) }
    var photos by remember { mutableStateOf(existing?.photos ?: emptyList()) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        val added = uris.mapNotNull { encodeUriToCompressedBase64(context, it) }
        if (added.isNotEmpty()) photos = photos + added
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (existing != null) "Sửa chi phí vận hành" else "Thêm chi phí vận hành", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("Ngày chi (DD/MM/YYYY)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Hạng mục") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = amountText, onValueChange = { amountText = it }, label = { Text("Số tiền (VNĐ)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Nội dung chi tiết") }, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = { picker.launch("image/*") }) { Text("Ảnh hóa đơn (${photos.size})", fontSize = 12.sp) }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Hủy") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val amt = Formatters.parseMoney(amountText)
                            if (amt <= 0L) {
                                onToast("Vui lòng nhập số tiền chi")
                                return@Button
                            }
                            onSave(
                                OpExpenseRecord(
                                    id = existing?.id ?: Formatters.newId("op"),
                                    date = date.trim().ifBlank { Formatters.todayDDMMYYYY() },
                                    category = category.trim().ifBlank { "Khác" },
                                    amount = amt,
                                    note = note.trim(),
                                    photos = photos
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                    ) { Text("Lưu") }
                }
            }
        }
    }
}

@Composable
private fun CustomerFormModal(
    existing: CustomerRecord?,
    sellingVehicles: List<VehicleRecord>,
    primaryColor: Color,
    onDismiss: () -> Unit,
    onSave: (CustomerRecord) -> Unit,
    onToast: (String) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var phone by remember { mutableStateOf(existing?.phone.orEmpty()) }
    var address by remember { mutableStateOf(existing?.address.orEmpty()) }
    var status by remember { mutableStateOf(existing?.status ?: "interested") }
    var noteText by remember { mutableStateOf("") }
    var selectedVehicleId by remember { mutableStateOf(existing?.interestedVehicleId.orEmpty()) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(if (existing != null) "Sửa khách hàng" else "Thêm khách hàng mới", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Tên khách hàng *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Số điện thoại *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Địa chỉ") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    listOf("hot" to "🔥 Hot", "interested" to "⭐ Quan tâm", "bought" to "✅ Đã mua", "dropped" to "❌ Bong").forEach { (k, lbl) ->
                        FilterChip(selected = status == k, onClick = { status = k }, label = { Text(lbl, fontSize = 11.5.sp) })
                    }
                }
                if (sellingVehicles.isNotEmpty()) {
                    Text("Xe đang bán khách quan tâm:", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        sellingVehicles.forEach { v ->
                            FilterChip(
                                selected = selectedVehicleId == v.id,
                                onClick = { selectedVehicleId = if (selectedVehicleId == v.id) "" else v.id },
                                label = { Text(v.name, fontSize = 11.5.sp) }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Thêm nội dung trao đổi mới") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Hủy") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (name.trim().isEmpty() || phone.trim().isEmpty()) {
                                onToast("Vui lòng nhập tên và số điện thoại khách")
                                return@Button
                            }
                            val vMatch = sellingVehicles.firstOrNull { it.id == selectedVehicleId }
                            val baseNotes = existing?.notes ?: emptyList()
                            val nextNotes = if (noteText.trim().isNotBlank()) {
                                baseNotes + CustomerNoteEntry(
                                    id = Formatters.newId("note"),
                                    time = Formatters.todayDDMMYYYY(),
                                    text = noteText.trim()
                                )
                            } else {
                                baseNotes
                            }
                            onSave(
                                (existing ?: CustomerRecord(id = Formatters.newId("cust"), callDate = Formatters.todayDDMMYYYY())).copy(
                                    name = name.trim(),
                                    phone = phone.trim(),
                                    address = address.trim(),
                                    status = status,
                                    interestedVehicleId = vMatch?.id ?: existing?.interestedVehicleId.orEmpty(),
                                    interestedVehicleName = vMatch?.name ?: existing?.interestedVehicleName.orEmpty(),
                                    notes = nextNotes,
                                    note = nextNotes.lastOrNull()?.text ?: existing?.note.orEmpty()
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = primaryColor)
                    ) { Text("Lưu") }
                }
            }
        }
    }
}

@Composable
private fun KpiMiniCard(
    label: String,
    value: String,
    sub: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Card(shape = RoundedCornerShape(12.dp), modifier = modifier) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = valueColor)
    }
}
