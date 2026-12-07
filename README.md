# Vrc-Monitor

A small desktop app (Java / Swing) that watches your VRChat friends and logs the instances (world rooms) people are in.

- **Friend dashboard** – cards for each friend with a big status badge (*In-game*, *Active*, *Offline*), summary tiles (click one to filter), search, filter and sort. You get a desktop notification when someone comes online.
- **My instances** – records every world instance you join, with a link to launch it.
- **Friend instances** – use a card's `···` menu to track a friend, or open their instance history.
- **Tidy by default** – settings, the activity log, check-now and exit live in the `···` menu at the top right.
- Runs in the system tray; closing the window hides it there.

> Uses the unofficial VRChat API. Use at your own risk and keep poll intervals reasonable.

## Run it

You need **Java 11+** (a **JDK** to build). Get one from <https://adoptium.net/>.

| | Windows | Linux / macOS |
|---|---|---|
| Build | `build.bat` | `./build.sh` |
| Run | `run.bat` | `./run.sh` |

The build downloads the libraries listed in `deps.txt` into `lib/` (first time only) and produces one runnable jar in `target/`. You can also run it yourself: `java -jar target/vrchat-monitor-<version>.jar`.

### Versions

`version.txt` holds the current version (`MAJOR.MINOR.PATCH`). Every build bumps the patch number and writes it back **only if the build succeeds**:

```
build.bat           (./build.sh)         2.0.9 -> 2.0.10
build.bat minor     (./build.sh minor)   2.0.9 -> 2.1.0
build.bat major     (./build.sh major)   2.0.9 -> 3.0.0
build.bat none      (./build.sh none)    rebuild 2.0.9 without bumping
```

### Windows installer (optional)

`package.bat` turns the jar into an installer with `jpackage` (JDK 16+, plus [WiX v3](https://github.com/wixtoolset/wix3/releases) for the `.exe`; without WiX you get a portable app folder instead).

## Where things are saved

Everything lives in `~/VRChatMonitor/` (on Windows: `C:\Users\<you>\VRChatMonitor\`):

| File | Contents |
|---|---|
| `vrchat_auth.json` | the login session, so you do not sign in every time |
| `vrchat_credentials.json` | your username only (the password is never stored) |
| `monitored_users.json` | the friends you watch |
| `settings.json` | check intervals and the notification switch |
| `self_instances.json` | your instance history |
| `user_instances_<id>.json` | one friend's instance history |

Delete `vrchat_auth.json` to force a fresh sign-in.

## What does what

All code is in `src/vrcmonitor/`.

**Start-up and screens**

| File | Role |
|---|---|
| `VRChatMonitor.java` | `main()`. Opens the login window, then the main window. |
| `LoginWindow.java` | Sign-in screen: username/password, 2FA prompt, resumes a saved session. |
| `MainWindow.java` | The main window: header, friend dashboard, your instance log, tray icon, and the background polling that keeps them up to date. |
| `AddFriendDialog.java` | The "+ Add friend" dialog (search by name or enter an ID). |
| `SettingsDialog.java` | The settings dialog (intervals, notifications). |
| `UserInstanceWindow.java` | Popout showing one friend's instance history. |

**Talking to VRChat**

| File | Role |
|---|---|
| `VRChatApiClient.java` | The HTTP API: login, 2FA, get yourself, get/search users. Keeps the session cookies. |
| `ApiException.java` | An HTTP error from the API (`isAuthError()` means the session is no longer valid). |
| `VRChatPipeline.java` | The live WebSocket feed (friend online / offline / moved). Reconnects automatically. |

**Data and storage**

| File | Role |
|---|---|
| `MonitoredUser.java` | A friend you watch and their last known status. |
| `InstanceRecord.java` | One world instance that someone was seen in. |
| `InstanceHistory.java` | A saved, duplicate-free list of `InstanceRecord`s. |
| `UserInstanceTracker.java` | Per-friend tracking state (history, on/off, popout window). |
| `Settings.java` | The user's options, saved to `settings.json`. |
| `AppPaths.java` | Where the save files live. |
| `Json.java` | Small null-safe JSON helpers. |

**Look and feel**

| File | Role |
|---|---|
| `Theme.java` | Colours, fonts and the FlatLaf dark theme setup. |
| `Ui.java` | Shared widgets: rounded panels, status pills, avatars, frosted-glass buttons, the Friends / My instances switch. |
| `Glass.java` | The frosted-glass window background: snapshots and blurs the desktop behind the window, then tints it. |
| `FriendCard.java` | One friend's card and its `···` menu. |
| `StatCard.java` | The summary tiles (In-game / Active / Offline / You). |
| `CardGrid.java` | The wrapping grid the friend cards sit in. |
| `InstanceLogHtml.java` | Builds the HTML table used by the instance logs. |
| `Notifier.java` | Desktop notifications (Windows toast, macOS, Linux `notify-send`). |

**How it fits together:** the live WebSocket tells the app instantly when a friend changes status or moves; a slower poll (default every 60 s for status, 20 s for tracked friends and for you) covers anything the socket misses. Both go through the same code in `MainWindow`, so a status change is only ever announced once.

## Libraries

[OkHttp](https://square.github.io/okhttp/) (HTTP + WebSocket), [Gson](https://github.com/google/gson) (JSON), [FlatLaf](https://www.formdev.com/flatlaf/) (look and feel). Versions are pinned in `deps.txt`.
