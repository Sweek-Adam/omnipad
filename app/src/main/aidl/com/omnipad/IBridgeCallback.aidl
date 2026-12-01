package com.omnipad;

// Calls from the shell service back into the app process.
interface IBridgeCallback {
    // Rumble for a Joy-Con 2 (side 0 = left, 1 = right) or the phone (side -1); 0/0 = stop.
    oneway void onRumble(int side, int strong, int weak);
    // Player number (1..4) to show on a Joy-Con 2 (side 0 = left, 1 = right).
    oneway void onPlayerLed(int side, int player);
    // Blink the player LEDs of a Joy-Con 2 briefly (gesture done).
    oneway void onPlayerLedBlink(int side, int player);
    // Player number (1..4) to show on a Joy-Con 1, set by the app through Android: its Android input device id
    // (found from its Bluetooth address), or -1 to use the side (0 = left, 1 = right).
    oneway void onJoyCon1Led(int side, int player, int deviceId);
    // Rumble for a real controller the shell may not write to (Samsung): the app vibrates Android input device
    // [deviceId] (0/0 = stop).
    oneway void onPadRumble(int deviceId, int strong, int weak);
    // Capture button (lot C): 0 screenshot taken, 1 recording started, 2 recording stopped ([detail] = the files, one
    // per line), 3 recording failed ([detail] = why).
    oneway void onCapture(int event, String detail);
    // Long press on Home: open the quick menu for player [slot] (the app answers with IBridge.setQuickMenuSlot).
    oneway void onQuickMenu(int slot);
    // A key for the open quick menu (shell.MENU_UP..MENU_BACK).
    oneway void onQuickMenuKey(int key);
    // Sleep: disconnect the Joy-Con 2 of [side] (0 = left, 1 = right), unused for [minutes].
    oneway void onSleep(int side, int minutes);
    // PlayStation controller lights: Android input device [deviceId] shows player [player].
    oneway void onPadLights(int deviceId, int player);
}
