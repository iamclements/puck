# Privacy Policy

**Last updated: 2026-11-29**

Puck is a remote control for Apple TV. This page explains what data it
handles, in plain terms, because that's what a privacy policy is actually
for — not because a form requires one.

## What Puck collects

Nothing. Puck has no account, no sign-in, no analytics, and no crash
reporting that leaves your device. There is no server Puck talks to that
collects anything about you or how you use the app.

## What Puck stores, and where

Everything below is kept on your phone, in storage private to the app. None of
it is sent to any server Puck controls, because there is no such server.
The app turns off Android's cloud backup and device-to-device transfer.

- **Pairing credentials** for each Apple TV are **encrypted** with a key held in
  the Android Keystore (non-extractable on most devices). The app doesn't send
  the credentials themselves anywhere; it uses them to prove who it is to your
  Apple TV.
- **Details about your Apple TVs are not encrypted:** each TV's name (including
  one you give it), network address and port, model code, device identifier and
  when you last used it. They let Puck show your list and reconnect.
- **Your settings, and which TV each widget and Quick Settings tile opens,** are
  not encrypted either.
- **Launcher shortcuts** hand Android the names of your recently used TVs, so
  your home screen app can show them.
- **App icons** that Puck has downloaded are cached, along with a note of which
  apps had none.

## Network activity

- **Remote control stays on your local network.** Discovering and controlling
  your Apple TV happens directly between your phone and the TV.
- **App icons come from Apple over the internet.** The Apple TV sends only each
  app's name and bundle identifier, so to show icons Puck asks Apple's public
  iTunes Search API, then downloads the image from Apple.
  - Each lookup sends the app's **bundle identifier** or, if that finds nothing,
    its **name**, plus your **phone's region** (for example, `US`) to search the
    right App Store. If that store has no match, Puck also asks the US store.
  - This means **Apple can see which third-party apps are installed on your
    Apple TV**. Results are cached, so Puck normally asks about each app once.
    It asks again if a request fails, the cache is cleared or an update changes
    how lookups work.
  - As with any internet connection, Apple also sees your IP address. Puck
    identifies itself only as `Puck`, not with your phone model or Android
    version. It adds no account or device identifier.
  - Apple's built-in tvOS apps, such as Settings and Music, aren't looked up.
    Their icons come with Puck.
- **Check for updates** asks GitHub's public API which versions of Puck have
  been released. It happens **only when you tap it**, never in the background.
  GitHub sees your IP address and that the request came from `Puck`; Puck sends
  no information about you, your phone or your Apple TVs. If there's a newer
  version, tapping again opens its page in your browser. Puck doesn't download
  or install updates. The option is hidden if Google Play or an F-Droid app
  installed Puck.
- **Report a problem** opens a new GitHub issue in your browser, filled in with
  the Puck version, your Android version, your phone model and your Apple TV
  model codes. It doesn't include TV names, addresses or pairing data. GitHub
  receives that text when the page opens. Nothing is published until you submit
  the issue.
- The **Privacy policy** and **Source code** links in Settings open GitHub in
  your browser.

## Notifications and your lock screen

- The **media notification** shows what's playing, including on your lock
  screen if your phone's settings allow it.
- The **keyboard notification** appears when the Apple TV asks for text. It
  names the TV but never shows what's already typed there. You can reply from
  it without unlocking, so **anyone holding your phone can type on the TV**
  while it's showing. To prevent that, turn on **Unlock to type** in Puck's
  settings (Android 12 and later), or turn off the "keyboard" notifications for
  Puck in Android's settings.

## Permissions

| Permission | Why |
|---|---|
| Internet, network/Wi-Fi state | Talk to your Apple TV on the local network, download app icons from Apple, and check for updates when you ask |
| Local network (Android 17+) | Lets Puck reach your Apple TV on your Wi-Fi; no location access |
| Notifications | The now-playing media notification and the keyboard reply prompt |
| Foreground service (media playback) | Keeps the connection to your Apple TV alive while the now-playing notification is shown. Puck disconnects after ten minutes off screen with nothing playing |

## Third-party services

Apple (for app icons) and GitHub (when you check for updates or open one of the
links above) are described under Network activity. Puck has no ad networks and no analytics
SDKs.

## Changes to this policy

If what Puck collects or sends ever changes, this file changes with it, and
the "last updated" date above will move. The history of this file is public
in this repository's commits.

## Contact

Questions about this policy, or a privacy concern to report, are both
welcome as a [GitHub issue](../../issues).
