package com.salonxecu.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.salonxecu.app.data.AuthSession
import com.salonxecu.app.data.LocalRepository
import com.salonxecu.app.data.SupabaseSyncManager
import com.salonxecu.app.model.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = LocalRepository(application)
    private val syncManager = SupabaseSyncManager()
    private val gson = Gson()

    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state.asStateFlow()

    private val _session = MutableStateFlow<AuthSession?>(null)
    val session: StateFlow<AuthSession?> = _session.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        viewModelScope.launch {
            _state.value = repo.loadState()
            repo.loadSessionJson()?.let { raw ->
                runCatching { gson.fromJson(raw, AuthSession::class.java) }
                    .getOrNull()?.let { _session.value = it }
            }
        }
    }

    private fun updateState(newState: AppState) {
        val stamped = newState.copy(updatedAt = System.currentTimeMillis())
        _state.value = stamped
        viewModelScope.launch {
            repo.saveState(stamped)
            _session.value?.let { s ->
                syncManager.pushBackup(s, stamped)
            }
        }
    }

    fun upsertVehicle(vehicle: Vehicle) {
        val list = _state.value.vehicles.toMutableList()
        val idx = list.indexOfFirst { it.id == vehicle.id }
        if (idx >= 0) list[idx] = vehicle else list.add(0, vehicle)
        updateState(_state.value.copy(vehicles = list))
        _statusMessage.value = "Đã lưu thông tin xe ${vehicle.name}"
    }

    fun deleteVehicle(id: String) {
        updateState(_state.value.copy(vehicles = _state.value.vehicles.filterNot { it.id == id }))
        _statusMessage.value = "Đã xóa xe"
    }

    fun addOpExpense(expense: OpExpense) {
        updateState(_state.value.copy(opExpenses = listOf(expense) + _state.value.opExpenses))
        _statusMessage.value = "Đã thêm chi phí vận hành"
    }

    fun deleteOpExpense(id: String) {
        updateState(_state.value.copy(opExpenses = _state.value.opExpenses.filterNot { it.id == id }))
    }

    fun upsertCustomer(customer: Customer) {
        val list = _state.value.customers.toMutableList()
        val idx = list.indexOfFirst { it.id == customer.id }
        if (idx >= 0) list[idx] = customer else list.add(0, customer)
        updateState(_state.value.copy(customers = list))
        _statusMessage.value = "Đã lưu khách hàng ${customer.name}"
    }

    fun toggleDarkMode() {
        updateState(_state.value.copy(darkMode = !_state.value.darkMode))
    }

    fun updateSalonName(name: String) {
        if (name.isNotBlank()) updateState(_state.value.copy(salonName = name.trim()))
    }

    fun signInCloud(url: String, anonKey: String, email: String, pass: String) {
        syncManager.supabaseUrl = url
        syncManager.supabaseAnonKey = anonKey
        viewModelScope.launch {
            val res = syncManager.signIn(email, pass)
            res.onSuccess { auth ->
                _session.value = auth
                repo.saveSessionJson(gson.toJson(auth))
                _statusMessage.value = "Đăng nhập thành công: ${auth.email}"
                syncCloudNow()
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Đăng nhập thất bại"
            }
        }
    }

    fun syncCloudNow() {
        val s = _session.value ?: return
        viewModelScope.launch {
            val remote = syncManager.pullBackup(s).getOrNull()
            if (remote != null && remote.updatedAt > _state.value.updatedAt) {
                _state.value = remote
                repo.saveState(remote)
                _statusMessage.value = "Đã tải dữ liệu mới nhất từ Cloud"
            } else {
                syncManager.pushBackup(s, _state.value)
                _statusMessage.value = "Đã đồng bộ dữ liệu lên Cloud"
            }
        }
    }

    fun signOutCloud() {
        _session.value = null
        viewModelScope.launch {
            repo.saveSessionJson(null)
            _statusMessage.value = "Đã đăng xuất Cloud"
        }
    }

    fun clearMessage() {
        _statusMessage.value = null
    }
}
