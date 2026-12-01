package com.omnipad;

import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import com.omnipad.IBridgeCallback;

interface IBridge {
    // Creates the virtual pad(s) and starts the readers. config = BridgeConfig.toBundle().
    String start(in Bundle config) = 1;
    void stop() = 2;
    // Switch 2 Joy-Con state pushed from the app process (BLE).
    // side: 0 = left, 1 = right ; buttons = Btn bitmask ; sticks in -32767..32767, up = negative ;
    // touchDx/Dy = optical sensor motion since the previous call ; sentNs = SystemClock.elapsedRealtimeNanos when
    // the app received the BLE packet (0 = unknown), for the latency shown on the test screen.
    oneway void updateRemote(int side, int buttons, int stickX, int stickY, boolean connected,
            int touchDx, int touchDy, long sentNs) = 3;
    String status() = 4;
    // Live settings (pointer, rumble) while running.
    oneway void updateConfig(in Bundle config) = 5;
    // Lets the shell call the app back (Joy-Con 2 and phone rumble).
    void setCallback(IBridgeCallback cb) = 6;
    // Joy-Con 2 motion (side 0/1): [ax, ay, az] in g then [gx, gy, gz] in deg/s, raw sensor axes.
    oneway void updateMotion(int side, in float[] motion) = 7;
    // Measures the gyro drift on the next samples (controller lying still).
    oneway void recenterGyro() = 8;
    // Players as JSON: [{"slot":1,"emulated":0,"sources":["L:jc2","R:jc2"],"sideways":[]}, ...] (emulated: shell.Profile id)
    String players() = 9;
    // "split" (slot), "pair" (slot a, slot b), "move" (slot, delta), "sideways" (slot).
    oneway void playerAction(String action, int a, int b) = 10;
    // Battery percent per source key as JSON: {"L:jc1:/dev/input/event5": 80, ...}
    String batteries() = 11;
    // What player [slot]'s virtual pad sends: [buttons, lx, ly, rx, ry, lt, rt, ax, ay, az, gx, gy, gz] (empty if none),
    // then [13] the physical buttons of its sources and [14..17] OmniPad's processing latency over the last ~2 s:
    // average, max, 95th percentile (microseconds, -1 = no input) and the sample count.
    int[] liveState(int slot) = 12;
    // Calibration assistant: the next controller whose stick is clicked becomes the target ("" = none yet).
    void startCalibration() = 13;
    void stopCalibration() = 14;
    String calibrationTarget() = 15;
    // Raw motion [ax, ay, az (g), gx, gy, gz (deg/s)] and raw sticks [lx, ly, rx, ry] of a source (empty if unknown).
    float[] rawMotion(String key) = 16;
    int[] rawSticks(String key) = 17;
    /** SL+SR / L+R gestures on or off (on only while the OmniPad app is on screen). */
    void setGesturesEnabled(boolean enabled) = 18;
    /** Test screen open: the virtual pads send nothing to Android (live state still updates). */
    void setTestMode(boolean on) = 19;
    /** Rumbles player [slot]'s real controllers for half a second; false when that player has no pad. */
    boolean testRumble(int slot) = 20;
    /** Package of the app in front (focused task), "" when unknown. */
    String foregroundPackage() = 21;
    /**
     * Touch layouts of the apps whose per-app rule has touch on ("package<TAB>layout" lines, shell.TouchMapping;
     * "" = none). The shell checks the app in front itself and injects touches while one of them is there.
     */
    oneway void setTouchLayouts(String layouts) = 22;
    /**
     * Screenshot (screencap -p, PNG) written into [file] (opened for writing by the app), which is closed afterwards.
     * Returns the display rotation (0..3), or -1 when the capture failed. The PNG is also kept in the shell: if
     * the file is empty (the shell could not write to it), read it with screenshotPart.
     */
    int screenshot(in ParcelFileDescriptor file) = 23;
    /** Up to 256 KB of the last screenshot from [offset] (empty at the end or when there is none). */
    byte[] screenshotPart(int offset) = 24;
    /** Macro recording: the buttons of player [slot] are recorded (false when that player has no pad). */
    boolean startMacroRecording(int slot) = 25;
    /** Ends the recording: its steps ("t:buttons,…", shell.encodeMacroSteps), "" when nothing was pressed. */
    String stopMacroRecording() = 26;
    /** The quick menu is open for player [slot] (0 = closed): that player's pad is muted, its keys go to the menu. */
    oneway void setQuickMenuSlot(int slot) = 27;
    /** Stops the screen recording (notification action). */
    oneway void stopScreenRecording() = 28;
    /** The players' virtual pads as Android numbers them (encodePlayerPads text, "" = none). */
    String emulatorPads() = 29;
    /** Text of a file in an emulator's folder (null = missing or refused). */
    String readEmulatorFile(String path) = 30;
    /** Writes a file in an emulator's folder (false = refused or failed). */
    boolean writeEmulatorFile(String path, String content) = 31;
    /** True while a process of this emulator package exists. */
    boolean isProcessRunning(String pkg) = 32;
    /** Force-stops an emulator package (only after the user confirmed). */
    void forceStop(String pkg) = 33;
    /** Entries of a folder inside an emulator's folder. */
    String[] listEmulatorDir(String dir) = 34;
    /** Each player's pad sends one harmless event, in slot order (emulators that number pads by first event). */
    oneway void announcePads() = 35;
    /** True when a file exists in an emulator's folder (even if it cannot be read). */
    boolean emulatorFileExists(String path) = 36;
    // Reserved transaction code required by Shizuku to destroy the user service.
    void destroy() = 16777114;
}
