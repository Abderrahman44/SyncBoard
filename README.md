<p align="center">
  <img src="branding/tile.svg" width="96" alt="SyncBoard icon">
</p>

<h1 align="center">SyncBoard</h1>

<p align="center">
  A shared whiteboard that syncs live across students' own devices over the local Wi-Fi.<br>
  No account, no internet, no server. Android · iOS · Windows · Linux · macOS, built with Kotlin Multiplatform and Compose.
</p>

---

## Contents

1. [What SyncBoard is](#1-what-syncboard-is)
2. [Video demo](#2-video-demo)
3. [Try it in 5 minutes (prebuilt installers)](#3-try-it-in-5-minutes-prebuilt-installers)
4. [Build and run from source](#4-build-and-run-from-source)
5. [Feature tour: how to try each key feature](#5-feature-tour-how-to-try-each-key-feature)
6. [Troubleshooting](#6-troubleshooting)
7. [Architecture](#7-architecture)
8. [Running tests](#8-running-tests)
9. [License](#9-license)

---

## 1. What SyncBoard is

Before exams, a friend taught our group on a digital whiteboard on his phone. We crowded around one
screen, and when there were too many of us he recorded his screen instead, so nobody could interact.

SyncBoard fixes this. One device **hosts** a board, and everyone else on the same Wi-Fi **joins** it
from their own phone, tablet or laptop. Each stroke appears on every screen as it is drawn, and
students can reply on the same board when the host allows it.

| Feature | What it does |
|---|---|
| Live board | Pen, highlighter, eraser, laser, shapes, frames, undo/redo, pan and zoom, synced in real time |
| Rich content | Images (camera or files), sounds (MP3/WAV), LaTeX formulas, function graphs |
| Local-network sessions | Hosts are found automatically (mDNS); joining by QR code or by typing an IP also works; optional PIN |
| Offline-first | Boards are saved on the device (SQLite). A student who drops off reconnects and catches up |
| Quiz | Import a CSV of multiple-choice questions, run a live quiz match with a leaderboard |
| Draw & Guess | A multiplayer drawing game with built-in decks of words |
| AI agents (MCP) | On desktop, AI agents (Claude Code, Codex, …) can draw formulas, graphs and shapes on the open board |

**Stack:** Kotlin 2.4.20 · Compose Multiplatform 1.12 · Ktor 3 (WebSockets) · SQLDelight 2 ·
JmDNS · Kotlin MCP SDK. One shared module holds the UI and logic for all platforms.

---

## 2. Video demo

The videos show the full flow on real devices: hosting, joining, live drawing, quiz, game and AI.

| Platform | Video | What it shows |
|---|---|---|
| 📱 Mobile (Android + iOS) | **[▶ Watch the mobile demo](https://drive.google.com/file/d/1fK4Zm2witS-5oiav4kV5GwxwrNRSabAe/view?usp=drive_link)** | Host a session on a phone, students join by QR and from the Wi-Fi list, live drawing on all screens, images and sound, quiz match, Draw & Guess |
| 🖥️ Desktop (Windows / Linux) | **[▶ Watch the desktop demo](https://drive.google.com/file/d/1K4dW7RGEWg4D9_DkrvMIjyd7c4JWyrco/view?usp=drive_link)** | Teacher hosts from a laptop, phones join, LaTeX and graphs, quiz import from CSV, an AI agent drawing on the board through MCP |

> If you can't set up two devices on the same Wi-Fi, the videos are the fastest way to see live sync.

---

## 3. Try it in 5 minutes (prebuilt installers)

Prebuilt installers for version **1.0.1** are attached to the GitHub Release:
**[Releases → v1.0.1](https://github.com/Abderrahman44/SyncBoard/releases/tag/v1.0.1)**

| Platform | File | Install |
|---|---|---|
| Android 7.0+ | `SyncBoard-android.apk` | Open the APK on the phone and allow **Install unknown apps** for the app you opened it with, or `adb install SyncBoard-android.apk` |
| Windows 10/11 (x64) | `org.abdat.syncboard-1.0.1.msi` | Run the MSI. It is unsigned, so SmartScreen warns: **More info → Run anyway** |
| Ubuntu / Debian (x64) | `org.abdat.syncboard_1.0.1_amd64.deb` | `sudo apt install ./org.abdat.syncboard_1.0.1_amd64.deb` |
| Fedora / RHEL (x64) | `org.abdat.syncboard-1.0.1-1.x86_64.rpm` | `sudo dnf install ./org.abdat.syncboard-1.0.1-1.x86_64.rpm` |
| iOS Simulator (Mac) | `SyncBoard-ios-simulator.zip` | See [iOS](#ios) below |
| macOS | (none) | Build from source: [Desktop](#desktop-windows-linux-macos) |

After installing, open **SyncBoard** from the app list / start menu. On Linux the app is listed as
`org.abdat.syncboard` and installed under `/opt/org.abdat.syncboard/`.

The desktop installers include their own Java runtime, so you don't need to install Java.

### Minimum setup to see live sync

You need **two devices on the same Wi-Fi network**, for example a laptop running the desktop app and
a phone running the Android app. Then follow [5.1 Host and join a session](#51-host-and-join-a-session).

**Only one computer?** Host on the desktop app and join from an Android emulator on the same machine:
in the emulator choose **Join → Type IP** and enter `10.0.2.2:8080` (`10.0.2.2` is the emulator's
address for the host computer). Automatic discovery doesn't cross the emulator's virtual network,
but typing the IP does.

---

## 4. Build and run from source

### Prerequisites

| Tool | Version | Needed for |
|---|---|---|
| Git | any | cloning |
| JDK | **17** (Temurin recommended) | all targets: Gradle runs on it |
| Android Studio | latest stable (must support AGP 9.1) | Android; recommended IDE for everything |
| Android SDK | Platform **37** (compileSdk/targetSdk 37, minSdk 24) | Android |
| Xcode | **26.4** (iOS deployment target 18.2) | iOS, **macOS only** |

Gradle itself is downloaded by the wrapper (`./gradlew`), so you don't install it. The first build
downloads dependencies and the Kotlin/Native toolchain, which takes several minutes.

```bash
git clone https://github.com/Abderrahman44/SyncBoard.git
cd SyncBoard
```

If Android Studio doesn't create `local.properties` for you, create it with the path to your Android SDK:

```properties
sdk.dir=/path/to/Android/Sdk
```

Desktop-only builds don't need the Android SDK, but Gradle configures the Android module too, so it
is simplest to install it anyway.

### Android

**From Android Studio:** open the project folder, wait for Gradle sync, select the **androidApp**
run configuration and a device or emulator, then press **Run ▶**.

**From the command line:**

```bash
./gradlew :androidApp:assembleDebug
adb install -r androidApp/build/outputs/apk/debug/androidApp-debug.apk
```

On a physical phone, enable **Developer options → USB debugging** first. The app needs Wi-Fi and the
local network permission, which it asks for when you first host or join.

### Desktop (Windows, Linux, macOS)

```bash
./gradlew :desktopApp:run            # run the app
./gradlew :desktopApp:hotRun --auto  # run with Compose hot reload (development)
```

On Windows, use `gradlew.bat` instead of `./gradlew`.

To build a native installer, run on the **same OS** you're packaging for (installers can't be cross-built):

| OS | Command | Output |
|---|---|---|
| Windows | `gradlew.bat :desktopApp:packageMsi` | `desktopApp/build/compose/binaries/main/msi/` |
| Ubuntu/Debian | `./gradlew :desktopApp:packageDeb` | `desktopApp/build/compose/binaries/main/deb/` |
| Fedora (needs `rpm-build`) | `./gradlew :desktopApp:packageRpm` | `desktopApp/build/compose/binaries/main/rpm/` |
| macOS | `./gradlew :desktopApp:packageDmg` | `desktopApp/build/compose/binaries/main/dmg/` |

### iOS

iOS builds need a Mac with Xcode. There are two ways to run the app.

**A. Prebuilt simulator app (no build needed)**

1. Download `SyncBoard-ios-simulator.zip` from the release and unzip it to get `SyncBoard.app`.
   It is built for the **arm64 iOS Simulator** (Apple Silicon Macs) and is unsigned.
2. Boot a simulator and install it:

   ```bash
   open -a Simulator
   xcrun simctl install booted SyncBoard.app
   ```

   You can also drag `SyncBoard.app` onto the running simulator window. Then tap the **SyncBoard** icon on the simulator's home screen.

**B. Build from source in Xcode**

1. Open `iosApp/iosApp.xcodeproj` in Xcode 26.4.
2. Pick an iPhone simulator (or your iPhone) as the run destination.
3. Press **Run ▶**. Xcode's build phase calls Gradle to compile the Kotlin framework, so the first
   build is slow.
4. **Real iPhone:** under **Signing & Capabilities**, select your Team (a free Apple ID works; the
   build then expires after 7 days) and change the bundle identifier to something unique.

On first host/join, iOS asks for **Local Network** access, and for the **Camera** when you scan a QR
code. Allow both, or discovery and QR joining won't work. A simulator shares the Mac's network, so it
can join a session hosted by a phone or desktop on the same Wi-Fi.

> Without a Mac, CI builds the simulator app: **Actions → iOS build → Run workflow**. Its artifact
> `SyncBoard-ios-simulator` is the same zip as above.

---

## 5. Feature tour: how to try each key feature

Use two devices on the same Wi-Fi: **Host** (for example a laptop) and **Student** (for example a phone).
Each step says what you should see.

### 5.0 First launch

Open the app. The first-launch screen offers:

- **New board**: draw offline; the board is saved on this device.
- **Open the sample board**: a kinematics board with formulas and a graph. Open this first to see what a board can hold.
- **Find my class**: look for sessions on this Wi-Fi.
- **Play Draw & Guess**: the game with built-in decks.

### 5.1 Host and join a session

**On the Host:**

1. On Home, open **Host a session**.
2. Choose **Draw**, give the session a name (for example `Physics 2B`), and pick a saved board or a new one.
3. Optional: turn on **Require a PIN** (students type it to join; it is never in the QR code)
   and **Students can draw**.
4. Press **Start session**. The board opens, showing the QR code and `Others join at <ip>:8080`.

**On the Student**, use any of these three ways to join:

| Way | Steps |
|---|---|
| Automatic discovery | **Join**: the session appears under **Found on this Wi-Fi** within a few seconds; tap it |
| QR code | **Join → Scan QR** and point the camera at the host's screen |
| Manual IP | **Join → Type IP**, enter the address shown by the host, for example `192.168.1.24:8080` |

If the host set a PIN, enter it.

✅ **Expected:** the student sees the host's board, and the host's **People** count goes up.

### 5.2 Live drawing

1. On the Host, pick **Pen** and draw.
   ✅ The stroke appears on the Student's screen as it is drawn, not after the pen lifts.
2. Try **Highlighter**, **Eraser**, **Shape**, **Laser** (a temporary pointer), **Undo/Redo**.
3. If **Students can draw** is on, draw on the Student.
   ✅ The Host sees it too.
4. On the Student, pan or zoom, then tap **Follow host**.
   ✅ The view snaps back to the host's view and keeps following it.

### 5.3 Images, sound, LaTeX and graphs

On the Host, open **Insert**:

- **Image → Photo / Camera / From files**: the image appears on every board.
- **Sound** (MP3 or WAV): a sound clip students can play on their own device.
- **LaTeX / Formula**: type for example `\int_0^1 x^2\,dx = \frac{1}{3}`.
- **Graph**: enter a function like `sin(x) * exp(-0.2*x)`.

✅ Each inserted item appears on every connected device where the host is looking.

### 5.4 Offline and reconnect

1. With a session running, turn off Wi-Fi on the Student.
   ✅ It shows **Offline** or **Reconnecting…**.
2. Keep drawing on the Host, then turn the Student's Wi-Fi back on.
   ✅ The Student reconnects and catches up on everything drawn meanwhile.
3. End the session on the Host.
   ✅ Students keep the board, view only (**Session ended**). They can **Save a copy**.

### 5.5 Quiz

A ready-made question bank is included: [`samples/kotlin-multiplatform-quiz.csv`](samples/kotlin-multiplatform-quiz.csv)
(25 questions about Kotlin Multiplatform). Copy it to the host device first.

1. On the Host: **Host a session → Quiz → Set up quiz**.
2. **Import Quiz Questions → Select CSV File**, choose the sample file, give it a name, and pick **Save to Library**.
3. Optional: filter categories, choose the number of questions, enable **Host Plays as Competing Player**.
4. **Launch Quiz Match**. Students join exactly as in 5.1.
5. Answer on each device.
   ✅ You get per-question feedback with explanations, then a **Final Leaderboard** and **Review answers**.

To make your own bank, use the CSV header below. The **Copy AI Prompt** button in the import screen
copies a prompt that asks any chatbot to generate a valid file.

```
Question Number,Category,Question,Option A,Option B,Option C,Option D,Correct Answer,Explanation
```

### 5.6 Draw & Guess

1. On the Host: **Host a session → Draw & Guess** (or **Play Draw & Guess** on first launch),
   give the game a name, choose a deck, and **Open lobby**.
2. At least one more player joins (2+ players).
3. Each round, one player picks a word and draws it; the others type guesses in the chat.
   ✅ Correct guesses score points, hints are revealed over time, and a result screen ends the game.

### 5.7 AI agents on the board (MCP, desktop)

The desktop app can run a local MCP server so AI agents can add formulas, graphs, text and shapes to
the open board. It also lets them manage Draw & Guess decks. The server listens only on `127.0.0.1`,
needs a token, and is **off by default**.

1. In the desktop app, open **Connect AI** from Home (sidebar, or the **⋯** menu in a narrow window).
2. Turn on **Let AI agents on this computer edit boards**, then **Copy token** (it is shown only once).
3. Add the server to your client. Each tab in the panel has a ready-to-paste snippet with your port.
   For Claude Code:

   ```bash
   claude mcp add --transport http syncboard http://127.0.0.1:7777/mcp \
     --header "Authorization: Bearer <your-token>"
   ```

   The panel also covers Codex, Antigravity and OpenCode.
4. Open a board (or host a session) and ask the agent, for example:
   > *Look at my SyncBoard board and add a graph of e^(-0.2x)·cos(2x) with its envelope next to a LaTeX formula for it.*

   ✅ The items appear on the board, and on every student's screen if a session is live. One **Undo** removes the agent's whole answer.

Limits: at most 30 AI edits per minute; the agent can move or delete only items it added.

---

## 6. Troubleshooting

| Problem | Fix |
|---|---|
| The session doesn't appear under **Found on this Wi-Fi** | Join with **Type IP** or **Scan QR** instead. Many school, university and hotel networks block mDNS or isolate devices from each other ("client isolation"). A **phone hotspot** works well: connect both devices to it. |
| Typing the IP also fails | The host's firewall blocks inbound connections. Allow SyncBoard (or TCP port **8080**) on private networks. **Windows:** accept the Windows Defender Firewall prompt on first host, choosing *Private networks*. **Fedora:** `sudo firewall-cmd --add-port=8080/tcp --add-service=mdns`. **Ubuntu (ufw on):** `sudo ufw allow 8080/tcp && sudo ufw allow 5353/udp`. |
| `Others join at` shows a port other than 8080 | Port 8080 was taken, so the OS picked a free port. Join with the address shown. |
| "No network found" | The device is not on Wi-Fi/Ethernet. Mobile data alone can't host. |
| iOS can't find or join sessions | **Settings → Privacy & Security → Local Network → SyncBoard: on.** |
| QR scan does nothing | Allow camera access, or use **Type IP**. |
| "The host runs a different version of SyncBoard" | Install the same release on every device. |
| Windows SmartScreen blocks the MSI | **More info → Run anyway** (the installer is unsigned). |
| Android refuses to install the APK | Allow **Install unknown apps** for your file manager or browser. If an older SyncBoard build is installed with a different signature, uninstall it first. |
| Gradle: "Unsupported class file major version" or a JDK error | Use JDK 17: set `JAVA_HOME` or Android Studio's *Gradle JDK* to 17. |
| Gradle: "SDK location not found" | Create `local.properties` with `sdk.dir=…` (see [Prerequisites](#prerequisites)). |

---

## 7. Architecture

The project has three thin app entry points over one shared module:

```
SyncBoard/
├── androidApp/   Android entry point (MainActivity)
├── desktopApp/   JVM entry point, native installers (MSI/DEB/RPM/DMG)
├── iosApp/       Xcode project, minimal Swift; UI comes from shared
├── shared/       all UI and logic, Compose Multiplatform
│   └── src/
│       ├── commonMain/   code for every target
│       ├── androidMain/  jvmMain/  iosMain/   platform code (sockets, mDNS, files, audio)
│       └── commonTest/   jvmTest/  …          tests
└── samples/      sample quiz CSV for the feature tour
```

The shared module follows clean architecture, **package by feature**, and stays one Gradle module.
Each feature is a bounded context with its own layers:

```
shared/src/commonMain/kotlin/org/abdat/syncboard/
├── kernel/        ids, geometry, InkColor, SyncBoardError base
├── board/         domain · application · data · presentation · ui
├── session/       domain · application · data   (Ktor WebSocket host/client, wire protocol)
├── discovery/     domain · application · data   (mDNS: _syncboard._tcp)
├── latex/         domain · application · presentation · ui
├── grapher/       domain · application · presentation · ui
├── quiz/          domain · application · data · presentation · ui
├── game/          domain · application · data · presentation · ui   (Draw & Guess)
├── assistant/     domain · application · data · presentation · ui   (MCP server)
├── home/          presentation · ui
├── settings/  storage/   preferences and SQLDelight database
├── designsystem/  theme · adaptive · icons · components
└── app/           AppGraph (manual DI), navigation, AppRoot
```

Dependencies point inward: `ui → presentation → application → domain ← data`. `ArchitectureTest`
(jvmTest) scans imports and fails the build if a layer or feature breaks the rule.

```
  Host device                                     Student devices
 ┌──────────────────────────┐   mDNS announce    ┌──────────────────────┐
 │ Board ─► SessionWriter ──┼─── _syncboard._tcp─►│ Join screen          │
 │   │        │             │                    │                      │
 │ SQLite   Ktor server     │◄══ WebSocket :8080 ═►│ Ktor client ─► Board │
 │          (all interfaces)│   ops + catch-up   │        │      SQLite  │
 │                          │                    └──────────────────────┘
 │ MCP server 127.0.0.1:7777│◄── AI agent (desktop only, token)
 └──────────────────────────┘
```

Developer tools:

- Render every screen to PNG (light/dark × phone/desktop): `./gradlew :shared:jvmTest --tests "*ScreenshotTest"`
  writes them to `shared/build/screenshots/`.
- Compose compiler stability reports: `./gradlew :shared:compileKotlinJvm -PcomposeReports=true`.
- Release process (signing, CI workflows, tags): see [RELEASING.md](RELEASING.md).

---

## 8. Running tests

```bash
./gradlew :shared:jvmTest                  # desktop (JVM) tests, includes ArchitectureTest
./gradlew :shared:testAndroidHostTest      # Android host tests
./gradlew :shared:iosSimulatorArm64Test    # iOS simulator tests (macOS only)
```

You can also use the run button in the IDE gutter.

---

## 9. License

SyncBoard is released under the [MIT License](LICENSE).

The desktop app plays MP3 clips through `mp3spi`, `jlayer` and `tritonus-share` (JavaZOOM and
Tritonus, LGPL), used unmodified as library dependencies. Android and iOS use their own players.
