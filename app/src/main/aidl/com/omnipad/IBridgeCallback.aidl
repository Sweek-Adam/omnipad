package com.omnipad;

// Calls from the shell service back into the app process.
interface IBridgeCallback {
    // Rumble for a Joy-Con 2 (side 0 = left, 1 = right) or the phone (side -1); 0/0 = stop.
    oneway void onRumble(int side, int strong, int weak);
}
