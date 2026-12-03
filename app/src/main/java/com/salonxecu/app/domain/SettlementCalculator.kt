package com.salonxecu.app.domain

import com.salonxecu.app.model.Vehicle
import kotlin.math.round

data class VehicleSettlement(
    val totalBuy: Double,
    val totalExpenses: Double,
    val totalCost: Double,
    val myCapital: Double,
    val partnerCapital: Double,
    val myExpenses: Double,
    val partnerExpenses: Double,
    val myTotalOutlay: Double,
    val partnerTotalOutlay: Double,
    val myRatio: Double,
    val partnerRatio: Double,
    val grossRevenue: Double,
    val netProfit: Double,
    val myProfit: Double,
    val partnerProfit: Double,
    val myTotalReturn: Double,
    val partnerTotalReturn: Double
)

object SettlementCalculator {
    fun compute(v: Vehicle): VehicleSettlement {
        var myExp = 0.0
        var partnerExp = 0.0
        v.expenses.forEach { exp ->
            when (exp.payer) {
                "partner" -> partnerExp += exp.amount
                "split" -> {
                    myExp += exp.amount / 2.0
                    partnerExp += exp.amount / 2.0
                }
                else -> myExp += exp.amount
            }
        }
        val totalExp = myExp + partnerExp
        val totalBuy = v.buyPrice
        val totalCost = totalBuy + totalExp

        val myCap: Double
        val partnerCap: Double
        if (v.isCoInvest) {
            myCap = v.myCapital
            partnerCap = v.partnerCapital
        } else {
            myCap = totalBuy
            partnerCap = 0.0
        }

        val myOutlay = myCap + myExp
        val partnerOutlay = partnerCap + partnerExp

        val myRatio: Double
        val partnerRatio: Double
        if (!v.isCoInvest) {
            myRatio = 1.0
            partnerRatio = 0.0
        } else if (v.profitSplitMode == "custom") {
            val pct = v.myProfitPercent.coerceIn(0.0, 100.0) / 100.0
            myRatio = pct
            partnerRatio = 1.0 - pct
        } else {
            val sumCap = myCap + partnerCap
            if (sumCap > 0) {
                myRatio = myCap / sumCap
                partnerRatio = partnerCap / sumCap
            } else {
                myRatio = 0.5
                partnerRatio = 0.5
            }
        }

        val revenue = if (v.status == "sold") v.soldPrice else v.expectedPrice
        val netProfit = revenue - totalCost
        val myProfit = round(netProfit * myRatio)
        val partnerProfit = netProfit - myProfit

        return VehicleSettlement(
            totalBuy = totalBuy,
            totalExpenses = totalExp,
            totalCost = totalCost,
            myCapital = myCap,
            partnerCapital = partnerCap,
            myExpenses = myExp,
            partnerExpenses = partnerExp,
            myTotalOutlay = myOutlay,
            partnerTotalOutlay = partnerOutlay,
            myRatio = myRatio,
            partnerRatio = partnerRatio,
            grossRevenue = revenue,
            netProfit = netProfit,
            myProfit = myProfit,
            partnerProfit = partnerProfit,
            myTotalReturn = myOutlay + myProfit,
            partnerTotalReturn = partnerOutlay + partnerProfit
        )
    }

    fun formatMoney(amount: Double): String {
        val absVal = kotlin.math.abs(amount)
        val sign = if (amount < 0) "-" else ""
        return when {
            absVal >= 1_000_000_000 -> String.format("%s%.2f tỷ", sign, absVal / 1_000_000_000.0)
            absVal >= 1_000_000 -> String.format("%s%.1f tr", sign, absVal / 1_000_000.0)
            else -> String.format("%s%,.0f đ", sign, absVal)
        }
    }
}
