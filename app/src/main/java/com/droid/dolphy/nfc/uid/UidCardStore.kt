package com.droid.dolphy.nfc.uid

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

val SupportedUidSizes = setOf(4, 7, 10)


data class SavedUidCard(
    val name: String,
    val uid: String,
    val id: String = UUID.randomUUID().toString(),
) {
    init {
        require(uid.length / 2 in SupportedUidSizes && uid.length % 2 == 0) { "Unsupported UID length" }
        require(uid.all { it in "0123456789ABCDEF" }) { "UID must be uppercase hexadecimal" }
    }

    val uidSize: Int get() = uid.length / 2
}

fun String.hexToBytes(): ByteArray {
    require(length % 2 == 0) { "Hex value must contain complete bytes" }
    return ByteArray(length / 2) { index -> substring(index * 2, index * 2 + 2).toInt(16).toByte() }
}

fun ByteArray.toHex(): String = joinToString(separator = "") { byte -> "%02X".format(byte) }


class UidCardStore(context: Context) {
    private val preferences = context.getSharedPreferences("dolphy_uid_cards", Context.MODE_PRIVATE)

    fun loadCards(): List<SavedUidCard> = runCatching {
        val array = JSONArray(preferences.getString("cards", "[]"))
        buildList {
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                val uid = Base64.decode(item.getString("uid"), Base64.NO_WRAP)
                if (uid.size in SupportedUidSizes) {
                    add(
                        SavedUidCard(
                            id = item.getString("id"),
                            name = item.getString("name"),
                            uid = uid.toHex(),
                        ),
                    )
                }
            }
        }
    }.getOrDefault(emptyList())

    fun saveCards(cards: List<SavedUidCard>) {
        val array = JSONArray().apply {
            cards.forEach { card ->
                put(
                    JSONObject()
                        .put("id", card.id)
                        .put("name", card.name)
                        .put("uid", Base64.encodeToString(card.uid.hexToBytes(), Base64.NO_WRAP)),
                )
            }
        }
        check(preferences.edit().putString("cards", array.toString()).commit()) {
            "Could not save cards"
        }
    }

    fun loadDefaultCardId(): String? = preferences.getString("default_card", null)

    fun saveDefaultCardId(id: String?) {
        check(preferences.edit().putString("default_card", id).commit()) {
            "Could not save the default card"
        }
    }

    fun loadActiveCardId(): String? = preferences.getString("active_card", null)

    fun saveActiveCardId(id: String?) {
        check(preferences.edit().putString("active_card", id).commit()) {
            "Could not save the active card"
        }
    }

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        preferences.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        preferences.unregisterOnSharedPreferenceChangeListener(listener)
    }
}
