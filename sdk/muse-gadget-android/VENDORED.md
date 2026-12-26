# Vendored copy

Source: https://github.com/nuitsjp/muse-gadget-android, tag v0.2.0 (commit ae3e6b4), MIT License.
Development-only folders (tools, scripts, upstream, .agents, the Gradle wrapper) were left out.

## Local changes

- `media-rtc/.../RealtimeVoiceCall.kt`: passes `conversation.item.input_audio_transcription.completed`
  to the app as `VoiceCallEvent.UserTranscript`, so the call screen can caption what the user said.
  The Meta reference firmware reads the same event (esp32/components/muse/muse_voice_call_core.c).
- `core/.../GadgetStateStore.kt`: keeps the parsed pairing in memory until the store writes or deletes
  it. Before, every encrypted send re-read and parsed pairing.json (25+ times a second in a call).
