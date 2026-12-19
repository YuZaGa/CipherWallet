package com.cipherwallet.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class CardItemFactoryTest {
    private val valid = CardDraftInput(
        number = "4242 4242 4242 4242",
        holder = "Alex Sterling",
        expiry = "09/28",
        cvv = "123",
        pin = "4582",
        bank = "Apex Bank",
        phone = "+1 800 555 0142",
        address = "1 Main St",
        notes = "Travel card",
        billing = true,
        billDay = "12",
        dueDay = "5"
    )

    @Test
    fun emptyCardDoesNotInventPlaceholderData() {
        val errors = CardItemFactory.validate("", CardDraftInput())
        assertTrue(errors.containsKey("title"))
        assertTrue(errors.containsKey("number"))
        assertTrue(errors.containsKey("holder"))
        assertTrue(errors.containsKey("expiry"))
        assertTrue(errors.containsKey("cvv"))
    }

    @Test
    fun validCardBuildsWithNormalizedValues() {
        val item = CardItemFactory.build("  My Card ", valid, id = "id-1", createdAt = 123L, themeIndex = 0)
        assertEquals("My Card", item.title)
        assertEquals("4242424242424242", item.number)
        assertEquals("4242", item.last4)
        assertEquals("ALEX STERLING", item.holder)
        assertEquals("VISA", item.network)
        assertEquals("12", item.billDay)
        assertEquals("05", item.dueDay)
        assertEquals("123", item.cvv)
        assertEquals("4582", item.pin)
        assertEquals("platinum", item.theme)
        assertFalse(item.lost)
    }

    @Test
    fun optionalFieldsStayBlankInsteadOfFakeDefaults() {
        val minimal = CardDraftInput(number = "6011000990139424", holder = "A B", expiry = "01/30", cvv = "999")
        assertTrue(CardItemFactory.validate("Card", minimal).isEmpty())
        val item = CardItemFactory.build("Card", minimal, id = "id-2", createdAt = 1L, themeIndex = 1)
        assertEquals("", item.pin)
        assertEquals("", item.bank)
        assertEquals("", item.phone)
        assertEquals("", item.address)
        assertEquals("", item.notes)
        assertEquals("", item.dueDay)
        assertEquals("", item.network) // unknown prefix is left blank, not guessed
    }

    @Test
    fun cardValidationRejectsBadValues() {
        val bad = valid.copy(
            number = "1234",
            expiry = "13/99",
            cvv = "12",
            pin = "123",
            phone = "12",
            dueDay = "32",
            billDay = "00",
            holder = " "
        )
        val errors = CardItemFactory.validate("", bad)
        listOf("title", "number", "holder", "expiry", "cvv", "pin", "phone", "dueDay", "billDay").forEach {
            assertTrue("expected error for $it", errors.containsKey(it))
        }
    }

    @Test
    fun expiryFormattingInsertsSlash() {
        assertEquals("09/28", CardItemFactory.formatExpiryInput("0928"))
        assertEquals("09", CardItemFactory.formatExpiryInput("09"))
        assertEquals("09/2", CardItemFactory.formatExpiryInput("09/2"))
        assertEquals("", CardItemFactory.formatExpiryInput("abcd"))
    }

    @Test
    fun expandExpiryHandlesBackspaceProgress() {
        assertEquals("12", CardItemFactory.formatExpiryInput("12/"))
    }

    @Test
    fun buildRejectsInvalidInput() {
        assertThrows(IllegalArgumentException::class.java) {
            CardItemFactory.build("Card", CardDraftInput(), "id", 1L, 0)
        }
    }

    @Test
    fun toInputRoundTripPreservesFields() {
        val item = CardItemFactory.build("Card", valid, "id", 1L, 2)
        val input = CardItemFactory.toInput(item)
        assertEquals(item.number, input.number)
        assertEquals(item.holder, input.holder)
        assertEquals(item.expiry, input.expiry)
        assertEquals(item.cvv, input.cvv)
        assertEquals(item.pin, input.pin)
        assertEquals(item.bank, input.bank)
        assertEquals(item.phone, input.phone)
        assertEquals(item.dueDay, input.dueDay)
        assertTrue(input.billing)
    }

    @Test
    fun networkDetectionOnlyUsesKnownPrefixes() {
        assertEquals("AMEX", CardItemFactory.detectNetwork("378282246310005"))
        assertEquals("VISA", CardItemFactory.detectNetwork("4111111111111111"))
        assertEquals("MASTERCARD", CardItemFactory.detectNetwork("5520992012349920"))
        assertEquals("", CardItemFactory.detectNetwork("999999999999"))
    }
}
