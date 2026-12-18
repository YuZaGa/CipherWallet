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
                primary = o.optBoolean("primary", false),
                notes = o.optString("notes", ""),
                address = o.optString("address", ""),
                fields = fields,
                createdAt = o.optLong("createdAt", System.currentTimeMillis())
            )
        }
    }
}

fun demoItems(): List<VaultItem> {
    val now = System.currentTimeMillis()
    return listOf(
        VaultItem(
            id = "amex",
            type = "card",
            category = "CARD",
            title = "Amex Platinum Elite",
            network = "AMEX",
            number = "378282246310005",
            holder = "ALEX STERLING",
            expiry = "09/28",
            cvv = "123",
            pin = "4582",
            bank = "Apex Global Bank",
            phone = "+1 800 555 0142",
            theme = "platinum",
            billDay = "12",
            dueDay = "05",
            amount = 450.0,
            urgency = "DUE TODAY",
            progress = 86,
            windowLabel = "DAY 5 / 7",
            primary = true,
            notes = "Emergency backup card. Primary limit $50,000. Verified for international travel.",
            address = "1234 Silver Oak Parkway, Suite 500\nSan Francisco, CA 94103",
            createdAt = now
        ),
        VaultItem(
            id = "visa",
            type = "card",
            category = "CARD",
            title = "Visa Infinite Silver",
            network = "VISA",
            number = "4491223455678842",
            holder = "ALEX STERLING",
            expiry = "09/26",
            cvv = "884",
            pin = "7710",
            bank = "Heritage Trust",
            phone = "+1 800 555 0188",
            theme = "matte",
            billDay = "18",
            dueDay = "14",
            amount = 1200.0,
            urgency = "IN 2 DAYS",
            progress = 42,
            windowLabel = "DAY 2 / 7",
            notes = "Daily spend card. Statement closes on the 18th.",
            address = "1234 Silver Oak Parkway, Suite 500\nSan Francisco, CA 94103",
            createdAt = now - 1000
        ),
        VaultItem(
            id = "mc",
            type = "card",
            category = "CARD",
            title = "Reserve Infinite Mastercard",
            network = "MASTERCARD",
            number = "5520992012349920",
            holder = "ALEX STERLING",
            expiry = "03/27",
            cvv = "789",
            pin = "2044",
            bank = "Skyline Credits",
            phone = "+1 800 555 0173",
            theme = "deep",
            notes = "Travel card. No foreign transaction fee.",
            address = "—",
            createdAt = now - 2000
        ),
        VaultItem(
            id = "note1",
            type = "record",
            category = "NOTE",
            title = "Home Safe Code",
            fields = listOf(
                VaultField("Code", "48-19-27", "SECRET"),
                VaultField("Location", "Study closet, top shelf", "TEXT")
            ),
            notes = "Rotate every 6 months. Backup key with family lawyer.",
            createdAt = now - 3000
        ),
        VaultItem(
            id = "id1",
            type = "record",
            category = "ID",
            title = "Passport — Canada",
            fields = listOf(
                VaultField("Passport No.", "CA-4829-1102", "SECRET"),
                VaultField("Expiry", "2031-04-18", "TEXT"),
                VaultField("Full Name", "Alexander J. Sterling", "TEXT")
            ),
            notes = "Renewal window opens 2029. Photos are in the backup.",
            createdAt = now - 4000
        )
    )
}
