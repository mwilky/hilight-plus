package com.mwilky.hilight.plus.core;

import com.mwilky.hilight.plus.core.ILogSink;

interface IHiLightService {
    void triggerAlert(String pattern, long color, float brightness, long speedMs, long durationMs, boolean requiresFaceDown, String dndMode, String quietHoursMode, int quietStartMinutes, int quietEndMinutes);
    void postAlert(String key, String pattern, long color, float brightness, long speedMs, long durationMs, boolean requiresFaceDown, String dndMode, String quietHoursMode, int quietStartMinutes, int quietEndMinutes);
    void removeAlert(String key);
    void clearAlert();
    void turnOff();
    int getLedCount();
    String getSecureString(String key);
    void destroy();
    void startIncomingCall(String pattern, long color, float brightness, long speedMs, boolean requiresFaceDown, String dndMode, String quietHoursMode, int quietStartMinutes, int quietEndMinutes);
    void stopIncomingCall();
    void setDeviceFaceDown(boolean faceDown);
    void setDndActive(boolean dndActive);
    void setDndSuppressEnabled(boolean enabled);
    void setQuietHours(boolean enabled, int startMinutes, int endMinutes);
    void setSplitRing(boolean enabled);
    void testAlert(String pattern, long color, float brightness, long speedMs, long durationMs);
    void cancelTestAlert();
    void setBatteryConfig(boolean enabled, String chargingPattern, String lowPattern, boolean autoColor, long color, boolean showCharging, boolean lowWarningEnabled, int lowThresholdPercent, int fullTimeoutMinutes, boolean overridesNotifications, boolean requiresFaceDown, String dndMode, String quietHoursMode, int quietStartMinutes, int quietEndMinutes);
    void setBatteryState(int levelPercent, boolean charging, boolean full);
    String getGlobalString(String key);
    boolean putGlobalString(String key, String value);
    void setEntitled(boolean entitled);
    void setLogSink(ILogSink sink);
    String dumpState();
    void setSplitAnimation(String animation);
    void restart();
    boolean isRingStuck();
    int getVersionCode();
    boolean grantWriteSecureSettings();
    // JSON object keyed by Gemini state id: pattern, color, brightness, speed, requiresFaceDown, dndMode,
    // quietHoursMode, quietStart, quietEnd (-1 for none). A missing state stays unlit.
    void setGeminiConfig(boolean enabled, String statesJson);
    // Split ring levels, each 0.1-1.0 of full power: Breathe and Spotlight move between dimmest
    // and brightest, Solid and Rotate hold steady.
    void setSplitLook(float dimmest, float brightest, float steady);
    // Previews the split ring on the test channel: colors newest first, cancelled by cancelTestAlert.
    void testSplit(in long[] colors, String animation, float dimmest, float brightest, float steady, long durationMs);
    // Split ring speed, 0.5-2.0 times each animation's own pace.
    void setSplitSpeed(float speed);
    // testSplit at a speed. testSplit stays above so its transaction code is never reused.
    void testSplitAtSpeed(in long[] colors, String animation, float dimmest, float brightest, float steady, float speed, long durationMs);
    // Keeps the ring dark for the comma-separated features (calls, notifications, battery, gemini)
    // until untilEpochMs, wall clock; Long.MAX_VALUE until resumed, 0 or no features for no pause.
    void setPause(long untilEpochMs, String features);
    // Whether any app has a rear camera open; the ring stays dark while one is.
    void setRearCameraActive(boolean active);
    // The Do Not Disturb indicator, as JSON: pattern, color, brightness, speed, showIndicator,
    // showForSeconds (-1 while on), flashOnChange, overridesBattery, requiresFaceDown,
    // quietHoursMode, quietStart, quietEnd (-1 for none). The app repeats setDndActive as its heartbeat.
    void setDndIndicatorConfig(boolean enabled, String configJson);
    // With the split ring on, a newly posted notification first plays one loop of its own pattern.
    void setSplitAnnounceNew(boolean enabled);
    // Whether the phone is in a pocket or bag; the ring stays dark while it is.
    void setInPocket(boolean inPocket);
    // Quiet hours with a window per day, Monday first, each belonging to the day it starts on; a
    // start equal to its end is none that day. Replaces whatever setQuietHours last set. Always
    // true; a daemon from before it replies with nothing, which reads as false.
    boolean setQuietHoursWeek(boolean enabled, in int[] startMinutes, in int[] endMinutes);
    // A running timer drawn as a draining ring: totalMs long with remainingMs to go from now.
    // Replaces any earlier one, and goes dark by itself when the time is up. Superseded by
    // setProgress, and kept so its transaction code is never reused.
    void setCountdown(String key, long totalMs, long remainingMs, boolean requiresFaceDown, String dndMode, String quietHoursMode);
    // Clears whatever setProgress (or setCountdown) last showed.
    void clearCountdown();
    // What an app rule's notification says is under way, in the slot under notifications. With
    // totalMs above 0, a timer that long with remainingMs to go, which goes dark by itself when
    // the time is up. Otherwise a progress bar fraction (0-1) done in color and brightness, which
    // goes dark unless sent again within 3 minutes. quietStart and quietEnd are -1 for none.
    void setProgress(String key, long totalMs, long remainingMs, float fraction, long color, float brightness, boolean requiresFaceDown, String dndMode, String quietHoursMode, int quietStart, int quietEnd);
    // Which channel goes over which: comma-separated ids (calls, gemini, notifications, progress,
    // battery, dnd), highest first. Unknown ids are dropped and missing ones put back in their
    // default places. Supersedes the overridesNotifications and overridesBattery flags.
    void setChannelOrder(String channels);
    // The "on a call" look, shown while a call is under way, until stopInCall. The app repeats it
    // every minute; with no repeat for 3 minutes it goes dark by itself. Pocket mode doesn't apply.
    // quietStart and quietEnd are -1 for none.
    void startInCall(String pattern, long color, float brightness, long speedMs, boolean requiresFaceDown, String dndMode, String quietHoursMode, int quietStartMinutes, int quietEndMinutes);
    void stopInCall();
    // The recording light, shown while a rear camera records video, until stopRecordingLight or
    // the rear camera closes. No conditions apply but a pause. The app repeats it every 15 seconds;
    // with no repeat for 45 it goes dark by itself.
    void startRecordingLight(String pattern, long color, float brightness, long speedMs);
    void stopRecordingLight();
    // Whether everything but the recording light stays dark while a rear camera is open. On
    // until the app says otherwise; setRearCameraActive is still sent either way.
    void setCameraHoldEnabled(boolean enabled);
    // Transient alert triggered by an external automation broadcast (Tasker, MacroDroid, Home
    // Assistant). Always bounded by a finite timeout; cleared by stopAutomation or turnOff.
    void triggerAutomation(String pattern, long color, float brightness, long speedMs, long durationMs, boolean requiresFaceDown, String dndMode, String quietHoursMode, boolean respectConditions);
    void stopAutomation();
}
