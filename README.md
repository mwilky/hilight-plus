# HiLight Plus

Custom rear LED lighting for the Google Pixel 11 Pro.

Pixel's built-in HiLight uses the rear lights for calls from favourites and Gemini's listening, thinking and replying states, and from Android 17 QPR2 for messages from favourites too. HiLight Plus replaces all of them. It takes over the eight LEDs behind the camera bar and lets you decide what they show: a colour and pattern per contact or app, your own looks for Gemini's states, a charging gauge, a low-battery warning, and rules for when they should stay dark. Everything runs on-device with no accounts and no analytics; the only network use is Google Play, for the purchase and the occasional rating prompt.

<p align="center">
  <img src="docs/screenshots/calls.png" width="11%" alt="Calls page with per-contact rules" />
  <img src="docs/screenshots/rule-editor.png" width="11%" alt="Rule editor with pattern and colour pickers" />
  <img src="docs/screenshots/text-rules.png" width="11%" alt="Text rule editor matching a notification title" />
  <img src="docs/screenshots/channels.png" width="11%" alt="App rule's channel list with a channel switched off" />
  <img src="docs/screenshots/split-ring.png" width="11%" alt="Multiple alerts set to split the lights" />
  <img src="docs/screenshots/battery.png" width="11%" alt="Battery page with charging gauge preview" />
  <img src="docs/screenshots/gemini.png" width="11%" alt="Gemini page with listening, thinking and replying states" />
  <img src="docs/screenshots/dnd.png" width="11%" alt="Do Not Disturb page with its indicator and options" />
  <img src="docs/screenshots/camera.png" width="11%" alt="Camera page with the recording indicator and its glare warning" />
</p>

## Features

**Calls**
- A colour and pattern per contact, with separate defaults for all other saved contacts and for unknown numbers.
- A favourites style for your starred contacts, used when a caller has no rule of their own.
- Works for phone calls and for app calls such as WhatsApp, Teams and Meet. The lights stay on until the call is answered or ended.
- An optional missed-call style, whoever called, that stays lit until the missed-call notification is dismissed.
- An optional During a call look, for phone and app calls alike, that shows from the moment a call connects until it ends. Pocket mode doesn't apply to it, so it stays lit with the phone at your ear. It has its own place in the Priority list.

**Notifications**
- Rules per message sender and per app, plus a general default with automatic colour taken from the app icon.
- Starred contacts can share a favourites style, which sits between a sender's own rule and the app rule.
- App rules can switch off individual notification channels, such as an app's promotions or group chats. Each channel is listed by name once the app posts a notification on it, and lights until it's switched off. A text or contact rule can still light a switched-off channel.
- Text rules: light up when a notification's title or message contains, or is exactly, some text, from any app or just one. They're checked before every other notification rule, so a title containing "Delivery" or a message containing "verification code" can have its own look.
- App rules light for the app's notifications, its progress, or both. With progress, a running timer, such as Clock's, counts down as the lights go out one by one, turning amber at halfway and red near the end; downloads and Android Live Updates (rideshares, deliveries and navigation progress bars) light them one by one in the rule's colour, or the active stage colour (falling back to the app icon's colour) for progress-only and auto-colour rules. The lights go dark once the timer ends or the bar finishes. With both, the app's notifications light over its progress unless Timers & progress is moved above Notifications in the Priority list.
- Thirteen patterns, picked by group (Simple, Motion, Gemini): solid, breathe, pulse, beacon, wave, comet, orbit, ripple, sparkle, rainbow, and copies of Gemini's own listening, thinking and replying effects.
- Eight preset colours or any custom colour from a colour wheel, for every rule, battery's fixed colour and Gemini's states. The custom colour's hex code can be copied and pasted into another rule.
- A brightness setting, from 10% to 100%, for every rule and each of Gemini's states.
- A speed setting, from half to twice each pattern's own pace, for every rule and each of Gemini's states.
- Every pattern, including the Gemini ones, is handed to the lights' own controller as a looping effect, the same way stock Gemini does it. The lights animate by themselves instead of the app redrawing them many times a second.
- Three ways to handle several notifications at once:
  - *Newest only* lights the latest for a chosen duration, from 30 seconds to 5 minutes, or until it is dismissed.
  - *Take turns* plays each waiting notification's pattern in turn until it is dismissed.
  - *Split the lights* gives each waiting notification its own section of the lights in its colour, up to four, newest at the top. The sections can breathe, stay solid, brighten in turn (*Spotlight*) or move round the lights (*Rotate*). Breathe and Spotlight move between a dimmest and brightest level you set; Solid and Rotate hold one steady level. A note appears when a setting may let neighbouring colours blend or a dim section look like spill from the next. Its animation speed can be set from half to twice its own pace. It has its own Test on LEDs button. Optionally, each new notification first plays its own rule's pattern once before the sections come back.
- Lights stop when the notification is dismissed.

**Battery**
- Charging gauge, charge-fill or gradient while plugged in, with an automatic red-to-green colour by level or a fixed colour.
- Full-charge display with a configurable timeout.
- Low-battery warning below a threshold you choose.
- Battery sits underneath calls, Gemini, notifications and timers unless moved up the Priority list on the Settings page.

**Gemini**
- Replaces Pixel's own Gemini feedback with a pattern and colour for each of Gemini's listening, thinking and replying states, defaulting to copies of the stock animations. On by default.
- Each state can be switched off, and follows the conditions below or its own, like any rule.
- Gemini shows below calls and above everything else unless moved in the Priority list on the Settings page.
- Gemini broadcasts none of this, so the daemon follows Gemini's own app log, on the phone only.

**Do Not Disturb**
- Lights up to show Do Not Disturb is on, in any pattern, colour, brightness and speed, edited like any rule.
- Six calm patterns of its own: DND sign (the 3 and 9 o'clock LEDs, the bar of the Do Not Disturb icon, and the default), crescent, sleep, snooze, glance and drift.
- Shows for as long as Do Not Disturb is on, or only for the first 10 seconds, 1 minute or 5 minutes.
- An optional flash as Do Not Disturb turns on (a sweep round the lights) and off (the same sweep backwards). It plays over everything, calls included, and whatever it covered carries on after it.
- Follows the face-down and quiet-hours conditions, or its own. The indicator sits at the bottom of the Priority list, underneath everything else, unless moved up.
- Goes dark by itself if the app stops confirming Do Not Disturb is still on, so it can't be left lit.

**Camera**
- An optional recording indicator that lights while you record video on a rear camera, so people being filmed can see the phone is recording. Off by default.
- It lights one LED only, the one furthest from the lenses.
- Four looks made for it: Dot (steady), Blink, Glow and Double beat, in any colour, with brightness (30% to start with) and speed settings.
- The light sits next to the lenses, so it can show in the video as glare or a colour tint, mostly in low light. The Camera tab says so.
- Recording is spotted from its sound: while a rear camera is open, an app recording audio with the camcorder source means video is being recorded. So it only shows for video recorded with sound.
- Android itself mutes the rear lights while video records. The indicator is shown above that mute.
- None of the conditions below apply to it: face down, Do Not Disturb, quiet hours and pocket mode don't hold it back. Pausing everything, or just Camera, keeps it dark.
- It always goes dark when the camera closes, and by itself within 45 seconds if the app stops, so it can't be left lit.

**Conditions**
- Only light when the phone is face down.
- The phone's motion sensors can stop sending readings to apps after hours of use, which only seems to happen on the Android 17 beta releases. Other apps, the camera included, are affected too, and only a restart fixes it. Face-down rules can't light while it lasts, so the app spots it and shows a notification and a card on Home telling you to restart the phone. Both clear once readings return.
- Skip during Do Not Disturb.
- Quiet hours the same every day, different at weekends, or set day by day with any day left out. An overnight window counts for the day it starts on.
- Every rule can follow these defaults, always light, or opt out, and rules can carry their own quiet-hours window.
- Pocket mode, on by default: the lights stay dark in a pocket or bag and come on once the phone is out. Lying face down never counts as a pocket, so face-down rules keep working. It applies to everything and can be turned off on the Settings page.
- Camera in use, on by default: all lights stay dark while any app has a rear camera open, so they don't show in photos or video. The recording indicator still shows. Alerts held back light once the camera closes. With it turned off on the Settings page, other lights can show while the camera is open, though Android still blanks them during recording.
- Pocket mode and Camera in use sit together under Always on the Settings page. They apply to all lights and rules can't override them.
- Priority: the lights show one thing at a time, and a drag-to-reorder list decides which. Whichever is higher is shown. The default order is Incoming calls, During a call, Gemini, Notifications, Timers & progress, Battery, DND. If something higher is hidden by its own conditions, such as a call set to light only face down while the phone is face up, the next one down shows instead.

**Pause**
- A Pause lights tile in Quick Settings keeps the lights dark for a while: everything, or just calls, notifications, battery, Gemini, Do Not Disturb or the camera's recording indicator.
- Pause for 1 hour, 2 hours, until morning (when your quiet hours end, or 07:00) or until you resume. The sheet remembers your last choice.
- While paused, the tile shows what's paused and until when, and a tap on it resumes. Home shows a card with the same details, what still lights, and Resume and Change buttons.
- Notifications that arrive during a pause still queue, and light once it ends if they haven't been dismissed.
- The lights also stay dark by themselves while any app has a rear camera open, so they can't tint photos or video. Alerts held back light once the camera closes. Like pocket mode, this can be switched off on the Settings page.

**Extras**
- Live preview of the lights for every pattern, and a Test on LEDs button in each rule editor. Changing the pattern, colour, brightness or speed while a test plays restarts it with the new look.
- Custom rule lists can be sorted from their header: contacts by first or last name, apps by name, A–Z or Z–A, or left in the order they were added. Each list remembers its own choice.
- Onboarding that connects to the lights, checks permissions and the stock HiLight settings that would otherwise fight for them, and explains the trial. Connecting is a self-ticking checklist: each switch is detected as you flip it, Settings opens at the right row, and a notification follows you there so you can type the pairing code without coming back to the app.
- People updating from a Shizuku-only version get a one-time prompt to switch to the built-in connection, which then keeps itself running across restarts.
- A live debug log on the About page, covering the app and the daemon, with one-tap clear and share. A shared report adds device and permission status, what the daemon is holding and every setting and rule, with contact names left out.
- Settings backup on the About page, with the full version: save every rule and setting to a file you choose, and restore it after a reinstall. The purchase isn't in the file (Google Play restores it), and the connection to the lights is set up again after reinstalling.
- Google Play's own rating sheet, shown at most once every 90 days and only once the app has proved itself: installed for three days, a custom rule saved, the lights switched on ten times, and working. Also offered right after the purchase. Play decides whether it actually appears. A Rate on Google Play row on the About page opens the listing any time.
- A Reset lights button that restarts the daemon, freeing lights stuck on a stale light session without restarting the phone. Waiting notifications and a ringing call light again once it reconnects. The app also checks the lights on unlock and resets automatically if the LEDs don't show what the daemon last sent.
- Optional automation broadcast intents for Tasker, MacroDroid and the Home Assistant Companion App (`command_broadcast_intent`), switched on under Settings. External automations can trigger a custom pattern, colour, brightness, speed and duration (capped at 5 minutes), stop an active automation light, or pause and resume lights. Includes an in-app intent reference with copyable examples and a live test trigger.

## Requirements

- Google Pixel 11 Pro series running Android 17 (API 37). The app targets the rear `LIGHT_TYPE_APPLICATION` LEDs and will find none on other devices.
- Developer options turned on, and Wireless debugging for setup. Android does not let apps drive the rear lights directly, so HiLight Plus pairs once with the phone's own Wireless debugging and uses it to start a small daemon with shell permission that reaches the lights service. After that it reconnects by itself, including after a reboot.
- **To keep working:** Developer options stays on, and so does at least one of **USB debugging** or **Wireless debugging**. The daemon runs under the phone's debugging service, which Android stops when both are off.
  - With USB debugging on, the app switches Wireless debugging off again after each start.
  - With USB debugging off, Wireless debugging stays on. If you turn it off, the lights stop and the app switches it back on to restart them.
  - **Android 17 QPR3 Beta 3 and later:** Android no longer lets apps switch Wireless debugging on or off. The daemon still can, so as the phone shuts down or restarts it switches Wireless debugging on, and the lights start by themselves at the next boot, provided the phone is on a Wi-Fi network where Wireless debugging has been allowed. If it was off, it goes off again once the lights are running (with USB debugging on, as above). If it is off when the daemon needs starting (after a crash, or a restart elsewhere), a card on Home and a notification ask you to turn it on, and the lights start as soon as you do. Keeping Wireless debugging on avoids that card altogether. On earlier releases the app switches it itself, as above.
- **Recommended:** turn on **Disable adb authorization timeout** in Developer options. Android otherwise forgets a pairing that goes unused for 7 days, and the app only uses it to start the daemon, so it can expire unnoticed. The app suggests this after connecting and on the About page, but never changes it itself. If the pairing is lost anyway, a notification and a card on Home say so straight away, while the running daemon keeps the lights going, and lead back to pairing.
- Wi-Fi whenever the daemon needs starting (setup, a reboot, an update), because Wireless debugging only runs on Wi-Fi. Once running, it needs no network. On a Wi-Fi network where Wireless debugging has never been allowed, Android asks first; the app says what to do and carries on once you allow it.
- Or, instead, [Shizuku](https://shizuku.rikka.app/) running, over wireless debugging or root. Supported for anyone who prefers it.
- The stock "Calls from favourites", Gemini feedback and (from Android 17 QPR2) "Messages from favourites" HiLight options turned off, otherwise they and HiLight Plus will try to drive the lights at once. Onboarding checks this for you, and the Notifications page warns if "Messages from favourites" is switched back on.

## Permissions

| Permission | Why |
|---|---|
| Contacts | Tell saved callers and senders from unknown ones, spot starred favourites, match them to your rules, and pick contacts when creating a rule |
| Notification access | Notice incoming calls and calls under way, new notifications and app calls, read a timer's time left or a progress bar's position for rules that show progress, and know when they are dismissed |
| Internet | Connect to the phone's own Wireless debugging over loopback (127.0.0.1) to start the lights daemon. Nothing is sent off the device |
| Local network access | Find the pairing dialog, which Wireless debugging advertises over mDNS on the phone itself |
| Notifications | The setup guide that follows you into Settings and takes the pairing code |
| Run at startup | Start the lights daemon again after a reboot or an app update |
| Write secure settings | Granted by the daemon itself after the first connection, so the app can switch Wireless debugging on for a start (after a reboot, say), and off again straight after when USB debugging is on. From Android 17 QPR3 Beta 3, Android no longer accepts this for Wireless debugging; the daemon switches it instead, as described under Requirements |
| Shizuku (optional) | Talk to the lights daemon over local Binder IPC, for people who start it through Shizuku |

No camera permission is used either: Android tells every app when a camera opens and closes, which is all the app needs to keep the lights dark while a rear camera is in use. No microphone permission is used for the recording indicator: Android tells every app which audio sources are being recorded, anonymised, and the app only checks whether the camcorder source is among them. It never hears any audio. No phone-state or call-log permission is used: calls, cellular or app, ringing or under way, are recognised from the dialer's own call notification. Contacts and notification content never leave the device. The only network activity off the phone is Google Play, for the purchase and the in-app rating sheet; the Wireless debugging connection is to the phone itself. See [PRIVACY_POLICY.md](PRIVACY_POLICY.md) for the full policy.

## How it works

The app has two halves:

- **The app process** hosts the UI, the notification listener and the battery receiver. It resolves each event against your rules and decides colour, pattern and conditions.
- **The daemon** (`HiLightDaemonService`) runs with shell UID. The app starts it itself over Wireless debugging (`WirelessAdb` pairs once, then launches `DaemonMain` through `app_process`, and the daemon hands its binder back through a content provider), or Shizuku starts it as a UserService. Only the app's UID may call it. It talks to `ILightsManager` through reflection and applies live gating for face-down, Do Not Disturb and quiet hours so lights already playing react to changes. Whenever what the lights should show changes, it sends one Android 17 light effect (`setLightEffect`): `RingEffect` samples the pattern over a loop and reduces each LED to at most nine keyframes, since the Pixel lights HAL crashes on larger effects, and turning patterns are built from one LED shifted round the lights. The lights' controller then plays it with no further calls. If the lights service refuses effects, the daemon falls back to pushing frames at roughly 30 per second. While Gemini lights are on, `GeminiWatcher` follows Gemini's log (a `logcat` limited to Gemini's UID, matched on message text since Gemini's tags are obfuscated) and `GeminiLogParser` turns it into listening, thinking, replying or idle, with a time limit on each state so the lights can't be left lit. The app and daemon talk over an AIDL interface.

Face-down detection reads the gravity sensor only while something is waiting to light, so there is no idle sensor cost. Gravity doesn't wake a sleeping phone, so it is paired with the wake-up tilt detector, which fires in the sensor hub when the phone turns and wakes the app to check. If several checks in a row get no gravity reading, the app treats the motion sensors as stalled, which only seems to happen on the Android 17 beta releases, and shows the restart notification and Home card until readings return.

Pocket mode reads the wake-up proximity sensor, also only while something is waiting to light. Covered for a second while not lying flat face down counts as a pocket, and the daemon keeps the lights dark as it does for a rear camera; alerts stay queued. The During a call look is the exception, since a phone held to the ear covers the sensor too. Orientation is only watched while the sensor is covered, so a phone taken from a pocket and put face down lights again.

The recording indicator comes from `VideoRecordingWatcher`, which listens to the audio service's recording callbacks. These report every app's recordings without a permission, and a recording with the camcorder source while a rear camera is open counts as video. Android mutes the rear lights during recording, so the daemon shows the indicator above that mute, and drops it within 45 seconds if the app stops confirming it.

## Building

Standard Android Gradle project. Open in Android Studio or run:

```bash
./gradlew :app:assembleDebug
```

```bash
./gradlew :app:testDebugUnitTest
```

Release builds are minified with R8. There is also a `debugMinified` variant, signed with the debug key, for checking the shrunk app on a device. Keep the `mapping.txt` from each release build for readable crash reports.

Unit tests cover the rule model, JSON round-tripping, contact matching, rule sorting, quiet hours, the pattern renderer, the battery and Split the lights layouts, the conversion of every look into a hardware effect within the keyframe budget, the Gemini log parser, timer and progress-bar readings and the countdown display, the call-state machine, the notification slot tracker, the priority order and the connect-setup guide. Anything that touches the LEDs needs a physical Pixel.

## Pricing

The [Google Play](https://play.google.com/store/apps/details?id=com.mwilky.hilight.plus) build is free for 7 days, then a single one-off purchase unlocks it for good. No subscription. The trial starts the first time HiLight Plus connects to the lights and is recorded in a system setting, so it survives clearing app data.

The source is GPL-3.0 and you are welcome to build and install it yourself. A self-built APK is signed with your own key, so it cannot be updated from Play and does not include the purchase. Buying the Play version is the way to support development.

## Disclaimer

HiLight Plus is provided as is, without warranty of any kind. You use it at your own risk: the developer isn't responsible for any damage to your phone, its LEDs or anything else.

## Licence

GPL-3.0. See [LICENSE](LICENSE).
