package com.konnect.app.telephony

import com.konnect.app.core.CallStateType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CallStateMachineTest {
    private val m = CallStateMachine()

    @Test
    fun ringingThenIdle_isMissed() {
        assertEquals(CallUpdate(CallStateType.RINGING, "555"), m.onState(PhoneState.RINGING, "555"))
        assertEquals(CallUpdate(CallStateType.MISSED, "555"), m.onState(PhoneState.IDLE))
        assertNull(m.onState(PhoneState.IDLE))
    }

    @Test
    fun answeredCall_goesActiveThenEnded() {
        m.onState(PhoneState.RINGING, "555")
        assertEquals(CallUpdate(CallStateType.ACTIVE, "555"), m.onState(PhoneState.OFFHOOK))
        assertNull(m.onState(PhoneState.OFFHOOK))
        assertEquals(CallUpdate(CallStateType.ENDED, "555"), m.onState(PhoneState.IDLE))
    }

    @Test
    fun numberArrivingLate_updatesTheRingingState() {
        assertEquals(CallUpdate(CallStateType.RINGING, ""), m.onState(PhoneState.RINGING, null))
        assertNull(m.onState(PhoneState.RINGING, null))
        assertEquals(CallUpdate(CallStateType.RINGING, "555"), m.onState(PhoneState.RINGING, "555"))
        assertNull(m.onState(PhoneState.RINGING, "555"))
        assertEquals(CallUpdate(CallStateType.MISSED, "555"), m.onState(PhoneState.IDLE))
    }

    @Test
    fun outgoingCalls_areNotReported() {
        assertNull(m.onState(PhoneState.OFFHOOK))
        assertNull(m.onState(PhoneState.IDLE))
    }

    @Test
    fun resetForgetsTheCall() {
        m.onState(PhoneState.RINGING, "555")
        m.reset()
        assertNull(m.onState(PhoneState.IDLE))
    }
}
