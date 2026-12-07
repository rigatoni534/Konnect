package com.konnect.app.telephony

import com.konnect.app.core.CallStateType

/** The phone's call state, as in TelephonyManager.EXTRA_STATE_*. */
enum class PhoneState { IDLE, RINGING, OFFHOOK }

/** What to tell the other device. */
data class CallUpdate(val state: CallStateType, val number: String)

/**
 * Turns the phone's raw IDLE/RINGING/OFFHOOK transitions into [CallUpdate]s:
 * RINGING -> OFFHOOK = ACTIVE, OFFHOOK -> IDLE = ENDED, RINGING -> IDLE = MISSED. Calls the user
 * dialed themselves produce no updates.
 */
class CallStateMachine {
    private enum class Phase { IDLE, RINGING, ACTIVE_IN, ACTIVE_OUT }

    private var phase = Phase.IDLE
    private var number = ""

    fun reset() {
        phase = Phase.IDLE
        number = ""
    }

    /** [incomingNumber] is only known (and only meaningful) while ringing; it may arrive late. */
    @Synchronized
    fun onState(state: PhoneState, incomingNumber: String? = null): CallUpdate? {
        val n = incomingNumber.orEmpty()
        return when (state) {
            PhoneState.RINGING -> when (phase) {
                Phase.RINGING ->
                    // A repeated broadcast; the number often arrives in the second one.
                    if (n.isNotBlank() && n != number) {
                        number = n
                        CallUpdate(CallStateType.RINGING, number)
                    } else null
                else -> {
                    phase = Phase.RINGING
                    number = n
                    CallUpdate(CallStateType.RINGING, number)
                }
            }
            PhoneState.OFFHOOK -> when (phase) {
                Phase.RINGING -> {
                    phase = Phase.ACTIVE_IN
                    CallUpdate(CallStateType.ACTIVE, number)
                }
                Phase.IDLE -> {
                    phase = Phase.ACTIVE_OUT
                    null
                }
                else -> null
            }
            PhoneState.IDLE -> {
                val was = phase
                val num = number
                reset()
                when (was) {
                    Phase.RINGING -> CallUpdate(CallStateType.MISSED, num)
                    Phase.ACTIVE_IN -> CallUpdate(CallStateType.ENDED, num)
                    else -> null
                }
            }
        }
    }
}
