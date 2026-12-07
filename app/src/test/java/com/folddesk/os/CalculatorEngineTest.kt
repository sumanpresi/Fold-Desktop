package com.folddesk.os

import com.folddesk.os.apps.CalculatorEngine
import com.folddesk.os.apps.CalculatorState
import org.junit.Assert.assertEquals
import org.junit.Test

class CalculatorEngineTest {

    private val engine = CalculatorEngine()

    private fun runKeys(vararg keys: String): CalculatorState {
        var s = CalculatorState()
        for (k in keys) s = engine.press(s, k)
        return s
    }

    @Test
    fun performsChainedArithmeticAndHandlesZeroDivision() {
        assertEquals("42", runKeys("1", "8", "+", "2", "4", "=").display)
        assertEquals("15", runKeys("5", "+", "5", "+", "5", "=").display)
        assertEquals("Error", runKeys("9", "/", "0", "=").display)
    }
}
