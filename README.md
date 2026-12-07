# Vrc-Monitor

A small desktop app (Java / Swing) that watches your VRChat friends and logs the instances (world rooms) people are in.

- **Friend monitor** – add friends and see whether each is *online* (in-game), *active* (website/app only) or *offline*. You get a desktop notification when someone comes online.
- **Instance log (you)** – records every world instance you join, with a link to launch it.
- **Instance log (friends)** – tick "track" on a friend, or click their "instances" button, to log where they go.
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

`version.txt` holds the current version (`MAJOR.MINOR.PATCH`). A plain build does **not** change it. To bump it as part of a build:

```
build.bat patch     (./build.sh patch)   2.0.9 -> 2.0.10
build.bat minor     (./build.sh minor)   2.0.9 -> 2.1.0
build.bat major     (./build.sh major)   2.0.9 -> 3.0.0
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
| `MainWindow.java` | The main window: friends table, your instance log, tray icon, and the background polling that keeps them up to date. |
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
| `AppPaths.java` | Where the save files live. |
| `Json.java` | Small null-safe JSON helpers. |

**Look and feel**

| File | Role |
|---|---|
| `Theme.java` | Colours, fonts and the FlatLaf dark theme setup. |
| `StatusCellRenderer.java` | The coloured status dot in the friends table. |
| `InstanceLogHtml.java` | Builds the HTML table used by the instance logs. |
| `Notifier.java` | Desktop notifications (Windows toast, macOS, Linux `notify-send`). |

**How it fits together:** the live WebSocket tells the app instantly when a friend changes status or moves; a slower poll (default every 60 s for status, 20 s for tracked friends and for you) covers anything the socket misses. Both go through the same code in `MainWindow`, so a status change is only ever announced once.

## Libraries

[OkHttp](https://square.github.io/okhttp/) (HTTP + WebSocket), [Gson](https://github.com/google/gson) (JSON), [FlatLaf](https://www.formdev.com/flatlaf/) (look and feel). Versions are pinned in `deps.txt`.
