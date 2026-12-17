# Development

Cards Ledger is a native Android app in plain Java, with no third-party libraries and no Gradle. The
build is a short PowerShell script around the Android SDK's own tools, and the logic that matters
most (parsing, routing and reward maths) is plain Java with its own test suites.

## Project layout

```
app/src/main/java/in/local/cards/    the app's code
app/src/main/res/                    themes, transitions, drawables
tests/                               plain-Java test suites
tools/                               test runners and APK verification
uitest/                              UI tests: the real screens on Robolectric
build.ps1                            builds, tests, signs and verifies one APK
```

| Class | Responsibility |
| --- | --- |
| `Engine` | Purchase parsing, merchant catalogue, statement periods, HSBC Live+ maths |
| `Alerts` | Routes an alert to its card; merchant fallbacks for other banks' wording |
| `Credits` | Reads payments and credits to a card |
| `SmsCapture` | Assembles multipart SMS and fingerprints them against replays |
| `RewardPlan`, `Rewards` | A card's reward scheme and the period totals it produces |
| `Rows` | Ledger rows, credits, reversal matching and review counts |
| `CardBook`, `Cards` | The card registry and each card's storage |
| `Store` | One SQLite ledger per card, with merchant mappings |
| `Vault` | The whole-app backup format |
| `AutoBackup`, `Backups` | The daily backup: naming and rotation, and writing to the chosen folder |
| `Recent` | Merges every card's rows into the Recent timeline: order, filters and days |
| `Json` | A small strict JSON reader and writer, so the above stay testable |
| `SmsReceiver`, `CaptureStore` | Receive each new SMS and write it to its card's ledger |
| `HomeActivity`, `MainActivity`, `RecentActivity`, `PlanEditor` | The interface |
| `Palette`, `Motion` | Colour, including Material You, and animation |

`Engine`, `Alerts`, `Credits`, `SmsCapture`, `RewardPlan`, `Rewards`, `Rows`, `CardBook`, `Vault`,
`Recent`, `AutoBackup` and `Json` have no Android dependencies, which is what lets the test suites run on a plain JDK.

## Running the tests

```sh
./tools/test.sh            # macOS, Linux
pwsh ./tools/test.ps1      # Windows, or anywhere with PowerShell
```

This runs `EngineTest` (parser, periods, SMS capture, settings validation) and
`MultiCardTest` (JSON, reward plans, reward totals, the card registry, alert routing, credits,
backups, the Recent timeline and daily backup rotation): about five thousand checks in all. `RewardsTest` includes a randomised comparison of the generic
reward calculator against `Engine.totals` for the HSBC Live+ preset.

The **Tests** workflow runs the same suites on every push to `main` and on pull requests.

## UI tests

The suites above leave out the interface. `uitest/` runs the app's real activities and SMS
receiver on Android 15 with [Robolectric](https://robolectric.org), on a plain JVM, with no
emulator, phone or Android SDK. The tests tap tiles and buttons, fill in dialogs, deliver SMS as
the radio does, and back up and restore through real files. Requirements: JDK 21 and Gradle 8.

```sh
gradle -p uitest test
```

The first run downloads about 600 MB (Robolectric's Android 15 framework, and `aapt2` from
Google's Maven repository for the resources) and caches it in `~/.gradle`. A screenshot of each
step is written to `uitest/build/screenshots`. The app's own build stays Gradle-free: `uitest/`
only reads `app/src/main`.

Robolectric runs the real Android framework, so layout, dialogs and broadcasts behave as on a
phone, but it is not one: installing the APK, permission screens, the SMS radio, wallpaper colours
and TalkBack still need the [device testing checklist](DEVICE-TESTING.md).

## Building the APK

Requirements: Windows PowerShell, JDK 17, Android SDK Platform 35 and Build-Tools 35.0.0.

```powershell
./build.ps1 `
  -JavaHome 'C:/path/to/jdk-17' `
  -AndroidJar 'C:/path/to/Android/Sdk/platforms/android-35/android.jar' `
  -BuildTools 'C:/path/to/Android/Sdk/build-tools/35.0.0'
```

With `JAVA_HOME` and `ANDROID_SDK_ROOT` set, `./build.ps1` is enough. The script runs the tests,
compiles resources and code, signs the APK and writes `build/Cards-Ledger-SMS.apk`. Finally
`tools/verify-apk.ps1` checks that the APK asks for `RECEIVE_SMS` and nothing else, that its SMS
receiver accepts broadcasts only from the system, and that no code reads the SMS inbox.

On the first build it creates a personal signing key under `.signing/`, which `.gitignore` excludes.
Keep that folder: an update must be signed with the same key to install over an earlier build.

## Preview builds

The **Test build APKs** workflow builds the APK on every push to `main` that touches the app,
and publishes it as the `test-build` prerelease. It can also be started by hand from the Actions tab.
Each run signs with a newly generated key, so a preview build will not install over a release or over
another preview build.

## Conventions

- Amounts are integer paise throughout; never use floating point for money except where
  `Engine.totals` already does, which `Rewards` mirrors on purpose.
- Category numbers are stored on each transaction. A plan's category order is its numbering, so new
  categories are appended.
- Test data is synthetic. Use the digits `1234` and invented merchants, never real alerts.
