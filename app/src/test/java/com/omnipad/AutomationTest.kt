package com.omnipad

import org.junit.Assert.assertEquals
import org.junit.Test

class AutomationTest {
    private val names = listOf(DEFAULT_PROFILE, "Mario Kart", "FPS")
    private fun cmd(action: String?, type: String? = null, profile: String? = null) = automationCommand(action, type, profile, names)

    @Test fun startAndStop() {
        assertEquals(AutomationCommand.Start, cmd("com.omnipad.action.START"))
        assertEquals(AutomationCommand.Stop, cmd("com.omnipad.action.STOP"))
        assertEquals(null, cmd("com.omnipad.action.NOPE"))
        assertEquals(null, cmd(null))
    }

    @Test fun setType_acceptsTheTypeNamesInAnyCase_andTheIds() {
        assertEquals(AutomationCommand.SetType(0), cmd(ACTION_SET_TYPE, type = "xbox"))
        assertEquals(AutomationCommand.SetType(1), cmd(ACTION_SET_TYPE, type = "PS5"))
        assertEquals(AutomationCommand.SetType(1), cmd(ACTION_SET_TYPE, type = "playstation"))
        assertEquals(AutomationCommand.SetType(2), cmd(ACTION_SET_TYPE, type = " Switch "))
        assertEquals(AutomationCommand.SetType(2), cmd(ACTION_SET_TYPE, type = "2"))
        assertEquals(null, cmd(ACTION_SET_TYPE, type = "3"))
        assertEquals(null, cmd(ACTION_SET_TYPE, type = "gamecube"))
        assertEquals(null, cmd(ACTION_SET_TYPE))
    }

    @Test fun setProfile_byNameInAnyCase_byPosition_orDefault() {
        assertEquals(AutomationCommand.SetProfile("Mario Kart"), cmd(ACTION_SET_PROFILE, profile = "Mario Kart"))
        assertEquals(AutomationCommand.SetProfile("Mario Kart"), cmd(ACTION_SET_PROFILE, profile = "mario kart"))
        assertEquals(AutomationCommand.SetProfile("FPS"), cmd(ACTION_SET_PROFILE, profile = "2"))
        assertEquals(AutomationCommand.SetProfile(DEFAULT_PROFILE), cmd(ACTION_SET_PROFILE, profile = "0"))
        assertEquals(AutomationCommand.SetProfile(DEFAULT_PROFILE), cmd(ACTION_SET_PROFILE, profile = "default"))
        assertEquals(AutomationCommand.SetProfile(DEFAULT_PROFILE), cmd(ACTION_SET_PROFILE, profile = DEFAULT_PROFILE))
        assertEquals(null, cmd(ACTION_SET_PROFILE, profile = "Zelda"))
        assertEquals(null, cmd(ACTION_SET_PROFILE, profile = "9"))
        assertEquals(null, cmd(ACTION_SET_PROFILE))
    }

    @Test fun commands_targetTheReceiverExplicitly() {
        assertEquals(
            "am broadcast -a com.omnipad.action.SET_TYPE -n com.omnipad/.AutomationReceiver --es type ps5",
            automationShellCommand("com.omnipad", ACTION_SET_TYPE, "type" to "ps5"),
        )
        assertEquals(
            "am broadcast -a com.omnipad.action.SET_PROFILE -n com.omnipad/.AutomationReceiver --es profile 'Mario Kart'",
            automationShellCommand("com.omnipad", ACTION_SET_PROFILE, "profile" to "Mario Kart"),
        )
        assertEquals(
            "am broadcast -a com.omnipad.action.START -n com.omnipad/.AutomationReceiver",
            automationShellCommand("com.omnipad", ACTION_START),
        )
    }

    // START through the activity: Android lets an activity start a foreground service, not a background broadcast.
    @Test fun startCommand_canTargetTheActivity() {
        assertEquals(
            "am start -a com.omnipad.action.START -n com.omnipad/.AutomationActivity",
            automationShellCommand("com.omnipad", ACTION_START, activity = true),
        )
    }

    @Test fun start_withoutBluetoothPermissions_opensTheAppInsteadOfStarting() {
        assertEquals(AutomationStart.START, automationStart(btPermissions = true, fromActivity = false))
        assertEquals(AutomationStart.START, automationStart(btPermissions = true, fromActivity = true))
        assertEquals(AutomationStart.OPEN_APP, automationStart(btPermissions = false, fromActivity = true))
        assertEquals(AutomationStart.NOTIFY_OPEN_APP, automationStart(btPermissions = false, fromActivity = false))
    }
}
