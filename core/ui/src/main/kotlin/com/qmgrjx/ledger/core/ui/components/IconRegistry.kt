package com.qmgrjx.ledger.core.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Apartment
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CardGiftcard
import androidx.compose.material.icons.rounded.CardMembership
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Commute
import androidx.compose.material.icons.rounded.Contactless
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.DirectionsSubway
import androidx.compose.material.icons.rounded.Fastfood
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.LocalTaxi
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.RequestQuote
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.Work
import androidx.compose.ui.graphics.vector.ImageVector

object IconRegistry {
    fun resolve(key: String?): ImageVector = when (key) {
        "restaurant" -> Icons.Rounded.Restaurant
        "coffee" -> Icons.Rounded.Coffee
        "fastfood" -> Icons.Rounded.Fastfood
        "celebration" -> Icons.Rounded.Celebration
        "commute" -> Icons.Rounded.Commute
        "subway" -> Icons.Rounded.DirectionsSubway
        "taxi" -> Icons.Rounded.LocalTaxi
        "gas" -> Icons.Rounded.LocalGasStation
        "flight" -> Icons.Rounded.Flight
        "shopping_bag" -> Icons.Rounded.ShoppingBag
        "shopping_cart" -> Icons.Rounded.ShoppingCart
        "checkroom" -> Icons.Rounded.Checkroom
        "devices" -> Icons.Rounded.Devices
        "spa" -> Icons.Rounded.Spa
        "home" -> Icons.Rounded.Home
        "bolt" -> Icons.Rounded.Bolt
        "wifi" -> Icons.Rounded.Wifi
        "build" -> Icons.Rounded.Build
        "sports_esports" -> Icons.Rounded.SportsEsports
        "movie" -> Icons.Rounded.Movie
        "fitness" -> Icons.Rounded.FitnessCenter
        "medical" -> Icons.Rounded.LocalHospital
        "medication" -> Icons.Rounded.Medication
        "health" -> Icons.Rounded.HealthAndSafety
        "school" -> Icons.Rounded.School
        "menu_book" -> Icons.AutoMirrored.Rounded.MenuBook
        "subscriptions" -> Icons.Rounded.Subscriptions
        "gift" -> Icons.Rounded.CardGiftcard
        "favorite" -> Icons.Rounded.Favorite
        "volunteer" -> Icons.Rounded.VolunteerActivism
        "payments" -> Icons.Rounded.Payments
        "work" -> Icons.Rounded.Work
        "trending_up" -> Icons.AutoMirrored.Rounded.TrendingUp
        "savings" -> Icons.Rounded.Savings
        "undo" -> Icons.AutoMirrored.Rounded.Undo
        "bank" -> Icons.Rounded.AccountBalance
        "credit_card" -> Icons.Rounded.CreditCard
        "credit_pay" -> Icons.Rounded.Contactless
        "loan" -> Icons.Rounded.RequestQuote
        "mortgage" -> Icons.Rounded.Apartment
        "prepaid" -> Icons.Rounded.CardMembership
        "provident_fund" -> Icons.Rounded.Savings
        "social_security" -> Icons.Rounded.HealthAndSafety
        "valuable" -> Icons.Rounded.Devices
        "chat_wallet" -> Icons.AutoMirrored.Rounded.Chat
        "pay_wallet" -> Icons.Rounded.AccountBalanceWallet
        "cash", "wallet" -> Icons.Rounded.AccountBalanceWallet
        "book" -> Icons.AutoMirrored.Rounded.MenuBook
        "transfer" -> Icons.Rounded.SwapHoriz
        else -> Icons.Rounded.MoreHoriz
    }
}
