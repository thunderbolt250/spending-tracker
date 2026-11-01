package com.emmy.spendingtracker.sms

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat

/** Works out which SIM slot an SMS arrived on. Slot 0 = SIM 1, slot 1 = SIM 2. */
object SimResolver {

    data class Sim(val slot: Int, val label: String)

    /** Intent extras that carry the subscription ID of an incoming SMS. */
    private val SUB_ID_EXTRAS = listOf(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, "subscription")

    fun hasPhonePermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

    /** Subscription ID from an SMS_RECEIVED intent, or -1 if it isn't there. */
    fun subIdFromIntent(intent: Intent): Int {
        val extras = intent.extras ?: return SubscriptionManager.INVALID_SUBSCRIPTION_ID
        for (key in SUB_ID_EXTRAS) {
            // Some devices store it as a Long, so read it untyped
            @Suppress("DEPRECATION")
            val id = (extras.get(key) as? Number)?.toInt() ?: continue
            if (id >= 0) return id
        }
        return SubscriptionManager.INVALID_SUBSCRIPTION_ID
    }

    /** SIM slot for [subId], or null when it's missing/-1, the SIM isn't active, or phone access is denied. */
    fun slotFor(context: Context, subId: Int): Int? {
        if (subId < 0 || !hasPhonePermission(context)) return null
        return try {
            context.getSystemService(SubscriptionManager::class.java)
                ?.getActiveSubscriptionInfo(subId)?.simSlotIndex?.takeIf { it >= 0 }
        } catch (_: SecurityException) {
            null
        }
    }

    /** Caches [slotFor] for the length of one inbox scan. */
    fun cachedSlots(context: Context): (Int) -> Int? {
        val cache = HashMap<Int, Int?>()
        return { subId -> cache.getOrPut(subId) { slotFor(context, subId) } }
    }

    /** Active SIMs labelled like "SIM 1 – MTN"; empty when phone access is denied. */
    fun activeSims(context: Context): List<Sim> {
        if (!hasPhonePermission(context)) return emptyList()
        return try {
            context.getSystemService(SubscriptionManager::class.java)?.activeSubscriptionInfoList.orEmpty()
                .filter { it.simSlotIndex >= 0 }
                .map { info ->
                    val carrier = (info.carrierName ?: info.displayName)?.toString()?.trim().orEmpty()
                    Sim(info.simSlotIndex, slotName(info.simSlotIndex) + if (carrier.isNotEmpty()) " – $carrier" else "")
                }
                .sortedBy { it.slot }
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    fun slotName(slot: Int) = "SIM ${slot + 1}"
}
