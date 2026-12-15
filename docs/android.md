# The Android app

The Android part, in [`android/`](../android/): libraries that make up the whole app, and
**Minnodo Dev**, an app to develop and test them with. Minnodo Dev is never published. Finished
apps are built from these libraries in other repositories.

## Contents

- [Modules](#modules)
- [Building an app from these libraries](#building-an-app-from-these-libraries)
- [Minnodo Dev](#minnodo-dev)
- [Logging in](#logging-in)
- [Local database](#local-database)
- [Syncing](#syncing)
- [Reminders](#reminders)
- [Notifications](#notifications)
- [Screens](#screens)
- [Widget, sharing and shortcuts](#widget-sharing-and-shortcuts)
- [Attachments](#attachments)
- [Permissions](#permissions)
- [Security and privacy](#security-and-privacy)
- [Tests and code style](#tests-and-code-style)

## Modules

| Module | Kind | Package | Holds |
|---|---|---|---|
| `model` | Kotlin (JVM) library | `nu.vandael.minnodo.model` | Types and rules without Android: smart lists, My Day suggestions, sorting, repeat rules, positions, clocks, merging. |
| `data` | Android library | `nu.vandael.minnodo.data` | Room database, API client, Login Flow v2, sync engine and outbox, account storage, attachment cache. |
| `ui` | Android library | `nu.vandael.minnodo.ui` | Compose screens and navigation, theme, notifications, alarms, widget, share target, shortcuts, and the activity that starts it all. |
| `app-dev` | Android app | `nu.vandael.minnodo.dev` | Minnodo Dev: depends on `ui`, adds its own name and icon. |

Dependencies point one way: `app-dev` → `ui` → `data` → `model`.

### Fixed choices

- Kotlin, Jetpack Compose, Material 3 with dynamic colour (Material You). Minimum Android 12
  (API 31), so dynamic colour is always there. Target and compile against the newest stable API
  level.
- The Android Gradle Plugin 9 with its built-in Kotlin: do not add the
  `org.jetbrains.kotlin.android` plugin, and configure Kotlin with
  `kotlin { compilerOptions { } }`. All versions live in `gradle/libs.versions.toml`.
- Gradle runs on JDK 25 (`gradle/gradle-daemon-jvm.properties`) and downloads it when it is
  missing. The code is compiled for Java 17.
- ktlint checks the code style, the Kotlin coding conventions (`ktlint_code_style = intellij_idea`
  in the repository's `.editorconfig`).
- Libraries: Room, WorkManager, OkHttp, kotlinx.serialization, kotlinx.coroutines, Navigation for
  Compose, Glance, Coil, AndroidX Browser (Custom Tabs). Each new dependency must pass the
  [licence rule](architecture.md#dependencies-and-licences): Apache-2.0, MIT, BSD or ISC only.
  No Google Play Services and no Firebase.

## Building an app from these libraries

An app built from this repository, in another repository, works like this:

1. It includes this repository as a Git submodule, pinned to a release tag.
2. Its `settings.gradle.kts` includes `android/` as a composite build
   (`includeBuild("<submodule>/android")`). The modules are published inside the build as
   `nu.vandael.minnodo:model`, `:data` and `:ui`.
3. Its app module depends on `nu.vandael.minnodo:ui` and adds:
   - its own `applicationId`, version code and version name;
   - its name, by overriding the string resource `minnodo_app_name`;
   - its icon, by providing the mipmap `minnodo_launcher` (and its round and monochrome forms);
   - its signing configuration and store listing;
   - preferably `androidResources { localeFilters += listOf("en", "nl", "de") }`, as Minnodo Dev
     has, so the texts of the libraries Minnodo uses never appear in a language Minnodo itself
     does not speak.

What the libraries promise, so that this keeps working:

- The `ui` module's manifest declares everything the app needs: the launcher activity, the
  receivers for alarms and boot, the widget, the share target, the WorkManager setup and the
  `FileProvider`. A host app needs no manifest entries of its own.
- Nothing in the libraries depends on the application ID. Authorities use
  `${applicationId}` placeholders.
- No name, icon, colour or text in the libraries belongs to one particular published app. The
  default name is "Minnodo".
- The user agent and the device name shown in Nextcloud's security settings are built from the
  app's own name: `<app name> (Android)`.

## Minnodo Dev

- Application ID `nu.vandael.minnodo.dev`, name "Minnodo Dev", an icon marked "DEV". It can be
  installed next to any other app built from this repository.
- Its network security configuration allows plain HTTP to `10.0.2.2` and `localhost`, so it can
  reach the [development server](development.md) from the emulator. The libraries themselves
  allow HTTPS only.
- It is built in CI to prove the libraries work as an app, and never released.

## Logging in

Login uses Nextcloud's Login Flow v2:

1. The user enters the server address. The app adds `https://` when no scheme is given.
2. The app calls `POST <server>/index.php/login/v2` and gets a login URL and a poll endpoint with
   a token.
3. It opens the login URL in a Custom Tab. The user logs in there, two-factor authentication
   included, and grants access.
4. Meanwhile the app polls the endpoint (`POST` with the token) every two seconds, until it
   returns the server address, the login name and an app password, or until the token expires
   after 20 minutes.
5. The app reads the capabilities. Without `minnodo` it says that Minnodo is not installed on the
   server, and logs out again.
6. It stores the account and starts the first sync, showing progress.

Logging out deletes the app password on the server (`DELETE /ocs/v2.php/core/apppassword`),
then the account's database, cache and alarms. A `401` from the server (the app password was
revoked) leads to the login screen, keeping the outbox until the same account logs in again.

The app trusts the certificate authorities the user installed on the phone, so servers with
their own certificates work.

## Local database

- One Room database **per account** (`minnodo-<account ID>.db`). The first version supports one
  account, but nothing assumes there is only one: a second account later is a second database.
- The tables mirror the server's (see [data-model.md](data-model.md)) with the server state of
  each row, plus:
  - `outbox`: the mutations not yet acknowledged, in order, and files waiting to be uploaded;
  - `sync_state`: the cursor, the clock offset, the last clock and the device ID.
- Screens read flows from repositories that combine the server state with the outbox, as
  described in [sync.md](sync.md#local-state-on-android).
- Repositories and the sync engine live in the account's scope and are shared by screens, widget
  and workers.

## Syncing

The engine in `data` follows [sync.md](sync.md):

| When | How |
|---|---|
| The app comes to the foreground | Sync at once, then every *n* seconds (the server's `pollInterval`) while it is visible, using the process lifecycle. |
| A local change | Sync after a pause of about one second, so a burst of changes goes in one batch. |
| In the background | A periodic WorkManager job every 15 minutes, only with a network. |
| A change while offline | WorkManager runs a one-off sync as soon as there is a network. |

The first day of the week comes with every sync (`firstDayOfWeek`, see [api.md](api.md#get-sync)),
not from the phone, so it is the same as in Nextcloud. A weekly repeat set on the phone stores it
in the rule ([`weekStart`](data-model.md#repeat-rules)).

Only one sync runs at a time. After each sync the app reschedules alarms, updates or cancels
notifications, and refreshes widgets.

## Reminders

- The app sets an alarm with `AlarmManager` for each of the user's reminders on tasks that are not
  completed, for the coming 30 days, and tops this up after each sync and once a day.
- With permission for exact alarms (`SCHEDULE_EXACT_ALARM`) it uses
  `setExactAndAllowWhileIdle`. Android 14 and later deny that permission by default: the app asks
  for it when the user sets their first reminder, and explains it in the settings. Without it, it
  uses an inexact alarm window of a few minutes.
- The app does not declare `USE_EXACT_ALARM`: that permission is meant for alarm clock and calendar
  apps.
- Alarms are set again after a reboot, an app update, and a change of time or time zone.
- When the alarm goes off, the app checks the local database: a task that was completed or deleted
  in the meantime gives no notification.

## Notifications

| Channel | Importance | For |
|---|---|---|
| Reminders | High | Reminders, with the action *Complete*. |
| Shared list activity | Default | Activity events, grouped per list. |

- Notifications appear only for events and reminders that arrive or fall due while the account is
  set up; a first sync never produces a stack of old notifications.
- *Complete* marks the task completed in the local database and syncs; it does not open the app.
- Tapping opens the task or list.
- When a sync shows a task was completed or deleted elsewhere, its reminder notification is
  removed.
- The app asks for permission to post notifications (Android 13 and later) when the user sets
  their first reminder or opens a shared list.

## Screens

| Screen | Contents |
|---|---|
| Login | Server address, then the browser, then the first sync. |
| Start | The account at the top (with search and settings), the smart lists, the lists and groups, and *New list* and *New group* at the bottom. |
| List | The theme as a header, the tasks with a collapsible *Completed* section, the bar to add a task at the bottom; the menu with sort, theme, share, print, duplicate, rename and delete. |
| My Day | Like a list, with the suggestions behind a button. |
| Task | All fields from the [specification](spec.md#tasks); steps can be reordered by dragging. |
| Share | Members, inviting users and groups, the link, *Stop sharing*, *Leave list*. |
| Search | Search field and results grouped by list; works offline. |
| Settings | The user's settings, categories, exact alarms, account and logout, and the licences of the libraries used. |

- Swipe a task to the right to add it to My Day or remove it, to the left to delete it.
- Long press opens the task's menu; drag to reorder.
- *Print list* uses Android's print framework.
- Navigation uses Compose Navigation, with a two-pane layout on large screens (lists left, list
  right).

## Widget, sharing and shortcuts

- **Widget** (Glance): shows one list or smart list (My Day by default), chosen when it is placed;
  checkboxes complete tasks, the "+" opens the add-task screen, tapping a task opens it. It reads
  the local database and is refreshed after each change and sync.
- **Sharing to the app**: text shared from another app (`ACTION_SEND`, `text/plain`) opens a small
  sheet to add a task, with the first line as title and the rest as note, and a choice of list
  (default *Tasks*).
- **Shortcuts** on the app icon: *Add a task* and *My Day*.

## Attachments

- Adding uses the system's file picker or photo picker; the app needs no storage permission.
- Opening downloads the file into the app's cache, then hands it to another app through the
  `FileProvider`. The cache is limited to 200 MB, oldest files first out.
- A file added offline is copied into the app's storage and uploaded before the mutations made
  after it. When the server refuses it because it is too large or the user's attachment quota
  is full, the app removes it from the task and says why.

## Permissions

| Permission | Why |
|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | Talking to the server; syncing when a network appears. |
| `POST_NOTIFICATIONS` | Reminders and activity (asked for at runtime). |
| `SCHEDULE_EXACT_ALARM` | Reminders on time (granted by the user). |
| `RECEIVE_BOOT_COMPLETED` | Setting alarms again after a reboot. |

No other permissions.

## Security and privacy

- The app password is encrypted with an AES-GCM key from the Android Keystore before it is
  stored.
- `android:allowBackup` is off, and the data extraction rules leave everything out of cloud
  backups and of the transfer to a new phone: the data can always be synced again, and the app
  password must not end up anywhere else.
- No analytics, no crash reporting, no contact with any server but the user's Nextcloud.

## Tests and code style

- **`model`**: plain JUnit tests, including the shared cases in `testdata/` that the web client
  runs too.
- **`data`**: tests of the sync engine against a fake server (OkHttp's `MockWebServer`) and Room
  in memory.
- **`ui`**: Compose UI tests for the main screens.
- Code style: the Kotlin coding conventions, checked with ktlint.

How to build and run is in [development.md](development.md#android).
