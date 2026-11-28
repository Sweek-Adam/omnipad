package com.omnipad;

interface IBridge {
    // Creates the virtual pad (profile id from Profiles) and starts the /dev/input reader
    // (Switch 1 Joy-Cons and/or other real gamepads such as Xbox / DualSense).
    // cursorMode: 0 = virtual mouse, 1 = DualSense touchpad ; speed in px/s ; sensitivity 1..10
    String start(int profileId, boolean nintendoLayout, boolean readSwitch1, boolean readGamepads,
            int cursorMode, int speed, int sensitivity) = 1;
    void stop() = 2;
    // Switch 2 Joy-Con state pushed from the app process (BLE).
    // side: 0 = left, 1 = right ; buttons = Btn bitmask ; sticks in -32767..32767, up = negative ;
    // touchDx/Dy = optical sensor motion since the previous call.
    oneway void updateRemote(int side, int buttons, int stickX, int stickY, boolean connected,
            int touchDx, int touchDy) = 3;
    String status() = 4;
    // Live pointer tuning while running.
    oneway void setPointer(int speed, int sensitivity) = 5;
    // Reserved transaction code required by Shizuku to destroy the user service.
    void destroy() = 16777114;
}
