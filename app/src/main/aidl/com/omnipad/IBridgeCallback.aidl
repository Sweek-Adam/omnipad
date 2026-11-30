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
}
