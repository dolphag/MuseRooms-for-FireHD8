# How to use it

[日本語](ja/user-guide.md)

A guide for people who use the Echo Show. For installing and pairing, see [install.md](install.md). To make it a dedicated machine, see [kiosk.md](kiosk.md).

## Getting started

The first time the app starts, the screen guides you through the setup.

1. Register the SDK token. Enter it on the screen, or send it from a computer with `scripts/set-sdk-token.sh`.
2. Connect to the Muse app on your phone. Press "Start" on the screen, then add this device in the Muse app.
3. Choose a passcode (4 to 8 digits) for opening the settings. If you choose "Later", you can set it under "Passcode" in the settings.

When an update adds setup items, the app shows only the new items once after the update.

## Talking to Muse

There are three ways to start a conversation:

- Say "Hey Muse"
- Tap Muse on the screen
- Tap the talk card on the right (the card that shows the last conversation)

After "Hey Muse" you only hear a short sound, so you can keep talking without a pause. The connect sound plays when Muse starts thinking and the conversation screen opens. When you start with a tap, the connect sound plays right away.

If you say only a set phrase after "Hey Muse", such as "next track" or "show the weather forecast", the app does just that without opening a conversation. For details, see [quick-actions.md](quick-actions.md).

To end a conversation, say only a word such as "bye" or "that's all", or press the red phone button. If you stay silent, it ends on its own after a while. The silence is counted from when Muse finishes speaking. You can choose how long it waits with "Hang up after silence" in the settings: Short, Standard or Long.

With "Call mode" in the settings, you can choose to talk with voice only or to use video too.

## The button on top of the device

Use the mic button on top of the device like this:

| Action | What happens |
| --- | --- |
| Short press | The screen sleeps. While it sleeps, it does not listen for "Hey Muse". Press again or tap the screen to wake it. |
| Long press | Turns the mic off. The edge of the screen flashes red once. Long press again to turn it back on. |

While the mic is off, you cannot use "Hey Muse" or tap to talk. If you try to talk, "Hold to turn the mic on" shows at the button's position. For details, see [top-button.md](top-button.md).

## Standby screen

The standby screen has three positions. Swipe sideways or tap beside Muse to move between them.

| Position | What shows |
| --- | --- |
| Left | Widgets. Muse moves to the right. |
| Center | Muse only |
| Right | The talk card. It shows the end of the last conversation. |

After one minute with no use, the screen goes back to its usual position. If there is no use for the time set in "Auto sleep" in the settings, the screen sleeps.

Tap the Muse mark at the top left to open the settings. When "the device you set" is not connected, the app asks for the passcode. You set the passcode under "Passcode" in "Connection" in the settings. Until you set it, anyone can open the settings, so set it first ([security.md](security.md)).

## Muse's room (videos)

The background of the standby screen is a video that Muse made. Muse is in a room, and the video changes with the state of the conversation (listening, thinking, speaking). At night (6 p.m. to 6 a.m.), the night video plays if there is one.

### Have Muse make it

While there is no room yet, an empty white room shows, with Muse's avatar as a circle in the middle and "Ask Muse to "make a room in Muse Rooms"." below it. The empty room slides left and right like Muse's rooms.

Ask Muse something like "Make a room in Muse Rooms" (in Japanese, 「Muse Roomsに部屋を作って」); in front of the device, "Make the room" works too. Muse receives instructions on how to make it from the device. It first makes a picture of the room alone and one with Muse in it and talks them over with you; once you agree, it makes the videos. For example, the two pictures can look like this:

![An example of the room alone](images/room-example-empty.png)

![An example of the room with Muse in it](images/room-example-with-muse.png)

 The device tells Muse the screen size, so you do not need to.

Before Muse starts, it asks what kind of room and mood you want. Then it sums up the plan and asks "Is this OK?". When you agree, it starts generating. It does the same when it remakes videos.

In every video, Muse puts these three things above everything else. If a video misses even one, Muse makes it again.

- Muse is the same size as in the usual loop
- The full view of the background matches the reference framing (the room does not shift or zoom in)
- Muse's design (shape, face, colors, clothes) is the same

The room is made over several rounds.

1. The first round makes six daytime videos: the usual loop, connecting, listening, thinking, speaking and sleeping.
2. In later rounds, Muse makes night videos and short moves such as waving or jumping when you ask. Each round can make up to six videos.

You can also have Muse make a video for while music plays. Ask for whichever you like: Muse listening to music, or Muse as a DJ (for example, "Make a video of you listening to music" or "Make a video of you DJing"). If you do not say which, Muse asks. Either way, Muse saves it under the name `music`. If this video exists, it loops on the standby screen while music from your phone plays on the Echo Show. If not, the usual loop plays.

To go back to no room, ask "Delete the room". The avatar in the middle shows again.

### Video generation has a limit

Generating videos uses a lot of your Muse usage quota (tokens). As a rough guide, you can make a round of six videos about twice a week. Remaking videos uses the same quota, so sort out what you want before you ask.

If you choose "Half (scaled up)" for "Room video generation size" in the settings, Muse makes videos at half the width and height, and the device shows them at twice the size. The picture is a little rougher, but it uses less quota. The default is "Full". The new size applies to videos made after you change it.

### Fix shifts by remaking the video

If the room's position or Muse's size shifts between videos, the screen jumps when the video changes. The device does not fix shifts. It uses the generated videos as they are, and it does not cut the character out and composite it onto a background.

If you notice a shift, tell Muse which video is off and how, and have Muse remake it.

- "In the listening video, the room is a little too low. Remake it to match the first frame of the usual loop."
- "In the speaking video, Muse is too big. Make it the same size as in the usual loop."

## Widgets

Widgets are small panels that Muse makes and shows on the left of the standby screen. Use them for today's weather, your schedule, a news summary and so on.

Ask Muse something like "Make a weather widget" or "Show my schedule every morning from 7 to 9". Several widgets are stacked on top of each other. Swipe a card up or down to switch, and the dots beside the card show which one you are on.

- A widget can show only during set hours, or show right now for a while.
- If you ask Muse to "make a note", a short note stays at the front on the left. It stays until you delete it.
- For things you want rebuilt every day, such as a morning news summary, use notices ([notices.md](notices.md)). At a set time, the device asks Muse to rebuild it.

### Allowing network access

By default, a widget page cannot talk to anything outside. If a page needs to fetch data itself, Muse requests the hosts it needs. A dialog then shows on the screen. Choose to allow or deny.

- Permission is per widget.
- The app does not ask during a call. It asks after the call ends.
- You can change it later in "Widget network access" in the settings. You can also turn on a host there that you denied by mistake.

For details, see [widgets.md](widgets.md).

## Music over Bluetooth

When you play music from a phone or tablet to the Echo Show over Bluetooth, a now-playing card shows on the standby screen. When playback starts or the track changes, the card shows at the front on the left for 15 seconds. After that, the room picture goes back to the center, and the track name and artist show in the strip at the bottom of the screen. Tap the strip to show the card again.

- Use the previous, play/pause and next buttons.
- The button at the top right of the card switches to the playlist. Press a track to play it.
- You can also ask Muse, for example "Play the next track", "What's this song?" or "Show the playlist".

For details, see [bluetooth-music.md](bluetooth-music.md).

## Talk only while the device you set is connected

If you turn on this switch in the settings, you can start a conversation only while the phone or tablet you set is connected over Bluetooth. If you take the device with you when you go out, nobody can talk to the Echo Show left at home.

If you try to start a conversation while the device is away, the edge of the screen flashes red once, and "The device you set is not connected" shows on the standby screen. For details, see [phone-gate.md](phone-gate.md).

## Other things you can ask Muse

- "Turn the volume down", "Make the screen brighter": changes the volume and brightness.
- "Show me Spaces", "Open YouTube", "Open the browser": opens the in-app browser (WebView) full screen. If no site is named, it opens muse.ai. Tap the address field in the top bar to enter an address or words to search (if it is not an address, it searches Google). Muse can also read the open page, press links and buttons, type in search fields, scroll and go back to the previous page (for example, "Hey Muse, summarize this page" or "Open the top article"). What Muse does shows on the screen as it happens. While Muse is in control, a blue frame shows around the page and you cannot touch the page. To use it yourself, press "Take over" in the bar or press the back key. During that time Muse cannot control the page (it can still read it). To hand it back, press "Let Muse do it". If Muse does nothing for 45 seconds, you get control again. The device's keyboard has only Latin letters, so to search in Japanese, ask Muse, for example "Hey Muse, search for the weather in Tokyo". The button on the left goes back to the previous page. The full-screen button on videos also works. To close it, ask Muse to "close it" or press the close button at the top right.

## Troubleshooting

| What shows | Meaning and what to do |
| --- | --- |
| "The device you set is not connected" | Check the Bluetooth of the device you set. |
| "Can't reach Muse (tap to reconnect)" | The connection to Muse is lost. It reconnects on its own when Wi-Fi comes back. Tap to try to reconnect right away. |
| The Muse mark at the top left is gray | Not connected to Muse. |
| The mark at the top left has a slash | The mic is off. Long press the top button to turn it back on. |

For security and privacy, see [security.md](security.md).
