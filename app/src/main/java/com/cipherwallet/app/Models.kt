package com.cipherwallet.app

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class VaultField(
    val label: String,
    val value: String,
    val type: String
)

data class VaultItem(
    val id: String,
    val type: String,
    val category: String,
    val title: String,
    val network: String = "",
    val number: String = "",
    val holder: String = "",
    val expiry: String = "",
    val cvv: String = "",
    val pin: String = "",
    val bank: String = "",
    val phone: String = "",
    val theme: String = "matte",
    val billDay: String = "",
    val dueDay: String = "",
    val amount: Double = 0.0,
    val urgency: String = "",
    val progress: Int = 0,
    val windowLabel: String = "",
    val paid: Boolean = false,
    val lost: Boolean = false,
    val primary: Boolean = false,
    val notes: String = "",
    val address: String = "",
    val fields: List<VaultField> = emptyList(),
    val createdAt: Long = System.currentTimeMillis()
) {
    val isCard: Boolean get() = type == "card"
    val last4: String get() = number.filter { it.isDigit() }.takeLast(4).padStart(4, '0')

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("id", id)
        o.put("type", type)
        o.put("category", category)
        o.put("title", title)
        o.put("network", network)
        o.put("number", number)
        o.put("holder", holder)
        o.put("expiry", expiry)
        o.put("cvv", cvv)
        o.put("pin", pin)
        o.put("bank", bank)
        o.put("phone", phone)
        o.put("theme", theme)
        o.put("billDay", billDay)
        o.put("dueDay", dueDay)
        o.put("amount", amount)
        o.put("urgency", urgency)
        o.put("progress", progress)
        o.put("windowLabel", windowLabel)
        o.put("paid", paid)
        o.put("lost", lost)
        o.put("primary", primary)
        o.put("notes", notes)
        o.put("address", address)
        o.put("createdAt", createdAt)
        val arr = JSONArray()
        fields.forEach { f ->
            arr.put(JSONObject().put("label", f.label).put("value", f.value).put("type", f.type))
        }
        o.put("fields", arr)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): VaultItem {
            val fields = mutableListOf<VaultField>()
            val arr = o.optJSONArray("fields")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val f = arr.optJSONObject(i) ?: continue
                    fields.add(
                        VaultField(
                            label = f.optString("label", "Field"),
                            value = f.optString("value", ""),
                            type = f.optString("type", "TEXT")
                        )
                    )
                }
            }
            return VaultItem(
                id = o.optString("id", UUID.randomUUID().toString()),
                type = o.optString("type", "card"),
                category = o.optString("category", "CARD"),
                title = o.optString("title", "Untitled"),
                network = o.optString("network", ""),
                number = o.optString("number", ""),
                holder = o.optString("holder", ""),
                expiry = o.optString("expiry", ""),
                cvv = o.optString("cvv", ""),
                pin = o.optString("pin", ""),
                bank = o.optString("bank", ""),
                phone = o.optString("phone", ""),
                theme = o.optString("theme", "matte"),
                billDay = o.optString("billDay", ""),
                dueDay = o.optString("dueDay", ""),
                amount = o.optDouble("amount", 0.0),
                urgency = o.optString("urgency", ""),
                progress = o.optInt("progress", 0),
                windowLabel = o.optString("windowLabel", ""),
                paid = o.optBoolean("paid", false),
                lost = o.optBoolean("lost", false),
                primary = o.optBoolean("primary", false),
                notes = o.optString("notes", ""),
                address = o.optString("address", ""),
                fields = fields,
                createdAt = o.optLong("createdAt", System.currentTimeMillis())
            )
        }
    }
}

