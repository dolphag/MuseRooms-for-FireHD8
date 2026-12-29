# Talk only while the device you set is connected

[日本語](ja/phone-gate.md)

This setting lets you start a conversation only while a device you set, such as a phone or tablet, is connected to the Echo Show over Bluetooth. If you take the device with you when you go out, nobody can talk to the Echo Show left at home.

It is off by default. When it is off, you can talk at any time, as before.

## How to set it up

1. In the settings, turn on "Talk only while the device you set is connected". If you have not set a device yet, a screen to choose one opens.
2. If your device is not in the list, press "Bluetooth settings". On the screen that opens, press "Pair new device". The Echo Show is visible to your device only while this screen is open.
3. In your device's Bluetooth settings, choose the Echo Show ("Echo Show 5-…") and pair. Check that both screens show the same number, then press "Pair" on both.
4. Go back to MuseRooms's settings, tap the "Device" row, and choose the device you paired.

The "Device" row shows the name of the device you set and whether it is connected now. If you turn the switch off, the device you set stays. Turn it on again and you can use it without choosing again.

## How it behaves

While the switch is on and the device is not connected, a conversation does not start, whether you say "Hey Muse" or tap the screen. The standby screen shows "The device you set is not connected". If you try to start a conversation, the edge of the screen flashes red once and fades after about a second and a half. If the Echo Show's Bluetooth is off, the app treats the device as not connected.

If the device goes away during a conversation, the conversation ends. The log records `call phone_away`. When the device connects again, you can talk right away.

## Notes

Here, "connected" means that the device's audio (A2DP), media control (AVRCP) or phone call (HFP) profile is connected. None of them can connect without the pairing key. HFP counts only on an Echo Show where it is turned on; LineageOS 18.1 has it off. A plain Bluetooth link (ACL) alone does not count as connected. An ACL link is made before authentication, so another machine copying the device's address could make one. The Echo Show can act as a speaker on the A2DP receiving side, so the device connects to it as an audio device.

So while connected, the sound of music or video on your device may come out of the Echo Show. On Android, you can choose the audio output in the settings for that device. On iPhone and iPad, choose the output again in Control Center. You can also control music playing on the Echo Show through Muse ([bluetooth-music.md](bluetooth-music.md)).

## iPhone calls and notifications

When the device you set is an iPhone, the Echo Show shows the iPhone's incoming calls and notifications. This works whenever a device is set, with the switch on or off. With an Android device, nothing changes.

To use it, turn on "Share System Notifications" for the Echo Show on the iPhone: Settings > Bluetooth > ⓘ next to the Echo Show. MuseRooms receives the iPhone's notifications over Bluetooth LE (Apple Notification Center Service). The iPhone's Bluetooth settings list the Echo Show once, but while it receives them, Notification Center (for example the Batteries widget) may list it twice: once for audio and once for notifications.

### Incoming calls

![An incoming call on the iPhone, beside Muse](images/incoming-call.jpg)

While the iPhone rings, a card shows in the conversation window: the caller's name, and under it "Incoming call on iPhone" with what the iPhone shows under the name, such as the number's area or "mobile". The notification does not include the phone number, so the card does not show it. The card goes away when the call is answered, declined or missed. The × button at its top right puts it away for that call. You answer the call on the iPhone; the Echo Show does not carry its sound.

Taking the call on the Echo Show itself is in the works. It needs a system service, `callaudio`, that is not released yet. Where it is installed, the iPhone also sends the caller's number over the hands-free connection, and the card shows all of it on its own line. For a withheld or unavailable number the card shows the iPhone's words for it, or "Unknown number" when the iPhone gives none. A call made from the iPhone has no notification with a name; with "Sync Contacts" on for the Echo Show in the iPhone's Bluetooth settings, the card takes the name from the iPhone's contacts. Android copies the contacts, and the iPhone's list of recent calls, to the Echo Show when the iPhone connects. They reach Muse only when you allow it ([Contacts and Muse](#contacts-and-muse)). The card also has these buttons:

- While it rings: "Decline" and "Answer".
- During the call: "Mute", "End" and "Use iPhone", which moves the call to the iPhone. The card shows how long you have talked.

While you talk through the Echo Show, the card stays up, so notifications do not show. After the call the card shows its length for 2 seconds.

If Muse has made an "incoming" animation for the room (optional), Muse plays it while the iPhone rings. To have one made, ask Muse, for example "make an incoming-call scene for MuseRooms".

While the iPhone rings, and during the call whether you answered it or made it:

- A conversation with Muse cannot start, and a conversation in progress ends. This keeps the room's microphone from sending the phone call to Muse.
- The iPhone's music pauses, and the Echo Show plays no music. The iPhone sends its ringtone as Bluetooth audio, so the Echo Show mutes it, and it does not show it as music.
- Notifications do not show while it rings. They show during a call on the iPhone.

### Notifications

![The iPhone's notifications over the clock](images/notices.jpg)

A notification shows as a card over the clock, with the app's icon, the title and the first line of the message. Up to two cards show at a time, the newest at the bottom. Each card goes away after 8 seconds, or when you swipe it up.

In the settings, "iPhone notifications" under "Phone" turns off all notifications, or the ones from each app. The apps appear in the list once they have sent a notification.

### History and Muse

MuseRooms keeps a history of the notifications and calls it receives in the app's private storage: the app, the title, the subtitle, the message (up to 500 bytes) and the time. For a call it also keeps whether you answered it (or made it), for how long you talked, on the iPhone or the Echo Show, and the number where the card can show it. For a call in another app, such as LINE, whether you answered may not be known. It keeps them for 7 days, up to 500. "Delete" in "Muse access" under "Phone" in the settings deletes the history, and so does unpairing from Muse.

When Muse wants to read the notifications, for example when you ask "any notifications?", the screen asks you first: "Deny", "Allow once" or "Always allow". You can also answer by voice ("allow", "always allow", "deny", or in Japanese 「許可」「今後も許可」「拒否」). Allowing on the screen asks for the PIN unless the device you set is connected; allowing by voice works only when no PIN is needed then. The history goes to Muse only when you allow it ([security.md](security.md#iphone-notifications)). To go back to being asked after "Always allow", press "Revoke" on "iPhone notifications" in "Muse access" under "Phone" in the settings.

### Call history and Muse

Notifications about a call, also from other apps, count as call history: Muse does not get them with the notifications. MuseRooms tells them by their kind and wording, so a message that mentions a call may be left out of the notifications too.

You can ask Muse things like "who called?", "did I miss a call?" or "when did I last talk with Tanaka?". The screen asks you first, as for the notifications, but with its own "Always allow". Muse gets the time, whether you answered, missed or made the call, the name and the number.

On an Echo Show that has the iPhone's contacts, the iPhone's own list of calls comes with them: up to 100 each of answered, missed and made calls. It is copied when the iPhone connects, and the calls since then come from what the Echo Show kept. On other devices Muse gets only the calls of the last 7 days that the Echo Show kept. To go back to being asked, press "Revoke" on "Call history" in "Muse access".

### Contacts and Muse

On an Echo Show that has the iPhone's contacts (see [Incoming calls](#incoming-calls)), you can ask Muse things like "what is Tanaka's number?" or "whose number is this?". The screen asks you first, and shows what Muse is looking for: "Deny", "Allow once" or "Always allow". Voice and the PIN work as for the history. Muse gets only the names and numbers that match, up to 10 people, and cannot get the whole list. "Always allow" holds for the notifications, the call history and the contacts each by itself. To go back to being asked, press "Revoke" on "Contacts" in "Muse access".

## Connect automatically

If you turn on "Connect automatically" in the settings, the Echo Show tries to connect to the device you set every 30 seconds while it is not connected. This is because an iPhone sometimes does not connect to the Echo Show on its own when you turn Bluetooth back on or come back home. It is off by default.

The Echo Show asks for music (A2DP), and for phone calls (HFP) where they are turned on. It does not ask for the phone's Bluetooth tethering (PAN): that connection would take over from Wi-Fi and use the phone's mobile data.

Android lets only apps built into the system ask other machines to connect. So this feature works only when MuseRooms is installed as a system app. If it is not and you try to turn it on, the app tells you so.

### Install as a system app

[muserooms/echo](https://github.com/muserooms/echo) installs MuseRooms as a system app with its `install-system-app.sh`; see "MuseRooms as a system app" in its [manual steps](https://github.com/muserooms/echo/blob/main/docs/manual.md). It needs a userdebug build that allows `adb root`, such as LineageOS 18.1 for this device, and keeps your settings and pairing. Updates from the app's own update check install as before.

Within Bluetooth range (about the size of a house), the connection does not drop even if the device is in another room.

The name and address of the device you set are stored as Echo Show app settings. They are not removed when you unpair from Muse.
