package com.hieuwill.salonxecu.data

import com.google.gson.annotations.SerializedName

data class VehicleExpense(
    val id: String = "",
    val date: String = "",
    val category: String = "",
    val amount: Long = 0L,
    val note: String = "",
    val paidBy: String = "mine"
)

data class VehiclePayment(
    val id: String = "",
    val date: String = "",
    val amount: Long = 0L,
    val note: String = ""
)

data class JointVentureInfo(
    val enabled: Boolean = false,
    val partnerName: String = "",
    val myCapital: Long = 0L,
    val partnerCapital: Long = 0L,
    val profitMode: String = "capital",
    val myProfitPct: Double = 50.0
)

data class VehicleRecord(
    val id: String = "",
    val name: String = "",
    val variant: String = "",
    val year: Int = 0,
    val plate: String = "",
    val color: String = "",
    val vin: String = "",
    val engineNo: String = "",
    val importDate: String = "",
    val buyPrice: Long = 0L,
    val status: String = "selling",
    val sellDate: String = "",
    val sellPrice: Long = 0L,
    val buyerName: String = "",
    val buyerPhone: String = "",
    val buyerNote: String = "",
    val handedOver: Boolean = false,
    val sellerName: String = "",
    val sellerPhone: String = "",
    val note: String = "",
    val jv: JointVentureInfo = JointVentureInfo(),
    val expenses: List<VehicleExpense> = emptyList(),
    val payments: List<VehiclePayment> = emptyList(),
    val photos: List<String> = emptyList(),
    val sellerIdPhotos: List<String> = emptyList(),
    val buyerIdPhotos: List<String> = emptyList()
)

data class OpExpenseRecord(
    val id: String = "",
    val date: String = "",
    val category: String = "Khác",
    val amount: Long = 0L,
    val note: String = "",
    val photos: List<String> = emptyList()
)

data class CustomerNoteEntry(
    val id: String = "",
    val time: String = "",
    val text: String = ""
)

data class CustomerRecord(
    val id: String = "",
    val callDate: String = "",
    val status: String = "interested",
    val name: String = "",
    val phone: String = "",
    val address: String = "",
    val note: String = "",
    val notes: List<CustomerNoteEntry> = emptyList(),
    val interestedVehicleId: String = "",
    val interestedVehicleName: String = "",
    val reminderAt: String = "",
    val reminderNotified: Boolean = false
)

data class SalonProfile(
    val name: String = "Salon Xe Cũ",
    val phone: String = "",
    val address: String = "",
    val logo: String = ""
)

data class DisplayPreference(
    val autoFullscreenOnOpen: Boolean = true,
    val autoExternalAlign: Boolean = true,
    val layoutOverride: String = "auto"
)

data class CloudAuthState(
    val supabaseUrl: String = "https://dlskrrzpuugwdwlgczgv.supabase.co",
    val supabaseAnonKey: String = "sb_publishable_JyQU6Ia6Z9V0o6IX-OIhPg_aqdBISb8",
    val userEmail: String? = null,
    val userId: String? = null,
    val accessToken: String = "",
    val refreshToken: String = "",
    val tokenExpiresAt: Long = 0L,
    val lastSyncAt: String = "",
    val syncStatus: String = "offline",
    val lastError: String = ""
)

data class SalonAppState(
    val updatedAt: String = "",
    val theme: String = "light",
    val accentColor: String = "violet",
    val opCategories: List<String> = listOf(
        "Mặt bằng",
        "Nhân sự",
        "Điện nước & mạng",
        "Marketing & quảng cáo",
        "Giấy tờ & pháp lý",
        "Khác"
    ),
    val displayPref: DisplayPreference = DisplayPreference(),
    val salon: SalonProfile = SalonProfile(),
    val cloudAuth: CloudAuthState = CloudAuthState(),
    val vehicles: List<VehicleRecord> = emptyList(),
    val opExpenses: List<OpExpenseRecord> = emptyList(),
    val customers: List<CustomerRecord> = emptyList(),
    @SerializedName("ui") val uiFilter: UiFilterState = UiFilterState()
)

data class UiFilterState(
    val activeTab: String = "inventory",
    val selectedMonth: String = "",
    val allMonths: Boolean = false,
    val searchQuery: String = "",
    val statusFilter: String = "all",
    val opMonth: String = "",
    val opCategory: String = "all",
    val reportType: String = "month",
    val reportValue: String = "",
    val custSearch: String = "",
    val custStatusFilter: String = "all",
    val custVehicleFilterId: String = ""
)

data class VehicleSettlement(
    val isSold: Boolean,
    val buyPrice: Long,
    val totalExp: Long,
    val myExp: Long,
    val partnerExp: Long,
    val sellPrice: Long,
    val netProfit: Long,
    val myCapital: Long,
    val partnerCapital: Long,
    val myCapitalPct: Double,
    val partnerCapitalPct: Double,
    val myProfitPct: Double,
    val myProfit: Long,
    val partnerProfit: Long,
    val myTotalReturn: Long,
    val partnerTotalReturn: Long
)

object SalonCalculator {
    fun totalExpenses(v: VehicleRecord): Long = v.expenses.sumOf { it.amount }
    fun totalPayments(v: VehicleRecord): Long = v.payments.sumOf { it.amount }

    fun partyExpenses(v: VehicleRecord): Pair<Long, Long> {
        var myExp = 0L
        var partnerExp = 0L
        val totalCap = (v.jv.myCapital + v.jv.partnerCapital).coerceAtLeast(0L)
        val fallbackRatio = if (totalCap > 0L) v.jv.myCapital.toDouble() / totalCap.toDouble() else 0.5
        v.expenses.forEach { exp ->
            val amt = exp.amount.coerceAtLeast(0L)
            if (!v.jv.enabled) {
                myExp += amt
            } else if (exp.paidBy == "partner") {
                partnerExp += amt
            } else if (exp.paidBy == "split") {
                val share = Math.round(amt * fallbackRatio)
                myExp += share
                partnerExp += (amt - share)
            } else {
                myExp += amt
            }
        }
        return myExp to partnerExp
    }

    fun settle(v: VehicleRecord): VehicleSettlement {
        val buy = v.buyPrice.coerceAtLeast(0L)
        val totExp = totalExpenses(v)
        val (myExp, partnerExp) = partyExpenses(v)
        val isSold = v.status == "sold" || v.sellPrice > 0L
        val sell = v.sellPrice.coerceAtLeast(0L)
        val netProfit = if (isSold) sell - buy - totExp else 0L

        if (!v.jv.enabled) {
            return VehicleSettlement(
                isSold = isSold,
                buyPrice = buy,
                totalExp = totExp,
                myExp = myExp,
                partnerExp = 0L,
                sellPrice = sell,
                netProfit = netProfit,
                myCapital = buy,
                partnerCapital = 0L,
                myCapitalPct = 100.0,
                partnerCapitalPct = 0.0,
                myProfitPct = 100.0,
                myProfit = netProfit,
                partnerProfit = 0L,
                myTotalReturn = if (isSold) buy + myExp + netProfit else buy + myExp,
                partnerTotalReturn = 0L
            )
        }

        val myCap = v.jv.myCapital.coerceAtLeast(0L)
        val partnerCap = v.jv.partnerCapital.coerceAtLeast(0L)
        val totalCap = myCap + partnerCap
        val myCapPct = if (totalCap > 0L) (myCap.toDouble() * 100.0) / totalCap.toDouble() else 50.0
        val partnerCapPct = if (totalCap > 0L) (100.0 - myCapPct) else 50.0
        val profitPct = if (v.jv.profitMode == "custom") {
            v.jv.myProfitPct.coerceIn(0.0, 100.0)
        } else {
            myCapPct
        }

        val myProfit = if (isSold) Math.round(netProfit * (profitPct / 100.0)) else 0L
        val partnerProfit = if (isSold) (netProfit - myProfit) else 0L
        val myReturn = if (isSold) myCap + myExp + myProfit else myCap + myExp
        val partnerReturn = if (isSold) partnerCap + partnerExp + partnerProfit else partnerCap + partnerExp

        return VehicleSettlement(
            isSold = isSold,
            buyPrice = buy,
            totalExp = totExp,
            myExp = myExp,
            partnerExp = partnerExp,
            sellPrice = sell,
            netProfit = netProfit,
            myCapital = myCap,
            partnerCapital = partnerCap,
            myCapitalPct = myCapPct,
            partnerCapitalPct = partnerCapPct,
            myProfitPct = profitPct,
            myProfit = myProfit,
            partnerProfit = partnerProfit,
            myTotalReturn = myReturn,
            partnerTotalReturn = partnerReturn
        )
    }
}
