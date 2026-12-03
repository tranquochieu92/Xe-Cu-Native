package com.salonxecu.app.model

import java.util.UUID

data class VehicleExpense(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val amount: Double,
    val date: String,
    val payer: String = "mine", // mine | partner | split
    val note: String = ""
)

data class Vehicle(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val year: String = "",
    val plate: String = "",
    val color: String = "",
    val odo: String = "",
    val buyDate: String = "",
    val buyPrice: Double = 0.0,
    val expectedPrice: Double = 0.0,
    val soldPrice: Double = 0.0,
    val soldDate: String = "",
    val status: String = "inventory", // inventory | deposit | sold
    val depositAmount: Double = 0.0,
    val isCoInvest: Boolean = false,
    val partnerName: String = "",
    val myCapital: Double = 0.0,
    val partnerCapital: Double = 0.0,
    val profitSplitMode: String = "capital", // capital | custom
    val myProfitPercent: Double = 50.0,
    val expenses: List<VehicleExpense> = emptyList(),
    val buyerName: String = "",
    val buyerPhone: String = "",
    val note: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

data class OpExpense(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val category: String = "Chi phí khác",
    val amount: Double,
    val date: String,
    val note: String = ""
)

data class CustomerLog(
    val id: String = UUID.randomUUID().toString(),
    val time: String,
    val content: String
)

data class Customer(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val phone: String = "",
    val status: String = "interested",
    val interestedVehicleId: String = "",
    val budget: Double = 0.0,
    val reminderAt: String = "",
    val note: String = "",
    val logs: List<CustomerLog> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class AppState(
    val salonName: String = "Salon Xe Cũ",
    val darkMode: Boolean = false,
    val palette: String = "ocean",
    val opCategories: List<String> = listOf(
        "Mặt bằng & Điện nước",
        "Lương & Hoa hồng",
        "Marketing & Đăng tin",
        "Tiếp khách & Đi lại",
        "Chi phí khác"
    ),
    val vehicles: List<Vehicle> = emptyList(),
    val opExpenses: List<OpExpense> = emptyList(),
    val customers: List<Customer> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
)
