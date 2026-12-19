package com.cipherwallet.app

import org.junit.Assert.assertEquals
import org.junit.Test

class LockoutPolicyTest {
    @Test
    fun noLockoutBeforeFiveFailures() {
        for (attempt in 0..4) {
            assertEquals(0L, LockoutPolicy.delaySeconds(attempt))
        }
    }

    @Test
    fun lockoutDoublesAndCapsAtFiveMinutes() {
        assertEquals(30L, LockoutPolicy.delaySeconds(5))
        assertEquals(60L, LockoutPolicy.delaySeconds(6))
        assertEquals(120L, LockoutPolicy.delaySeconds(7))
        assertEquals(240L, LockoutPolicy.delaySeconds(8))
        assertEquals(300L, LockoutPolicy.delaySeconds(9))
        assertEquals(300L, LockoutPolicy.delaySeconds(50))
        assertEquals(300L, LockoutPolicy.delaySeconds(1000))
    }
}
