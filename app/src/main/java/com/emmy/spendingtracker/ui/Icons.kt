package com.emmy.spendingtracker.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Work
import androidx.compose.ui.graphics.vector.ImageVector

object AppIcons {
    val all: LinkedHashMap<String, ImageVector> = linkedMapOf(
        "payments" to Icons.Filled.Payments,
        "transfer" to Icons.Filled.SwapHoriz,
        "food" to Icons.Filled.Restaurant,
        "cafe" to Icons.Filled.LocalCafe,
        "transport" to Icons.Filled.DirectionsBus,
        "airtime" to Icons.Filled.PhoneAndroid,
        "bills" to Icons.Filled.Receipt,
        "shopping" to Icons.Filled.ShoppingBag,
        "entertainment" to Icons.Filled.Tv,
        "games" to Icons.Filled.SportsEsports,
        "health" to Icons.Filled.LocalHospital,
        "education" to Icons.Filled.School,
        "home" to Icons.Filled.Home,
        "gift" to Icons.Filled.CardGiftcard,
        "salary" to Icons.Filled.Work,
        "savings" to Icons.Filled.Savings,
        "wallet" to Icons.Filled.AccountBalanceWallet,
        "bank" to Icons.Filled.AccountBalance,
        "phone" to Icons.Filled.PhoneAndroid,
        "other" to Icons.Filled.Category,
    )

    fun of(key: String?): ImageVector = all[key] ?: Icons.Filled.Category
}
