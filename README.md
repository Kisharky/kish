# Kish

An Android phone and Galaxy Watch app that puts your own [Hermes Agent](https://github.com/NousResearch/hermes-agent) on Ray-Ban Meta glasses.
Say "Hey Kish", ask, and hear the answer. No server of ours in between: the phone talks straight to your Hermes.

- **Hands-free.** The wake phrase is heard on the phone itself and works with the screen off.
- **Live voice.** GPT-Live through Hermes, using the ChatGPT sign-in (or key) already set up there.
- **It sees what you see.** "What am I looking at?", "read this", "idu enu?" take a photo with the glasses and ask Hermes.
- **Modes.** Translator, game, cooking, interview practice, coding, workout, tour guide, focus.
- **Memory.** See, correct and delete what Hermes remembers about you.
- **Errands.** Calls and texts your contacts after reading back who and what, finds trips and bookings and leaves the page on
  your phone to pay, names the song that's playing, watches for your bus, and remembers where you left your keys.
- **Screens.** Plays and shows things on your Windows laptop, your monitor or both ([Kish for PC](pc-helper)), on an Android
  TV or Google TV, and switches the TV to your console.
- **On the watch.** Answers land on a Galaxy Watch or other Wear OS watch, with a talk button, quiet questions, and Send or Cancel for
  calls and texts ([how to install](watch-installer)). Hold the microphone button, or shake your wrist twice, and the glasses listen
  to you, to someone talking to you, or to a sound, and answer when you let go or go quiet.
- **On the phone.** Timers, music and directions.
- **Your model.** Pick any model your Hermes offers, only for Kish.
- **Languages.** Bengaluru mix (Kannada + English), Kannada, English, Hindi + English, or whatever you speak.

## Install

1. Download `Kish.apk` from the [latest release](../../releases/latest) and open it on the phone (Android 14 or newer).
2. Enter your Hermes address and sign in. The password is only typed in your browser.
3. In **Devices**, connect the glasses and allow the camera (needs Developer Mode in the Meta AI app).
4. Turn on **Hands-free** in Devices.
5. For the watch, unzip `Kish-for-Watch.zip` from the same release and follow [these steps](watch-installer).

That is needed only once. New versions pop up in Kish on the phone and on the watch, and **Update** installs them.

Hermes needs v1.1.0 or newer with voice chat set to GPT-Live. After restarting the phone, open the app once: Android
doesn't let an app start the microphone by itself.

## What it can and can't do by voice

Hermes gets web search and its own memory only: it can't run commands or open files. Calls and texts are made by the phone and only
after you say yes (or tap Send or Call on the watch) to the exact person and words. Kish doesn't pay for or confirm bookings, and can't make emergency calls.
What you saw is kept as words, encrypted on the phone, and never as photos. The sign-in is encrypted on the phone; conversations aren't saved by the app.

## How it's tested

Every push runs `.github/workflows/kish.yml`: the app's client against a real Hermes, then the whole app on an
Android emulator, which hears the wake phrase from a recording and holds a real WebRTC call with a scripted voice
(`android/tools/e2e`). The watch app runs on a simulated watch next to the simulated phone, over a plain
connection. Both apps also update themselves to a newer version there. Not covered: a real watch and Google's phone-to-watch link, real glasses, Bluetooth sound, the glasses' camera, and a real TV.

If everything passes and something in the apps changed, that build becomes a release, which is what the Update button installs.

## Thanks

The screens, glasses camera and TV remote began as part of [Ronie Go](https://github.com/raunakpatil/smart-glasses-ai-agent) by Raunak Patil (MIT). The voice messages follow Hermes Agent (MIT).
Sounds are named on the phone with YAMNet (Google, Apache 2.0). Kannada on the watch uses Noto Sans (SIL OFL).
