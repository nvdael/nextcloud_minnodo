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
- [Colours](#colours)
- [Widget, sharing and shortcuts](#widget-sharing-and-shortcuts)
- [Attachments](#attachments)
- [Permissions](#permissions)
- [Security and privacy](#security-and-privacy)
- [Tests and code style](#tests-and-code-style)

## Modules

| Module | Kind | Package | Holds |
|---|---|---|---|
| `model` | Kotlin (JVM) library | `nu.vandael.minnodo.model` | Types and rules without Android: smart lists, My Day suggestions, sorting, repeat rules, reminders, positions, the order of lists and groups, settings, categories, themes, search, clocks, merging, and the overview of what the screens show. |
| `data` | Android library | `nu.vandael.minnodo.data` | Room database, API client, Login Flow v2, sync engine and outbox, account storage, attachment cache. |
| `ui` | Android library | `nu.vandael.minnodo.ui` | Compose screens and navigation, theme, notifications, alarms, widget, share target, shortcuts, and the activity that starts it all. |
| `app-dev` | Android app | `nu.vandael.minnodo.dev` | Minnodo Dev: depends on `ui`, adds its own name and icon. |

Dependencies point one way: `app-dev` → `ui` → `data` → `model`.

The rules in `model` follow those of the web client in `nextcloud/src/model/`, file by file and
with the same tests, so that both clients show the same tasks in the same order. `model` is
tested on the JVM but runs on the phone, from Android 12 on. So it uses only the parts of the JDK
that Android 12 has (`java.time` without `LocalDate.ofInstant`, for one), and only regular
expressions that Android's ICU engine understands (no `(?U)`). What needs Android itself, such as
finding the emoji at the start of a list name, belongs in `ui`.

### Fixed choices

- Kotlin, Jetpack Compose, Material 3 in the colours of the user's Nextcloud (see
  [Colours](#colours)). Minimum Android 12 (API 31), so the wallpaper's colours (Material You)
  are always there before logging in. Target and compile against the newest stable API level.
- The Android Gradle Plugin 9 with its built-in Kotlin: do not add the
  `org.jetbrains.kotlin.android` plugin, and configure Kotlin with
  `kotlin { compilerOptions { } }`. All versions live in `gradle/libs.versions.toml`.
- Gradle runs on JDK 25 (`gradle/gradle-daemon-jvm.properties`) and downloads it when it is
  missing. The code is compiled for Java 17.
- ktlint checks the code style, the Kotlin coding conventions (`ktlint_code_style = intellij_idea`
  in the repository's `.editorconfig`).
- Libraries: Room, WorkManager, OkHttp, kotlinx.serialization, kotlinx.coroutines, Lifecycle,
  Navigation 3 with Material 3 Adaptive, Glance, Coil, AndroidX Browser (Custom Tabs), Reorderable
  (dragging in lists), AboutLibraries (the licences of the libraries used), Material Color
  Utilities as MaterialKolor publishes them (`com.materialkolor:material-color-utilities`, MIT
  and Apache-2.0; the colours made from Nextcloud's). Each new dependency must pass the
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
   - the colour of the glyphs on its shortcuts' icons, by overriding the colour resource
     `minnodo_shortcut_icon` (Minnodo's blue by default);
   - its signing configuration and store listing;
   - preferably `androidResources { localeFilters += listOf("en", "nl", "de") }`, as Minnodo Dev
     has, so the texts of the libraries Minnodo uses never appear in a language Minnodo itself
     does not speak;
   - the AboutLibraries plugin for Android (`com.mikepenz.aboutlibraries.plugin.android`, in the
     version of `aboutLibraries` in `gradle/libs.versions.toml`), as Minnodo Dev has. It lists
     the app's libraries and their licences, which the settings show; without it the settings
     leave *Open source licenses* out.

What the libraries promise, so that this keeps working:

- The manifests of `data` and `ui` declare everything the app needs: the permissions (those for
  the network in `data`, the rest in `ui`), the launcher activity, the receivers for alarms and
  boot, the widget, the share target, the WorkManager setup and the `FileProvider`. A host app
  needs no manifest entries of its own.
- Nothing in the libraries depends on the application ID. Authorities use
  `${applicationId}` placeholders.
- No name, icon, colour or text in the libraries belongs to one particular published app. The
  default name is "Minnodo".
- The settings find the list of libraries by its name, `raw/aboutlibraries`, as it is the app's
  resource. `ui` keeps it when the app's resources are shrunk (`res/raw/minnodo_keep.xml`).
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

1. The user enters the server address. The app adds `https://` when no scheme is given. When the
   server is on the local network and the app may not reach it yet, it first says why it needs
   that and then asks (see [The local network](#the-local-network)).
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

While the browser is in front, Android may freeze the app; the polling goes on when the user
comes back to it.

Logging in with another account (another server or another user) first logs the previous one
out. The same account logs in to its own database again.

Logging out deletes the app password on the server (`DELETE /ocs/v2.php/core/apppassword`),
then the account's database, cache and alarms. A `401` from the server (the app password was
revoked) leads to the login screen, which says so and how many changes were not sent yet. The
outbox stays until the same account logs in again, and is then sent.

The app trusts the certificate authorities the user installed on the phone, so servers with
their own certificates work.

## Local database

- One Room database **per account** (`minnodo-<account ID>.db`). The first version supports one
  account, but nothing assumes there is only one: a second account later is a second database.
- Its tables:
  - `server_rows`: the server state, one entry per row as last received, kept as JSON in the
    shape of the API (`kind`, `id`, `seq`, `json`). The rules in `model` work on the API's types,
    so a field the server adds needs no new column. An app update that starts reading such a
    field clears `server_rows` and the cursor in its Room migration, so that the next sync fetches
    everything again.
  - `outbox`: the mutations not yet acknowledged, in order, and the files waiting to be
    uploaded, as entries of type `upload` (see [Attachments](#attachments)). `sent` marks those
    the server applied, which stay until a pull has brought them back (see
    [sync.md](sync.md#local-state-on-android)).
  - `sync_state`: the cursor, whether the first sync is complete, the clock offset, the last
    clock, the device ID, the first day of the week and the lists waiting for a snapshot.
- The schema is exported to `android/data/schemas/`, so that migrations can be checked against
  it.
- A `Session` per account loads the database into memory when it opens and shows the server
  state with the outbox on top, as described in
  [sync.md](sync.md#local-state-on-android), as a flow. It does all its work on one thread, so
  memory and database never disagree. Screens, widget and workers share it.
- Screens change data only through the session's actions (`Actions.kt`), the same actions as
  those of the web client's store: add a task, complete it, move it, and so on. Each runs on the
  session's thread, sees every change before it, and saves its mutations in one transaction. An
  action finishes once begun, also when the screen that started it is gone.
- What the screens show is worked out by `Overview` in `model`, from the view, today's date and
  the user's first day of the week, as the getters of the web client's store do. The session
  offers it as a flow that changes with the view, at midnight, and when the time zone or the first
  day of the week changes.
- A deleted task is held back while the user can still undo it, as on the web: the session leaves
  it out of the view, and puts the deletion in the outbox once the undo message is gone or the app
  goes to the background.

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
in the rule ([`weekStart`](data-model.md#repeat-rules)). The calendar to pick a due date or the
date of a reminder starts its weeks on it too: the phone's locale gets it as the Unicode extension
`fw`, which Android follows from Android 14; on Android 12 and 13 that calendar starts its weeks as
the phone does.

Only one sync runs at a time. After each sync the app reschedules alarms, updates or cancels
notifications, and refreshes widgets.

The background work is `SyncWorker` in `ui`, with WorkManager's unique works: the periodic
`minnodo-sync` stays scheduled while an account is logged in, and `minnodo-send` is a one-off that
waits for a network when there are unsent changes while offline. Logging out cancels both.

## Reminders

- The app sets an alarm with `AlarmManager` for each of the user's reminders on tasks that are not
  completed, for the coming 30 days, and sets them anew after every change and sync, from the
  moment the activity, an alarm or Android has started the app's process (`Background` in `ui`).
  The alarms that are set are kept on the phone, so that a reminder missed while the phone was
  off still rings after a reboot, up to a day late.
- With permission for exact alarms (`SCHEDULE_EXACT_ALARM`) it uses
  `setExactAndAllowWhileIdle`. Android 14 and later deny that permission by default: when the user
  has a reminder to come, the app explains once why it needs it, with *Allow*, which opens
  Android's page for it, and *Not now*. The settings have the row *Reminders on time*, which says
  whether it is allowed and opens that page. Without it, the app uses `setAndAllowWhileIdle`,
  which Android may ring some minutes late.
- The app does not declare `USE_EXACT_ALARM`: that permission is meant for alarm clock and calendar
  apps.
- Alarms are set again after a reboot, an app update, a change of time or time zone, and when the
  permission for exact alarms changes.
- When the alarm goes off, the app checks the local database: a task that was completed, deleted or
  given another reminder in the meantime gives no notification, nor does any task when the setting
  *Reminders* is off.

## Notifications

| Channel | Importance | For |
|---|---|---|
| Reminders | High | Reminders, with the action *Complete*. |
| Shared list activity | Default | Activity events, grouped per list. |

- Notifications appear only for events and reminders that arrive or fall due while the account is
  set up; a first sync never produces a stack of old notifications.
- Activity events come with every sync ([`events`](api.md#get-sync)). The session keeps the last
  200 that arrived after the first sync (`Session.events`), and the app shows them when the
  setting *Shared list activity* is on: one notification per list, with the list's name as title
  and a line for each event, up to 20, as long as that notification is not swiped away. Events
  older than 30 days are left out.
- *Complete* marks the task completed in the local database and syncs; it does not open the app.
- Tapping opens the task or list.
- When a sync shows a task was completed or deleted elsewhere, its reminder notification is
  removed.
- The app asks once for permission to post notifications (Android 13 and later), when the user has
  a reminder to come or opens a shared list.
- A reminder shows the task's title and its list.

## Screens

| Screen | Contents |
|---|---|
| Login | Server address, then the browser, then the first sync. |
| Start | The account at the top (with search and settings), the smart lists, the lists and groups, and *New list*, *New group* and *Join a list* at the bottom. A long press drags a list or group, or opens its menu. |
| List | The theme as a header, the tasks with a collapsible *Completed* section, the bar to add a task at the bottom; the share button, the sort button, and the menu with share, rename, theme, duplicate, print, show or hide completed tasks, the group, and delete or leave. |
| My Day | Like a list, with the suggestions behind a button. |
| Task | The title, the steps, My Day, the reminder, the due date and the repeat, the assignee in a shared list, the categories, the note and the files, as the [specification](spec.md#tasks) has them; at the bottom when it was created and completed, and *Delete task*. |
| Share | Who has the list. For its owner the search to add users and groups, the invite link, and *Stop sharing*; for a member *Leave list*. |
| Search | Search field and results grouped by list; works offline. |
| Settings | The account and *Log out*, the user's settings, the categories, exact alarms, and the app's version and the licences of the libraries used. |

So far the app has the start screen, the lists and smart lists, search, the task screen, sharing
and the settings. A task can be added with a due date, a reminder and a repeat, and ticked, starred, swiped, dragged
into place and deleted; its menu has all its items, and tapping it opens it with all its fields,
its files included. The lists and smart lists can be sorted, My Day has its suggestions and Planned
its filter. Lists and groups can be dragged into place, and their menus have all their items.
Reminders ring on time, with a button that completes the task, the app syncs in the background
and tells what others do in shared lists, the widget shows a list on the home screen, and tasks
can be added from text shared from other apps and from the shortcuts on the app icon.

- The bar to add a task shows its buttons for the due date, the reminder and the repeat while
  its title has the focus, or once something is typed or set. A task just added shows: the page
  scrolls as little as it takes, down to the bottom of a long list or up to its top with *Add new
  tasks on top*.
- My Day's suggestions open in a sheet from the bottom.
- Swipe a task to the right to add it to My Day or remove it, to the left to delete it.
- In a list in its own order, and in My Day in its own order, a long press picks an open task up
  to drag it to another place; let go without moving, it opens the task's menu instead. With
  *Move starred tasks to top* a task moves only among those that are starred as it is, or not.
  Elsewhere a long press opens the menu.
- On the start screen a long press picks a list or group up in the same way; let go without
  moving, it opens its menu instead. A list dropped right below an open group's name, or between
  two of its lists, joins that group; dropped right below a group's last list, it stays in the
  group or out of it as it was. While a group is dragged, every group folds shut, since groups do
  not go inside groups. *Tasks* stays at the top; its menu has only *Duplicate list*.
- A group's menu has *Rename group* and *Ungroup lists*.
- Deleting a task shows a message with *Undo* for ten seconds, below the screen that is open. A
  second deletion replaces the message, and sends the first.
- Tapping a task opens it. Its title, its steps and its note are changed in place, and saved when
  they lose the focus or the screen closes; the keyboard's Done key ends typing in a title, and a
  title left empty goes back to what it was. Links in the note can be tapped; tapping elsewhere in
  it starts typing.
- A step is dragged by its handle, so that its title can still be selected; its menu has *Promote
  to task* and *Delete step*. After a step is added the field stays, for the next one.
- *Assign to* shows in a shared list, or while the task is assigned. It lists who has the list,
  which it asks the server, so it needs the connection.
- The share screen opens from the button in a list's top bar, or from *Share list* in its menu.
  The button shows two people when the list is shared and a person with a plus when it is not;
  on the start screen a shared list has the two people next to its count.
- Everything on the share screen needs the connection. It syncs when it opens, so that who joined
  with the link shows, and after every change. The search for users and groups starts a moment
  after the last letter typed, and leaves out who has the list already.
- *Copy link* puts the invite link on the clipboard, which Android 13 and later confirm
  themselves; older versions get a message. *Share link* opens Android's share sheet. The link's
  menu has *Create a new link* and *Limit access to current members*.
- *Leave list* asks first, from the list's menu as from the share screen. The list and its tasks
  then go from the phone.
- *Join a list* takes a pasted invite link, also amid other text. It looks the link up only once
  it holds a whole token, since every wrong token counts against the server's brute-force
  protection. It then shows the list's name and who shares it; *Join list* joins and opens it, or
  *Open list* when the user has it already. A link being typed is not whole yet, so the field says
  it is not an invite link only after a paste, or after the keyboard's Done key.
- *Pick a category* opens a sheet with the categories and a field to make a new one.
- The bottom of the task screen says who created and completed the task only in a shared list, or
  when it was someone else.
- Search shows the lists in the navigation's order, and in each the open tasks in the list's own
  order. Completed tasks that match are hidden until the button in the top bar shows them; it is
  there only when there are some. When nothing matches, the screen says whether only completed
  tasks did.
- The settings are the web client's, without *Show right-click menus* and the keyboard shortcuts.
  A switch is saved and synced at once. A category is renamed in place, and saved when the field
  loses the focus or with Done; a name another category has is not saved. A category is deleted
  without asking, as on the web: tasks keep its name, in gray. *Log out* asks first, and says how
  many changes would be lost because they have not been sent yet.
- The licences list the app's libraries; tapping one opens a sheet with its licence text, which
  the app carries, so it needs no connection. AboutLibraries' buttons are in English only, so the
  app passes them its own texts.
- The completion sound is made in code, as on the web, so there is no sound file. It plays as a
  system sound, so it follows the phone's volume and silent mode.
- *Print list* lays the list out as a page, as the web client prints it, and hands it to
  Android's print framework.
- Navigation uses Navigation 3. On a large screen Material 3 Adaptive's list-detail layout puts
  the start screen on the left and the list it opened on the right; on a phone each fills the
  screen. What the start screen opens replaces what it opened before, so Back returns to it. A
  task opens as the layout's extra pane: on a large screen next to the list it was opened from,
  on a phone over it. Opening another task replaces it. The licences open from the settings in
  the same way. A pane that comes into view does not take the focus, as on a phone: Material 3
  Adaptive would put it in the pane's first text field, which opens the keyboard.
- The groups folded shut in the start screen, and the *Completed* sections folded shut, are kept
  on the phone only.

## Colours

The app is in the colours of the user's Nextcloud, as the web client is
([spec](spec.md#android-app)).

- The colour is `theming.color` in Nextcloud's capabilities ([api.md](api.md#capabilities)): the
  user's own colour if they chose one in Nextcloud's appearance settings, else the server's.
- The app reads it right after logging in and each time it comes to the front, with Minnodo's
  capabilities. It keeps it with the account, so that it starts in that colour offline too, and
  forgets it when logging out (`Minnodo.themeColor`, kept by `AccountStore`).
- `MinnodoTheme` makes Material 3's colours from it with Material Color Utilities: the *tonal
  spot* scheme of 2021, which Material You makes from the wallpaper on Android 12 and Nextcloud's
  own Android apps make from the server's colour. So the colour shows in Material 3's tones, which
  keep text readable, not as the exact colour everywhere.
- Light or dark follows the phone; there is no setting ([spec](spec.md#your-settings)).
- The widget takes the same colours (Glance Material 3), and the notifications take the primary
  colour.
- Before logging in, and on a server without the theming app, the app is in the colours of the
  wallpaper (Material You).
- The colours of the list themes stay the palette's ([data-model.md](data-model.md#themes)).

## Widget, sharing and shortcuts

- **Widget** (Glance): shows the open tasks of one list or smart list, in the order of its screen.
  When it is placed, a screen chooses which: the smart lists the user shows (not *Completed*),
  then the lists, with My Day chosen to begin with; the widget's own settings open it again. A
  list that is gone or was left makes way for My Day. A checkbox completes a task and sends it as
  soon as there is a network; tapping a task opens it; the title opens the list; the "+" opens the
  list with its bar to add a task ready, keyboard open. It reads the local database, follows every
  change while it shows, and is refreshed after each change and sync, and when the day changes
  (at the latest with the next sync in the background).
- **Sharing to the app**: text shared from another app (`ACTION_SEND`, `text/plain`) opens a sheet
  to add a task over that app, with the first line as title and the rest as note, and a choice of
  list (default *Tasks*). Text with a subject, as a shared web page has, gets the subject as title
  and the whole text as note. *Add* closes the sheet with a short message naming the list; the
  task goes as soon as there is a network. Without an account the sheet offers to log in.
- **Shortcuts** on the app icon: *Add a task* opens the same sheet, empty, with the keyboard open;
  *My Day* opens My Day. The app makes them when it opens (`ShortcutManagerCompat`), because a
  shortcut declared in the manifest must name the application ID.

## Attachments

- A task's files show after its categories, each with an icon for its type, its name and its
  size; one on its way to the server shows with a spinner and *Adding…*.
- *Add file* opens the system's file picker (`ACTION_OPEN_DOCUMENT`), where several files can be
  chosen and which offers the phone's photos too; the app needs no storage permission. A file
  larger than the server's limit (`maxAttachmentSize` in the capabilities, 25 MB until the app
  knows it) is refused before it is copied.
- A file added is copied into the app's storage (`files/minnodo/uploads/<account>/`) and waits in
  the outbox as an entry of type `upload`, with the task, the name, the type and the size. It is
  uploaded after the mutations before it and before those after it, also when that has to wait
  for a connection or a restart. It shows with the task from the moment it is added.
- When the server refuses a file because it is too large (413), does not fit in the user's space
  (507) or for another reason, such as its task being gone, the app drops it from the outbox and
  the task and says why. When the server cannot be reached or fails, it tries again with the next
  sync.
- Tapping a file downloads it into the app's cache (`cache/minnodo/attachments/<account>/<id>/`,
  under its own name), then hands it to the app the user picks for its type through the app's
  `FileProvider` (`MinnodoFileProvider`, authority `<application ID>.minnodo.files`). The cache
  keeps the files opened last, at most 200 MB; a file just uploaded goes straight into it.
- Its cross deletes a file, after asking when *Confirm before deleting* is on. A file not uploaded
  yet is taken back with its upload; one that was uploaded is deleted with a mutation.
- Logging out deletes the account's files on the phone, the waiting ones and the cache.

## Permissions

| Permission | Why |
|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | Talking to the server; syncing when a network appears. |
| `POST_NOTIFICATIONS` | Reminders and activity (asked for at runtime). |
| `SCHEDULE_EXACT_ALARM` | Reminders on time (granted by the user). |
| `RECEIVE_BOOT_COMPLETED` | Setting alarms again after a reboot. |
| `ACCESS_LOCAL_NETWORK` | Reaching a server on the local network, from Android 17 on (asked for only then; see below). |

No other permissions.

### The local network

From Android 17 on, an app that targets it reaches addresses on the local network only with the
runtime permission `ACCESS_LOCAL_NETWORK`, which Android shows as access to nearby devices. Without
it, a connection there times out. Self-hosted Nextclouds are often on the local network, so the app
asks for it, but only when it is needed: when it may not reach the local network yet, and the
server's name leads to an address there. Most users never see the question.

- **Local** are the addresses
  [Android counts as the local network](https://developer.android.com/privacy-and-security/local-network-definition):
  10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16, 169.254.0.0/16, 100.64.0.0/10, multicast and
  broadcast, fe80::/10, fc00::/7 and ff00::/8, and every address in a prefix of the network the
  phone is on, unless a VPN is on. Not loopback. With a VPN on, 100.64.0.0/10 counts as the VPN's
  (Tailscale uses it) and not as local.
- **When logging in**, right after the user enters the address, the login screen first says why
  the app needs access to nearby devices, with *Continue*, which asks, and *Cancel*. If they
  refuse, it says that the access is needed and offers the app's settings, since Android asks
  twice at most.
- **When syncing**, the app checks before each sync, so that it does not wait for a timeout. Then
  the start screen says that the server is on the local network, with *Allow*, which asks; after a
  refusal it opens the app's settings instead. This happens when the user refused before, took the
  permission back, or uses a name that leads to the local network only at home.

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
- **`data`**: tests of the sync engine and the API client against a fake server (OkHttp's
  `MockWebServer`), with the database replaced by one in memory. What needs Android itself, such
  as Room, the Keystore and logging in and out, is tested by instrumented tests on an emulator or
  a phone. CI has no emulator, so these run locally (see [development.md](development.md#android)).
- **`ui`**: plain JUnit tests of what needs no Android, such as the completion sound's samples,
  which reminders get an alarm, which tasks a widget shows, how shared text becomes a task and
  which first day of the week the calendar gets;
  instrumented tests of what does, such as finding the emoji at the start of a list's name (with
  the same cases as the web client), opening a file through the `FileProvider` and the addresses
  that open the app from a notification, the widget or a shortcut; and Compose UI tests of the
  main screens against the fake server of `data`, logged in as the app is: they open a list and a
  task, and change its title, steps, note and assignee, show and delete its files, and delete it,
  open a list ready to add a task, as the widget does, and show a task just added in a long list.
- Code style: the Kotlin coding conventions, checked with ktlint.

How to build and run is in [development.md](development.md#android).
