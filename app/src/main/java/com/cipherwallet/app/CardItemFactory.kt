package com.cipherwallet.app

/** Raw card form values. No field is silently replaced with a placeholder. */
data class CardDraftInput(
    val number: String = "",
    val holder: String = "",
    val expiry: String = "",
    val cvv: String = "",
    val pin: String = "",
    val bank: String = "",
    val network: String = "",
    val phone: String = "",
    val address: String = "",
    val notes: String = "",
    val billing: Boolean = false,
    val billDay: String = "",
    val dueDay: String = ""
)

object CardItemFactory {
    private val expiryRegex = Regex("^(0[1-9]|1[0-2])/\\d{2}$")
    private val pinRegex = Regex("^\\d{4,6}$")
    private val dayRegex = Regex("^\\d{1,2}$")
    private val phoneAllowed = Regex("^[+\\d\\s()-]+$")

    fun digitsOnly(value: String): String = value.filter { it.isDigit() }

    /** Formats raw expiry digits as MM/YY while typing. */
    fun formatExpiryInput(value: String): String {
        val digits = digitsOnly(value).take(4)
        return if (digits.length >= 3) digits.take(2) + "/" + digits.drop(2) else digits
    }

    fun validate(title: String, input: CardDraftInput): Map<String, String> {
        val errors = linkedMapOf<String, String>()
        if (title.isBlank()) errors["title"] = "Title is required"
        val number = digitsOnly(input.number)
        if (number.length !in 12..19) errors["number"] = "Card number must be 12–19 digits"
        if (input.holder.isBlank()) errors["holder"] = "Card holder is required"
        if (!expiryRegex.matches(input.expiry.trim())) errors["expiry"] = "Use MM/YY"
        val cvv = input.cvv.trim()
        if (cvv.length !in 3..4 || !cvv.all { it.isDigit() }) errors["cvv"] = "CVV is 3 or 4 digits"
        val pin = input.pin.trim()
        if (pin.isNotEmpty() && !pinRegex.matches(pin)) errors["pin"] = "ATM PIN is 4–6 digits"
        val phone = input.phone.trim()
        if (phone.isNotEmpty()) {
            val digits = digitsOnly(phone)
            if (!phoneAllowed.matches(phone) || digits.length !in 7..15) errors["phone"] = "Enter a valid phone number"
        }
        if (input.billing) {
            val due = input.dueDay.trim()
            if (!dayRegex.matches(due) || due.toIntOrNull() !in 1..31) errors["dueDay"] = "Due day must be 1–31"
            val bill = input.billDay.trim()
            if (bill.isNotEmpty() && (!dayRegex.matches(bill) || bill.toIntOrNull() !in 1..31)) {
                errors["billDay"] = "Bill day must be 1–31"
            }
        }
        return errors
    }

    /** Infers a network only from unambiguous prefixes; otherwise returns blank. */
    fun detectNetwork(numberDigits: String): String = when {
        numberDigits.startsWith("34") || numberDigits.startsWith("37") -> "AMEX"
        numberDigits.startsWith("4") -> "VISA"
        numberDigits.startsWith("5") -> "MASTERCARD"
        else -> ""
    }

    fun build(
        title: String,
        input: CardDraftInput,
        id: String,
        createdAt: Long,
        themeIndex: Int
    ): VaultItem {
        require(validate(title, input).isEmpty()) { "Invalid card input" }
        val number = digitsOnly(input.number)
        val dueDay = if (input.billing) input.dueDay.trim().padStart(2, '0') else ""
        val billDay = if (input.billing && input.billDay.isNotBlank()) input.billDay.trim().padStart(2, '0') else ""
        val themes = listOf("platinum", "matte", "deep")
        val network = input.network.trim().uppercase().ifBlank { detectNetwork(number) }
        return VaultItem(
            id = id,
            type = "card",
            category = "CARD",
            title = title.trim(),
            network = network,
            number = number,
            holder = input.holder.trim().uppercase(),
            expiry = input.expiry.trim(),
            cvv = input.cvv.trim(),
            pin = input.pin.trim(),
            bank = input.bank.trim(),
            phone = input.phone.trim(),
            theme = themes[Math.floorMod(themeIndex, themes.size)],
            billDay = billDay,
            dueDay = dueDay,
            amount = 0.0,
            urgency = if (dueDay.isNotEmpty()) "UPCOMING" else "",
            progress = if (dueDay.isNotEmpty()) 35 else 0,
            windowLabel = if (dueDay.isNotEmpty()) "Due day $dueDay" else "",
            notes = input.notes.trim(),
            address = input.address.trim(),
            createdAt = createdAt
        )
    }

    fun toInput(item: VaultItem): CardDraftInput = CardDraftInput(
        number = item.number,
        holder = item.holder,
        expiry = item.expiry,
        cvv = item.cvv,
        pin = item.pin,
        bank = item.bank,
        network = item.network,
        phone = item.phone,
        address = item.address,
        notes = item.notes,
        billing = item.dueDay.isNotEmpty(),
        billDay = item.billDay,
        dueDay = item.dueDay
    )
}
