package com.hieuwill.salonxecu

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

enum class AccentPalette(val key: String, val label: String, val primaryHex: Long, val secondaryHex: Long) {
    VIOLET("violet", "Tím", 0xFF6D28D9, 0xFF4F46E5),
    RED("red", "Đỏ", 0xFFDC2626, 0xFFB91C1C),
    BLUE("blue", "Xanh dương", 0xFF2563EB, 0xFF1D4ED8),
    EMERALD("emerald", "Ngọc lục bảo", 0xFF059669, 0xFF047857),
    AMBER("amber", "Hổ phách", 0xFFD97706, 0xFFB45309),
    ROSE("rose", "Hồng", 0xFFE11D48, 0xFFBE123C);

    companion object {
        fun fromKey(key: String?): AccentPalette =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: VIOLET
    }
}

data class CarExpenseItem(
    val id: String,
    val title: String,
    val amount: Double,
    val date: String,
    val paidBy: String = "me"
)

data class BuyerPaymentItem(
    val id: String,
    val amount: Double,
    val date: String,
    val content: String = ""
)

data class JvConfig(
    val partnerName: String = "",
    val myCapital: Double = 0.0,
    val partnerCapital: Double = 0.0,
    val profitMode: String = "capital",
    val myProfitPct: Double = 50.0
)

data class VehicleItem(
    val id: String,
    val name: String,
    val variant: String = "",
    val year: String = "",
    val plate: String = "",
    val color: String = "",
    val vin: String = "",
    val engineNo: String = "",
    val importDate: String = "",
    val buyPrice: Double = 0.0,
    val isJv: Boolean = false,
    val jv: JvConfig? = null,
    val note: String = "",
    val sellerName: String = "",
    val sellerPhone: String = "",
    val photos: List<String> = emptyList(),
    val sellerIdPhotos: List<String> = emptyList(),
    val expenses: List<CarExpenseItem> = emptyList(),
    val payments: List<BuyerPaymentItem> = emptyList(),
    val buyerIdPhotos: List<String> = emptyList(),
    val status: String = "selling",
    val sellDate: String = "",
    val sellPrice: Double = 0.0,
    val buyerName: String = "",
    val buyerPhone: String = "",
    val buyerNote: String = "",
    val handedOver: Boolean = false
)

data class OpExpenseItem(
    val id: String,
    val date: String,
    val category: String,
    val amount: Double,
    val note: String = "",
    val photos: List<String> = emptyList()
)

data class CustomerNoteEntry(
    val id: String,
    val time: String,
    val content: String
)

data class CustomerItem(
    val id: String,
    val name: String,
    val phone: String = "",
    val address: String = "",
    val status: String = "interested",
    val callDate: String = "",
    val reminderAt: String = "",
    val reminderNotified: Boolean = false,
    val interestedVehicleId: String = "",
    val noteHistory: List<CustomerNoteEntry> = emptyList()
)

data class SalonInfo(
    val name: String = "Salon Xe Cũ",
    val phone: String = "",
    val address: String = "",
    val logo: String = ""
)

data class CloudAuthState(
    val supabaseUrl: String = "https://dlskrrzpuugwdwlgczgv.supabase.co",
    val supabaseAnonKey: String = "",
    val userId: String? = null,
    val userEmail: String? = null,
    val accessToken: String = "",
    val refreshToken: String = "",
    val tokenExpiresAt: Long = 0L,
    val lastSyncAt: String = "",
    val syncStatus: String = "offline",
    val lastError: String = ""
)

data class VehicleSettlement(
    val isJv: Boolean,
    val myCapital: Double,
    val partnerCapital: Double,
    val totalCapital: Double,
    val myCapitalPct: Double,
    val partnerCapitalPct: Double,
    val totalExp: Double,
    val myExp: Double,
    val partnerExp: Double,
    val sellPrice: Double,
    val netProfit: Double,
    val myProfitPct: Double,
    val myProfit: Double,
    val partnerProfit: Double,
    val myTotalReturn: Double,
    val partnerTotalReturn: Double
)

fun getVehicleExpensesTotal(v: VehicleItem): Double = v.expenses.sumOf { it.amount }

fun formatMoney(amount: Double): String {
    val rounded = amount.roundToLong()
    val sign = if (rounded < 0) "-" else ""
    val digits = kotlin.math.abs(rounded).toString()
    val sb = StringBuilder()
    for (i in digits.indices) {
        if (i > 0 && (digits.length - i) % 3 == 0) sb.append('.')
        sb.append(digits[i])
    }
    return "$sign${sb} đ"
}

fun parseMoneyInput(raw: String): Double {
    val cleaned = raw.replace(Regex("[^0-9.-]"), "")
    return cleaned.toDoubleOrNull() ?: 0.0
}

fun dateToMonthKey(dateStr: String): String {
    val trimmed = dateStr.trim()
    if (trimmed.contains("/")) {
        val parts = trimmed.split("/")
        if (parts.size == 3) {
            val m = parts[1].padStart(2, '0')
            val y = parts[2]
            if (y.length == 4) return "$y-$m"
        }
    }
    if (trimmed.length >= 7 && trimmed[4] == '-') {
        return trimmed.substring(0, 7)
    }
    return ""
}

fun computeVehicleSettlement(v: VehicleItem): VehicleSettlement {
    val buyPrice = v.buyPrice
    val totalExp = getVehicleExpensesTotal(v)
    val isSold = v.status == "sold"
    val sellPrice = if (isSold) v.sellPrice else 0.0

    if (!v.isJv) {
        val myCapital = buyPrice
        val netProfit = if (isSold) (sellPrice - myCapital - totalExp) else 0.0
        val myTotalReturn = if (isSold) (myCapital + totalExp + netProfit) else 0.0
        return VehicleSettlement(
            isJv = false,
            myCapital = myCapital,
            partnerCapital = 0.0,
            totalCapital = myCapital,
            myCapitalPct = 100.0,
            partnerCapitalPct = 0.0,
            totalExp = totalExp,
            myExp = totalExp,
            partnerExp = 0.0,
            sellPrice = sellPrice,
            netProfit = netProfit,
            myProfitPct = 100.0,
            myProfit = netProfit,
            partnerProfit = 0.0,
            myTotalReturn = myTotalReturn,
            partnerTotalReturn = 0.0
        )
    }

    val jv = v.jv ?: JvConfig()
    val myCapital = jv.myCapital
    val partnerCapital = jv.partnerCapital
    val totalCapital = myCapital + partnerCapital
    val myCapitalPct = if (totalCapital > 0.0) (myCapital / totalCapital) * 100.0 else 0.0
    val partnerCapitalPct = if (totalCapital > 0.0) (partnerCapital / totalCapital) * 100.0 else 0.0

    var myExp = 0.0
    var partnerExp = 0.0
    val fallbackRatio = if (totalCapital > 0.0) myCapital / totalCapital else 1.0
    v.expenses.forEach { exp ->
        when (exp.paidBy) {
            "partner" -> partnerExp += exp.amount
            "split" -> {
                val share = exp.amount * fallbackRatio
                myExp += share
                partnerExp += (exp.amount - share)
            }
            else -> myExp += exp.amount
        }
    }

    val netProfit = if (isSold) (sellPrice - totalCapital - totalExp) else 0.0
    val myProfitPct = if (jv.profitMode == "custom") {
        max(0.0, min(100.0, jv.myProfitPct))
    } else {
        myCapitalPct
    }

    val myProfit = if (isSold) (netProfit * (myProfitPct / 100.0)) else 0.0
    val partnerProfit = if (isSold) (netProfit - myProfit) else 0.0
    val myTotalReturn = if (isSold) (myCapital + myExp + myProfit) else 0.0
    val partnerTotalReturn = if (isSold) (partnerCapital + partnerExp + partnerProfit) else 0.0

    return VehicleSettlement(
        isJv = true,
        myCapital = myCapital,
        partnerCapital = partnerCapital,
        totalCapital = totalCapital,
        myCapitalPct = myCapitalPct,
        partnerCapitalPct = partnerCapitalPct,
        totalExp = totalExp,
        myExp = myExp,
        partnerExp = partnerExp,
        sellPrice = sellPrice,
        netProfit = netProfit,
        myProfitPct = myProfitPct,
        myProfit = myProfit,
        partnerProfit = partnerProfit,
        myTotalReturn = myTotalReturn,
        partnerTotalReturn = partnerTotalReturn
    )
}
