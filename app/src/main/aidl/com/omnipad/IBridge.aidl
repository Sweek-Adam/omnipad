package com.omnipad;

import android.os.Bundle;
import com.omnipad.IBridgeCallback;

interface IBridge {
    // Creates the virtual pad(s) and starts the readers. config = BridgeConfig.toBundle().
    String start(in Bundle config) = 1;
    void stop() = 2;
    // Switch 2 Joy-Con state pushed from the app process (BLE).
    // side: 0 = left, 1 = right ; buttons = Btn bitmask ; sticks in -32767..32767, up = negative ;
    // touchDx/Dy = optical sensor motion since the previous call.
    oneway void updateRemote(int side, int buttons, int stickX, int stickY, boolean connected,
            int touchDx, int touchDy) = 3;
    String status() = 4;
    // Live settings (pointer, rumble) while running.
    oneway void updateConfig(in Bundle config) = 5;
    // Lets the shell call the app back (Joy-Con 2 and phone rumble).
    void setCallback(IBridgeCallback cb) = 6;
    // Reserved transaction code required by Shizuku to destroy the user service.
    void destroy() = 16777114;
}
