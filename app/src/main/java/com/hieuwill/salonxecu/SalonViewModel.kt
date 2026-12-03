package com.hieuwill.salonxecu

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.UUID

data class SalonUiState(
    val activeTab: String = "inventory",
    val isDarkTheme: Boolean = false,
    val accentPalette: AccentPalette = AccentPalette.VIOLET,
    val salonInfo: SalonInfo = SalonInfo(),
    val cloudAuth: CloudAuthState = CloudAuthState(),
    val vehicles: List<VehicleItem> = emptyList(),
    val opExpenses: List<OpExpenseItem> = emptyList(),
    val opCategories: List<String> = listOf(
        "Mặt bằng", "Nhân sự", "Marketing", "Điện nước", "Giấy tờ & Pháp lý", "Bảo trì & Vệ sinh", "Khác"
    ),
    val customers: List<CustomerItem> = emptyList(),
    val selectedMonth: String = YearMonth.now().toString(),
    val allMonths: Boolean = false,
    val searchQuery: String = "",
    val statusFilter: String = "all",
    val opMonthFilter: String = "all",
    val opCategoryFilter: String = "all",
    val custSearch: String = "",
    val custStatusFilter: String = "all",
    val custVehicleFilterId: String = "",
    val reportPeriodType: String = "month",
    val reportPeriodValue: String = YearMonth.now().toString(),
    val isSyncing: Boolean = false,
    val toastMessage: String? = null
)

class SalonViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("salon_xe_cu_prefs_v2355", Context.MODE_PRIVATE)
    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<SalonUiState> = _uiState.asStateFlow()

    private fun loadInitialState(): SalonUiState {
        val rawJson = prefs.getString("app_state_json", null) ?: return SalonUiState()
        return runCatching { parseStateJson(rawJson) }.getOrElse { SalonUiState() }
    }

    private fun saveLocal() {
        val jsonStr = serializeStateJson(_uiState.value)
        prefs.edit().putString("app_state_json", jsonStr).apply()
    }

    fun showToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
    }

    fun consumeToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun selectTab(tab: String) {
        _uiState.update { it.copy(activeTab = tab) }
        saveLocal()
    }

    fun toggleTheme() {
        _uiState.update { it.copy(isDarkTheme = !it.isDarkTheme) }
        saveLocal()
    }

    fun setAccentPalette(palette: AccentPalette) {
        _uiState.update { it.copy(accentPalette = palette) }
        saveLocal()
    }

    fun updateMonth(monthKey: String, allMonths: Boolean = false) {
        _uiState.update { it.copy(selectedMonth = monthKey, allMonths = allMonths) }
        saveLocal()
    }

    fun stepMonth(delta: Int) {
        val cur = YearMonth.parse(_uiState.value.selectedMonth)
        _uiState.update { it.copy(selectedMonth = cur.plusMonths(delta.toLong()).toString(), allMonths = false) }
        saveLocal()
    }

    fun updateSearchQuery(q: String) {
        _uiState.update { it.copy(searchQuery = q) }
    }

    fun updateStatusFilter(filter: String) {
        _uiState.update { it.copy(statusFilter = filter) }
    }

    fun upsertVehicle(vehicle: VehicleItem) {
        _uiState.update { state ->
            val exists = state.vehicles.any { it.id == vehicle.id }
            val nextList = if (exists) {
                state.vehicles.map { if (it.id == vehicle.id) vehicle else it }
            } else {
                listOf(vehicle) + state.vehicles
            }
            state.copy(vehicles = nextList)
        }
        saveLocal()
        showToast("Đã lưu thông tin xe ${vehicle.name}")
    }

    fun deleteVehicle(vehicleId: String) {
        _uiState.update { state ->
            state.copy(vehicles = state.vehicles.filterNot { it.id == vehicleId })
        }
        saveLocal()
        showToast("Đã xóa xe khỏi kho")
    }

    fun addCarExpense(vehicleId: String, item: CarExpenseItem) {
        _uiState.update { state ->
            state.copy(vehicles = state.vehicles.map { v ->
                if (v.id == vehicleId) v.copy(expenses = v.expenses + item) else v
            })
        }
        saveLocal()
        showToast("Đã thêm chi phí xe")
    }

    fun addBuyerPayment(vehicleId: String, payment: BuyerPaymentItem) {
        _uiState.update { state ->
            state.copy(vehicles = state.vehicles.map { v ->
                if (v.id == vehicleId) v.copy(payments = v.payments + payment) else v
            })
        }
        saveLocal()
        showToast("Đã ghi nhận thanh toán")
    }

    fun upsertOpExpense(exp: OpExpenseItem) {
        _uiState.update { state ->
            val exists = state.opExpenses.any { it.id == exp.id }
            val next = if (exists) state.opExpenses.map { if (it.id == exp.id) exp else it }
            else listOf(exp) + state.opExpenses
            state.copy(opExpenses = next)
        }
        saveLocal()
        showToast("Đã lưu khoản chi vận hành")
    }

    fun deleteOpExpense(expId: String) {
        _uiState.update { state ->
            state.copy(opExpenses = state.opExpenses.filterNot { it.id == expId })
        }
        saveLocal()
        showToast("Đã xóa khoản chi")
    }

    fun addOpCategory(cat: String) {
        val clean = cat.trim()
        if (clean.isEmpty()) return
        _uiState.update { state ->
            if (state.opCategories.any { it.equals(clean, ignoreCase = true) }) state
            else state.copy(opCategories = state.opCategories + clean)
        }
        saveLocal()
    }

    fun upsertCustomer(customer: CustomerItem) {
        _uiState.update { state ->
            val exists = state.customers.any { it.id == customer.id }
            val next = if (exists) state.customers.map { if (it.id == customer.id) customer else it }
            else listOf(customer) + state.customers
            state.copy(customers = next)
        }
        saveLocal()
        showToast("Đã lưu khách hàng ${customer.name}")
    }

    fun deleteCustomer(custId: String) {
        _uiState.update { state ->
            state.copy(customers = state.customers.filterNot { it.id == custId })
        }
        saveLocal()
        showToast("Đã xóa khách hàng")
    }

    fun updateSalonInfo(info: SalonInfo) {
        _uiState.update { it.copy(salonInfo = info) }
        saveLocal()
        showToast("Đã lưu thông tin salon")
    }

    fun updateSupabaseConfig(url: String, anonKey: String) {
        _uiState.update {
            it.copy(cloudAuth = it.cloudAuth.copy(supabaseUrl = url.trim(), supabaseAnonKey = anonKey.trim()))
        }
        saveLocal()
        showToast("Đã lưu cấu hình máy chủ Supabase")
    }

    fun signInSupabase(email: String, password: String) {
        viewModelScope.launch {
            val auth = _uiState.value.cloudAuth
            if (auth.supabaseUrl.isBlank() || auth.supabaseAnonKey.isBlank()) {
                showToast("Vui lòng nhập Supabase Project URL và Anon Key")
                return@launch
            }
            _uiState.update { it.copy(isSyncing = true) }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val endpoint = URL("${auth.supabaseUrl.trimEnd('/')}/auth/v1/token?grant_type=password")
                    val conn = (endpoint.openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        setRequestProperty("apikey", auth.supabaseAnonKey)
                        setRequestProperty("Content-Type", "application/json")
                        doOutput = true
                        outputStream.write(
                            JSONObject().put("email", email.trim()).put("password", password).toString().toByteArray()
                        )
                    }
                    val code = conn.responseCode
                    val body = BufferedReader(InputStreamReader(if (code in 200..299) conn.inputStream else conn.errorStream)).readText()
                    if (code !in 200..299) error(body)
                    val json = JSONObject(body)
                    val userObj = json.optJSONObject("user")
                    CloudAuthState(
                        supabaseUrl = auth.supabaseUrl,
                        supabaseAnonKey = auth.supabaseAnonKey,
                        userId = userObj?.optString("id"),
                        userEmail = userObj?.optString("email") ?: email.trim(),
                        accessToken = json.optString("access_token"),
                        refreshToken = json.optString("refresh_token"),
                        tokenExpiresAt = System.currentTimeMillis() + (json.optLong("expires_in", 3600) * 1000L),
                        syncStatus = "online",
                        lastError = ""
                    )
                }
            }
            _uiState.update { state ->
                result.fold(
                    onSuccess = { newAuth -> state.copy(cloudAuth = newAuth, isSyncing = false, toastMessage = "Đăng nhập thành công") },
                    onFailure = { err -> state.copy(isSyncing = false, cloudAuth = state.cloudAuth.copy(syncStatus = "error", lastError = err.message ?: ""), toastMessage = "Đăng nhập thất bại") }
                )
            }
            saveLocal()
        }
    }

    fun signOutSupabase() {
        _uiState.update { state ->
            state.copy(
                cloudAuth = state.cloudAuth.copy(
                    userId = null,
                    userEmail = null,
                    accessToken = "",
                    refreshToken = "",
                    syncStatus = "offline"
                )
            )
        }
        saveLocal()
        showToast("Đã đăng xuất")
    }

    fun exportCsvString(): String {
        val sb = StringBuilder()
        sb.appendLine("Ten xe,Phien ban,Nam SX,Bien so,Mau sac,Ngay nhap,Gia mua,Chi phi,Trang thai,Ngay ban,Gia ban,Lai cua minh")
        _uiState.value.vehicles.forEach { v ->
            val st = computeVehicleSettlement(v)
            sb.appendLine(
                listOf(
                    v.name, v.variant, v.year, v.plate, v.color, v.importDate,
                    st.totalCapital.toLong(), st.totalExp.toLong(),
                    if (v.status == "sold") "Da ban" else "Dang ban",
                    v.sellDate, st.sellPrice.toLong(), st.myProfit.toLong()
                ).joinToString(",") { ""${it.toString().replace(""", """")}"" }
            )
        }
        return sb.toString()
    }

    fun importCsvFromUri(uri: Uri) {
        viewModelScope.launch {
            val importedCount = withContext(Dispatchers.IO) {
                val input = getApplication<Application>().contentResolver.openInputStream(uri) ?: return@withContext 0
                val lines = BufferedReader(InputStreamReader(input)).readLines()
                if (lines.size < 2) return@withContext 0
                val list = mutableListOf<VehicleItem>()
                for (i in 1 until lines.size) {
                    val cols = lines[i].split(",").map { it.trim().trim('"') }
                    if (cols.isEmpty() || cols[0].isBlank()) continue
                    list.add(
                        VehicleItem(
                            id = "car_${UUID.randomUUID()}",
                            name = cols.getOrElse(0) { "Xe nhập" },
                            variant = cols.getOrElse(1) { "" },
                            year = cols.getOrElse(2) { "" },
                            plate = cols.getOrElse(3) { "" }.uppercase(),
                            color = cols.getOrElse(4) { "" },
                            importDate = cols.getOrElse(5) { LocalDate.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) },
                            buyPrice = parseMoneyInput(cols.getOrElse(6) { "0" })
                        )
                    )
                }
                _uiState.update { it.copy(vehicles = list + it.vehicles) }
                saveLocal()
                list.size
            }
            showToast("Đã nhập $importedCount xe từ tệp")
        }
    }

    private fun serializeStateJson(state: SalonUiState): String {
        return JSONObject().apply {
            put("theme", if (state.isDarkTheme) "dark" else "light")
            put("accentColor", state.accentPalette.key)
            put("salon", JSONObject().apply {
                put("name", state.salonInfo.name)
                put("phone", state.salonInfo.phone)
                put("address", state.salonInfo.address)
                put("logo", state.salonInfo.logo)
            })
            put("vehicles", JSONArray(state.vehicles.map { v ->
                JSONObject().apply {
                    put("id", v.id)
                    put("name", v.name)
                    put("variant", v.variant)
                    put("year", v.year)
                    put("plate", v.plate)
                    put("color", v.color)
                    put("vin", v.vin)
                    put("engineNo", v.engineNo)
                    put("importDate", v.importDate)
                    put("buyPrice", v.buyPrice)
                    put("isJv", v.isJv)
                    put("note", v.note)
                    put("sellerName", v.sellerName)
                    put("sellerPhone", v.sellerPhone)
                    put("status", v.status)
                    put("sellDate", v.sellDate)
                    put("sellPrice", v.sellPrice)
                    put("buyerName", v.buyerName)
                    put("buyerPhone", v.buyerPhone)
                    put("buyerNote", v.buyerNote)
                    put("handedOver", v.handedOver)
                    put("expenses", JSONArray(v.expenses.map { e ->
                        JSONObject().put("id", e.id).put("title", e.title).put("amount", e.amount).put("date", e.date).put("paidBy", e.paidBy)
                    }))
                    put("payments", JSONArray(v.payments.map { p ->
                        JSONObject().put("id", p.id).put("amount", p.amount).put("date", p.date).put("content", p.content)
                    }))
                }
            }))
            put("opExpenses", JSONArray(state.opExpenses.map { e ->
                JSONObject().put("id", e.id).put("date", e.date).put("category", e.category).put("amount", e.amount).put("note", e.note)
            }))
            put("customers", JSONArray(state.customers.map { c ->
                JSONObject().put("id", c.id).put("name", c.name).put("phone", c.phone).put("address", c.address)
                    .put("status", c.status).put("callDate", c.callDate).put("reminderAt", c.reminderAt)
                    .put("interestedVehicleId", c.interestedVehicleId)
            }))
        }.toString()
    }

    private fun parseStateJson(raw: String): SalonUiState {
        val root = JSONObject(raw)
        val salonObj = root.optJSONObject("salon")
        val vehiclesArr = root.optJSONArray("vehicles") ?: JSONArray()
        val vehicles = (0 until vehiclesArr.length()).map { idx ->
            val o = vehiclesArr.getJSONObject(idx)
            val expArr = o.optJSONArray("expenses") ?: JSONArray()
            val exps = (0 until expArr.length()).map { ei ->
                val eo = expArr.getJSONObject(ei)
                CarExpenseItem(
                    id = eo.optString("id", UUID.randomUUID().toString()),
                    title = eo.optString("title", ""),
                    amount = eo.optDouble("amount", 0.0),
                    date = eo.optString("date", ""),
                    paidBy = eo.optString("paidBy", "me")
                )
            }
            val payArr = o.optJSONArray("payments") ?: JSONArray()
            val pays = (0 until payArr.length()).map { pi ->
                val po = payArr.getJSONObject(pi)
                BuyerPaymentItem(
                    id = po.optString("id", UUID.randomUUID().toString()),
                    amount = po.optDouble("amount", 0.0),
                    date = po.optString("date", ""),
                    content = po.optString("content", "")
                )
            }
            VehicleItem(
                id = o.optString("id", UUID.randomUUID().toString()),
                name = o.optString("name", ""),
                variant = o.optString("variant", ""),
                year = o.optString("year", ""),
                plate = o.optString("plate", ""),
                color = o.optString("color", ""),
                vin = o.optString("vin", ""),
                engineNo = o.optString("engineNo", ""),
                importDate = o.optString("importDate", ""),
                buyPrice = o.optDouble("buyPrice", 0.0),
                isJv = o.optBoolean("isJv", false),
                note = o.optString("note", ""),
                sellerName = o.optString("sellerName", ""),
                sellerPhone = o.optString("sellerPhone", ""),
                expenses = exps,
                payments = pays,
                status = o.optString("status", "selling"),
                sellDate = o.optString("sellDate", ""),
                sellPrice = o.optDouble("sellPrice", 0.0),
                buyerName = o.optString("buyerName", ""),
                buyerPhone = o.optString("buyerPhone", ""),
                buyerNote = o.optString("buyerNote", ""),
                handedOver = o.optBoolean("handedOver", false)
            )
        }
        return SalonUiState(
            isDarkTheme = root.optString("theme") == "dark",
            accentPalette = AccentPalette.fromKey(root.optString("accentColor")),
            salonInfo = SalonInfo(
                name = salonObj?.optString("name", "Salon Xe Cũ") ?: "Salon Xe Cũ",
                phone = salonObj?.optString("phone", "") ?: "",
                address = salonObj?.optString("address", "") ?: "",
                logo = salonObj?.optString("logo", "") ?: ""
            ),
            vehicles = vehicles
        )
    }
}
