# The Nextcloud app

The server side and the web client, both in [`nextcloud/`](../nextcloud/). The folder is the
Nextcloud app `minnodo`: on a server it is installed as `custom_apps/minnodo`.

## Contents

- [App metadata](#app-metadata)
- [Server code](#server-code)
- [Database](#database)
- [Notifications](#notifications)
- [Background jobs](#background-jobs)
- [Reacting to Nextcloud](#reacting-to-nextcloud)
- [Dashboard widget](#dashboard-widget)
- [Unified search](#unified-search)
- [Importing](#importing)
- [Administration settings](#administration-settings)
- [Web client](#web-client)
- [Tests and code style](#tests-and-code-style)

## App metadata

`appinfo/info.xml`:

| Element | Value |
|---|---|
| `id` | `minnodo` |
| `name` | Minnodo |
| `namespace` | `Minnodo` |
| `licence` | `MIT` |
| `author` | Nathan van Dael, `support@vandael.nu` |
| `category` | `organization` |
| `dependencies` | `nextcloud` from the oldest to the newest supported version (now 34 to 35); `php` from 8.4 to the newest version all of those support (now 8.4 to 8.5) |
| `navigations` | One entry, "Minnodo", pointing to `minnodo.page.index` |
| `background-jobs` | The jobs under [Background jobs](#background-jobs) |
| `settings` | The administration page and its section |

The version in `info.xml` is the release version; see [releasing.md](releasing.md#versions).

## Server code

All PHP is under `lib/`, namespace `OCA\Minnodo`. It uses Nextcloud's public API (`OCP\…`) only,
never the server's internal classes, so it keeps working across Nextcloud versions.

| Folder | Holds |
|---|---|
| `AppInfo/` | `Application`, which registers everything with Nextcloud (`IBootstrap`): capabilities, notifier, dashboard widget, search provider and event listeners. |
| `Controller/` | Thin OCS controllers, one per area of the [API](api.md): `SyncController`, `ShareController` (also the invite links), `AttachmentController`, `TaskController`, `ListController`, `ImportController`, `AdminController`; and `PageController`, which serves the web client. Routes are declared with attributes on the methods. |
| `Service/` | The logic, see below. |
| `Db/` | The synced tables, declared once (`Tables`: per field its column, kind, limit and whether clients may write it); reading and writing their rows (`RowStore`); the access table (`AccessStore`); the task moves (`TaskMoveStore`); the events of activity (`EventStore`); the reminders that are due (`ReminderStore`); the space a user's attachments take (`AttachmentStore`); the change counter (`ChangeCounter`); removing tombstones for good (`TombstoneStore`); and the stored form of repeat rules and categories. See [Database](#database). |
| `Sync/` | The parts of the [sync protocol](sync.md) that need no database: clocks and field clocks, parsing a mutation, the cursor, timestamps, UUIDs, the next due date of a repeating task (`Repeat`), moving a reminder (`ReminderTime`), the positions of imported tasks (`Position`), and the reasons a mutation is rejected. Also rules the clients share that the server needs: which open tasks My Day shows and in which order (`MyDay`), and which tasks search finds (`Search`). |
| `Import/` | The task apps to import from, see [Importing](#importing). |
| `Notification/` | `Notifier`, which turns stored notifications into texts in the user's language. |
| `Dashboard/` | `MyDayWidget`. |
| `Search/` | `TaskSearchProvider`. |
| `Settings/` | The administration section and page. |
| `BackgroundJob/` | `ReminderJob`, `CleanupJob`. |
| `Listener/` | `GroupListener` and `UserDeletedListener`, which pass Nextcloud's group and user events on to `DirectoryService` (see [Reacting to Nextcloud](#reacting-to-nextcloud)). |
| `Migration/` | Database migrations. |
| `Capabilities.php` | The `minnodo` capabilities. |
| `ResponseDefinitions.php` | The shapes of the API's data, as Psalm types; `openapi-extractor` turns them into the `openapi*.json` files. |

### Services

| Service | Does |
|---|---|
| `SyncService` | Reads changes for `GET /sync` and snapshots: queries each table above the cursor, filtered by access, merged by `seq`. Tells a client to sync anew when its copy is older than the clean-up. |
| `MutationService` | Applies `POST /sync`, each mutation in a transaction of its own, and triggers the follow-up work below. It hands each mutation to the handler for its type (`ListMutations`, `TaskMutations`, …), which checks it, checks the permissions, merges it per field and applies the server's own rules (see [sync.md](sync.md#merging-changes)). |
| `AccessService` | Rebuilds the rows of `minnodo_access` when members or groups change, and clears the assignments of whoever loses access. Who may see or change a list is read from those rows by `Db/AccessStore`. |
| `ShareService` | Members, invite links, joining, leaving, stopping sharing, the users of a list; searching sharees with Nextcloud's collaborator search. Every step follows the server's sharing settings (`OCP\Share\IManager`), as Nextcloud's own shares do. |
| `People` | The display names in responses: users, groups, and "Deleted user" for a user who no longer exists. |
| `EventService` | Writes activity events for the other members, posts the Nextcloud notifications that go with them, combined per person and list, and withdraws them. |
| `UserSettings` | Reads a user's own settings, such as whether they want notifications. |
| `ReminderService` | Posts and withdraws reminder notifications, and decides whether one still applies. |
| `RepeatService` | When a next repeating task arrives: moves the other users' reminders along, or everyone's when the server made the task. |
| `TaskService` | Completes a task for `POST /tasks/{taskId}/complete`, and for a repeating task creates the next one as a device would. |
| `AttachmentService` | Stores, serves and deletes the files of tasks in the app's data folder (`IAppData`, folder `attachments`, each file named by its attachment's ID), and checks the largest attachment and the user's attachment quota. It deletes the files of a task that goes at once, and removes files without a live attachment for `CleanupJob`. |
| `DirectoryService` | Follows Nextcloud's users and groups: rebuilds access when someone joins or leaves a group, removes a deleted group's member rows, and hands over or deletes the lists of a deleted user and removes the rest of their data. |
| `NewUserService` | Creates what a user starts with the first time they sync: the default list *Tasks* and To Do's six categories, named in the user's language. |
| `TombstoneService` | Notes the change counter on every run of `CleanupJob`, keeps the notes of the last 90 days in the app's configuration (`tombstone_counter_notes`), and removes the tombstones up to the number it noted 90 days before. See [sync.md](sync.md#tombstones-and-full-resync). |
| `ImportService` | Writes what is imported from another task app, see [Importing](#importing). |
| `AdminSettings` | The administrator's settings, see [Administration settings](#administration-settings). |
| `MyDayService` | A user's My Day on the server, for the [dashboard widget](#dashboard-widget). |
| `ListName` | A list's name as the user sees it outside the app: the default list is *Tasks* in their language. |

After merging a mutation, `MutationService` triggers what follows from it: events and
notifications for a new, completed, reopened, deleted or assigned task, withdrawing notifications
that are no longer relevant, and `RepeatService` for a next repeating task. All of it runs in the
same transaction as the change.

## Database

- Tables are created by migrations in `lib/Migration/`, named `Version<5 digits>Date<YYYYMMDDHHMMSS>`.
  A migration that was released is never changed: changes get a new migration.
- Names stay within Nextcloud's limits: table names at most 27 characters without the prefix,
  column and index names at most 30.
- Every synced table has an index on `seq`. Tables with a list in them also have one on
  (`list_id`, `seq`); tables with a task, one on (`task_id`, `seq`); tables with a user, one on
  (`user_id`, `seq`). `minnodo_access` has one on
  (`user_id`, `granted`); `minnodo_members` one on (`type`, `principal`), for the lists of a
  group or a user; `minnodo_lists` one on `invite_token`; `minnodo_task_moves` one on
  (`from_list_id`, `seq`); `minnodo_task_prefs` one on `reminder_at`, for the reminders that are
  due. `minnodo_events` has one on (`user_id`, `seq`), one on (`user_id`, `list_id`, `actor_id`,
  `created_at`) to combine activity, one on `notification` and one on `created_at` for the
  clean-up. `minnodo_attachments` has one on `uploaded_by`, for the space a user's attachments
  take.
- There are no entities or mappers. `Db/Tables` declares the fields of each synced table once;
  checking a mutation, writing a row and turning it into the API's shape all follow from that.
- How values are stored:
  - UUIDs as strings of 36 characters;
  - timestamps as 64-bit integers, milliseconds since 1970 in UTC;
  - dates as strings `YYYY-MM-DD`;
  - a task's repeat rule as JSON in the column `repeat_rule` (`REPEAT` is a reserved word in
    SQL), and its categories as a JSON list;
  - a setting's value as JSON, with its key in the column `setting_key` (`KEY` is a reserved
    word in SQL);
  - `field_clock` as JSON, per field the clock and the device: `{"title":[1797240600123,"3f1c9e2a-…"]}`.
- Booleans are nullable in Nextcloud's database layer on purpose (a quirk of Oracle); the code
  treats null as false.
- The row of `minnodo_counter` is made by the first write, not by the migration: Nextcloud skips a
  migration's data steps when it installs an app. Until then the counter reads as 0.

## Notifications

Nextcloud notifications are stored through `OCP\Notification\IManager` and rendered by the
`Notifier`. They are only created when the recipient's setting *Also via Nextcloud
notifications* is on, and *Reminders* or *Shared list activity*, as appropriate.

| Subject | Object | Text (English) | Actions |
|---|---|---|---|
| `reminder` | task | "Reminder: Buy milk" with the list's name | *Mark as completed* (calls `POST /tasks/{id}/complete`) |
| `activity` | its first event (object type `activity`) | "Anna added “Milk” to 🛒 Groceries"; combined "Anna added 3 tasks to 🛒 Groceries" or "Anna made 4 changes in 🛒 Groceries", with the titles below | — |
| `assigned` | task | "Anna assigned “Milk” to you" with the list's name | — |
| `shared` | list | "Anna shared 🛒 Groceries with you" | — |

- Clicking a notification opens the task or the list in the web client:
  `/apps/minnodo/lists/<list>/tasks/<task>?from=notification` for a reminder and an assignment,
  `/apps/minnodo/lists/<list>?from=notification` for activity and sharing. The web client then
  calls `DELETE /tasks/{taskId}/notifications` or `DELETE /lists/{listId}/notifications` and drops
  `from` from the address. Nextcloud's notifications app does not do that itself: it only follows
  the link.
- `EventService` writes the events and posts their notifications in the transaction of the change
  that caused them. An event of activity joins the recipient's notification of the same person's
  activity in the same list when their latest event there is less than ten minutes old and the
  notification is still there: the old notification is replaced by one with all the events. The
  `Notifier` reads the events of a notification from `minnodo_events` (the column
  `notification`), so its text always has all of them.
- A notification is withdrawn (`markProcessed`) when it no longer applies:
  - a reminder: the task is completed or deleted, the reminder is changed or removed, or the task
    moves to a list the user does not have;
  - an assignment: the task is completed or deleted, or assigned to someone else;
  - every notification: the user loses access to the list, the list is deleted, the user turns
    the setting off, or opens the notification.

  Nextcloud then removes it from all of the user's devices. A notification that slips through is
  still dropped when it is shown: the `Notifier` checks again that it applies.

## Background jobs

| Job | Runs | Does |
|---|---|---|
| `ReminderJob` | Every 5 minutes (as often as Nextcloud's cron allows) | Posts a notification for every reminder that came due in the last 24 hours and was not handled yet, when the task is open, the user still has its list and both *Reminders* and *Also via Nextcloud notifications* are on. Each reminder is handled once, posted or not. |
| `CleanupJob` | Daily | Removes tombstones for good once every device has had 90 days to hear of them, with everything under them (`TombstoneService`, see [sync.md](sync.md#tombstones-and-full-resync)). Deletes events older than 30 days, and attachment files more than a day old that have no live attachment, such as one whose upload broke off halfway or whose attachment was removed. |

Minnodo needs Nextcloud's background jobs to run with the system cron, as Nextcloud recommends.
With AJAX or webcron, reminders on the web arrive late or not at all; Android is not affected.

## Reacting to Nextcloud

| Event | Minnodo |
|---|---|
| `UserDeletedEvent` | `DirectoryService` hands over or deletes the user's lists and removes their data (see the [specification](spec.md#users-that-are-deleted)). |
| A user is added to a group (`UserAddedEvent`) | Grants access to the lists shared with that group, and notifies the user. |
| A user is removed from a group (`UserRemovedEvent`) | Takes away access that came only through that group, and clears assignments that are no longer valid. |
| `GroupDeletedEvent` | Removes the group's member rows and the access that came through it. |

## Dashboard widget

`MyDayWidget` shows the user's My Day on Nextcloud's dashboard (see the
[specification](spec.md#nextcloud-integration)):

- the open tasks in today's My Day, plus tasks due today when the user's setting says so, in the
  order of My Day, at most seven. `MyDayService` finds them in the lists the user has access to,
  with the rules of `Sync/MyDay`, which are tested against `testdata/smart-lists.json`. "Today"
  is the date in the user's time zone in Nextcloud;
- each item shows the task's title and its list's name, with a star for a starred task, and opens
  the task in the web client (`/apps/minnodo/lists/<list>/tasks/<task>`); a button opens Minnodo;
- it implements the API, reload, button and icon interfaces of Nextcloud's dashboard
  (`IAPIWidgetV2`, `IReloadableWidget`, `IButtonWidget`, `IIconWidget`), so Nextcloud shows it
  without a script of the app's own, on the web and in its mobile apps, and reloads it every
  minute.

## Unified search

`TaskSearchProvider` adds Minnodo to Nextcloud's search bar:

- finds tasks as the app's own search does (`Sync/Search`, tested against `testdata/search.json`),
  in every list the user has access to;
- open tasks first, by due date with those without one last; then completed tasks, the last
  completed first; otherwise by title;
- each result shows the title, and below it the list's name with the due date or *Completed*; it
  opens the task in the web client;
- inside Minnodo it comes first among the search providers;
- pages through the results with an offset as the cursor.

## Importing

What importing does is in the [specification](spec.md#importing), its requests in
[api.md](api.md#importing).

- `Import/ImportSource` is what a task app to import from offers: its lists, a page of the tasks of a
  list, and the files of a task, as the neutral classes `ImportedList`, `ImportedTask`,
  `ImportedStep` and `ImportedFile`. `Import/CodeSignIn` is signing in with a code. `ImportSources`
  lists the sources.
- `ImportService` writes them, whatever the source: as mutations the server makes
  (`MutationService::applyServer()`), so the rules and limits of any change apply, and the files with
  `AttachmentService`. It shortens texts that are too long, adds missing categories and leaves out
  reminders of the past. A task's clock is the moment it was created, so `createdAt` is right and any
  later change wins.
- The client asks for one list, page or task with files at a time, so no request takes long and the
  user sees how far it is. Nothing about an import is stored: the IDs are
  [derived](data-model.md#identifiers), so a step can be done again, and so can a whole import.
- What can pass does not end an import: when the source is busy, the connection breaks or a server
  does not answer in time, the client waits, says so, and does the step again (`runImport()`). A task
  or file that cannot be imported is left out and counted, and Nextcloud's log has the reason.
- `DoubleImports` cleans up after version 1.1.0, which added every task again each time it was
  imported. Importing a task now deletes the copies that version made of it, but only those nobody
  changed, completed, put in My Day or added something to. They are recognised by their clock: that
  version wrote as the device `server`, an import now writes as `import`.

**Another source** is a class in `Import/` that implements `ImportSource` and `CodeSignIn`, added to
`ImportSources`, with a help article in `docs/help/`, added to `src/model/help.ts`. The API and the web client then offer it by themselves. A source that gets its data
another way, such as from a file, needs an interface of its own next to `CodeSignIn`, and a first step
for it in `ImportDialog.vue`.

### Microsoft To Do

`MicrosoftTodo` talks to Microsoft Graph with Nextcloud's HTTP client, and `MicrosoftTask` turns a
task of Graph into an `ImportedTask`. It asks only for the permission `Tasks.Read`. The access lasts
about an hour and is not renewed; when it ends during an import, the user signs in again and the
import goes on.

An administrator sets it up once:

1. In [Microsoft Entra](https://entra.microsoft.com), under *App registrations*, make a new
   registration, with any name; users see it when they sign in. As supported account types choose
   *Any Entra ID Tenant + Personal Microsoft accounts*. A redirect URI is not needed.
2. In the registration, under *Authentication*, allow public client flows. A client secret is not
   needed.
3. Copy the *Application (client) ID* to Minnodo's administration page.

The Nextcloud server must be able to reach `login.microsoftonline.com` and `graph.microsoft.com`. When
Microsoft refuses, Nextcloud's log has its reason. An organisation can forbid signing in with a code,
or apps its administrator did not approve; its users then cannot import from their work account.

## Administration settings

A section "Minnodo" under Administration settings (`Settings/AdminSection`) with one page
(`Settings/Admin`, shown by the script `src/admin.ts`). Each change is saved at once with
`PUT /admin/settings` (see [api.md](api.md#administration)):

- the sync interval while an app is open (2–60 seconds, default 5);
- the largest attachment, in MB (default 25), with a warning when PHP's upload limit is lower;
- the space a user's attachments may take in total, in GB, with a switch for no limit (the
  default);
- the client ID for importing from [Microsoft To Do](#microsoft-to-do), with a link to where to get
  one;
- a warning when background jobs do not run with the system cron, with a link to the basic
  settings.

An administrator can hand the page to a group under *Administration privileges*, as for
Nextcloud's own pages: `AdminController` lets the members of that group in too
(`#[AuthorizedAdminSetting]`).

`AdminSettings` keeps the values in the app's configuration (`IAppConfig`), in seconds and bytes:
`poll_interval`, `max_attachment_size` and `attachment_quota`, which is left out for no limit; and `microsoft_client_id`, which is left out for no
import from Microsoft To Do.
`occ config:app:set` can set them too; a value set as text is read as a number.

A file larger than PHP's `upload_max_filesize` or `post_max_size`, or than a web server in front
of Nextcloud allows, never reaches Minnodo: the client is told it is too large.

## Web client

The web client is a single-page app in `src/`, built with Vite into `js/` and `css/`, and loaded by
`PageController` on `/apps/minnodo/` and every address below it.

### Structure

| Folder | Holds |
|---|---|
| `src/main.ts` | Starts Vue, Pinia and the router. |
| `src/admin.ts` | Starts the [administration page](#administration-settings) (`views/AdminSettings.vue`), a script of its own. |
| `src/router.ts` | The addresses, see below. |
| `src/store/` | Pinia stores: `sync` (all data from `/sync`, the cursor, the mutations on their way), `ui`. |
| `src/sound.ts` | The completion sound. |
| `src/api/` | Calls to the API, with `@nextcloud/axios` and `@nextcloud/router`, and the types of its data. |
| `src/model/` | Rules without Vue: merging server rows and mutations, the clock, UUIDs, positions, the order of the navigation, sorting, dates, repeat rules, the smart lists, the My Day suggestions, the themes, the categories and search. The rules shared with Android are tested against `testdata/`. |
| `src/views/` | The screens: smart lists, a list, search, joining with a link; and the administration page. |
| `src/components/` | Navigation and its search field, task row and task menu, task sidebar, suggestions panel, add-task bar, sort menu and sort bar, share dialog, settings dialog, theme dialog and theme background, print view, date and repeat menus, category menu, labels and settings, assign menu, the files of a task (`AttachmentList.vue`, with `attachments.ts`), the list of keyboard shortcuts, the import dialog; `drag.ts`, the dragging they share; `shortcuts.ts`, the keyboard shortcuts. |

### Addresses

| Address | Shows |
|---|---|
| `/apps/minnodo/` | My Day |
| `/apps/minnodo/suggestions` | My Day, with its suggestions in the sidebar |
| `/apps/minnodo/important`, `/planned`, `/assigned`, `/all`, `/completed` | The smart lists |
| `/apps/minnodo/lists/<listId>` | A list, the default list *Tasks* too |
| `…/tasks/<taskId>` after any of the above | The same, with the task open in the sidebar |
| `/apps/minnodo/search?q=…` | Search |
| `/apps/minnodo/invite/<token>` | Joining a list with a link |

### How it works

- At start the page gets the capabilities as initial state, then syncs from an empty cursor: the
  web client keeps no data between visits. The user's settings come with the sync, like
  everything else. Its device ID is a new random UUID for every page it loads.
- The `sync` store keeps the server's rows and, on top of them, the mutations the server's rows
  may not have yet. The screen shows the two together.
- Changes are shown at once and sent as mutations right away. A mutation stays on top until a sync
  that started after the server answered it has finished, so the screen never flips back while
  the change is on its way.
- A rejected mutation is dropped: the server's state shows again, and the user sees a short
  message.
- Mutations that do not reach the server stay queued and go with the next sync. The user is told
  once that there is no connection. The web client keeps queued mutations only while the tab is
  open.
- Polling follows [sync.md](sync.md#when-clients-sync): every *n* seconds while the tab is visible.
- Clicking a task opens it in the sidebar at its own address, so the browser's Back button closes
  it again. The title is saved with Enter, the note when it loses focus or another task opens,
  every other field at once. When the task is deleted, here or elsewhere, the sidebar closes.
- My Day and the smart lists are worked out in the browser from the synced rows, with the rules in
  `src/model/smartLists.ts` (the cases are in `testdata/smart-lists.json`). "Today" moves on with
  the first poll after midnight, so My Day starts empty again while the tab stays open. The first
  day of the week, for *Planned* and the days of a repeat, is Nextcloud's (`getFirstDay()` from
  `@nextcloud/l10n`, the same value as `firstDayOfWeek` in `/sync`). Setting a weekly repeat
  stores it in the rule as `weekStart`.
- The navigation shows My Day and the smart lists turned on in the
  [settings](spec.md#your-settings); with *Auto-hide empty smart lists*, only those with tasks.
  My Day and the smart list that is open are always shown. A smart list that is turned off can
  still be opened by its address.
- *Settings* at the bottom of the navigation opens the settings in `NcAppSettingsDialog`, with
  Nextcloud's switches. A change is saved at once, as a mutation. *Confirm before deleting*
  applies to lists, tasks, steps and files. *Add new tasks on top* applies to tasks typed in the
  add bar, also their place in My Day; a promoted step still goes to the bottom.
- Completing a repeating task creates the next task at once, in the same place in the list, as
  [sync.md](sync.md#repeating-tasks) describes, with copies of its steps, unticked. A task that
  already has its next task, because it was completed before, gets no second one.
- The steps are under the title in the sidebar, with a field below them that adds a step at the
  bottom and stays ready for the next one. A step's title is saved with Enter or when it loses
  focus; Escape puts it back. With a mouse, a step's menu shows when the pointer is on it: *Promote
  to task* adds a task with the step's title at the bottom of the same list and deletes the step.
  A task row shows how many of its steps are done ("1 of 3").
- The navigation shows the smart lists, the default list, and then the user's lists and groups in
  their order (`src/model/navigation.ts`). A group is an `NcAppNavigationItem` that can be folded;
  which groups are folded is kept in the browser's `localStorage`, not synced. *New group* is
  next to *New list* at the bottom. A group's menu has *Rename group* and *Ungroup lists*; a
  list's menu has its group, as radio buttons.
- Dragging uses the browser's own drag and drop (`src/components/drag.ts`): the item being
  dragged is kept in one place, so every drop target knows what it gets. Task rows are dragged
  whole; steps by a handle, which with a mouse shows when the pointer is on the step, so the
  title stays easy to select. A line shows where the item will land. In the navigation a task
  can be dropped on a list or on My Day; a list before or after another list, or into a group; a
  group before or after the lists and groups at the top level.
- Moving gives the item a position between its new neighbours. Lists that were never moved have
  no position; when an item lands among them, they get positions first, in the order shown.
- A list's sort is in its preferences, a smart list's in the settings. The sort menu and the
  *Sorted by …* bar above the tasks set them. Titles are compared with `Intl.Collator` in the
  user's Nextcloud locale. Tasks can be reordered only in a list's own order and in My Day's.
- A task's menu (`TaskMenu.vue`) is behind the ⋯ button of its row. With *Show right-click
  menus*, a right-click opens a second one where the pointer is: its button is out of sight at
  that point, so Nextcloud's popover opens there. A list, a group and a step open their own menu.
  *Move task to…* and *Copy task to…* put the lists in the menu's place, with a button back.
- Deleting a task puts the deletion among the mutations as *held*: the task is gone from the
  screen, but the deletion is not sent. Nextcloud's undo message (`showUndo` from
  `@nextcloud/dialogs`) drops the held mutation when the user undoes it, and sends it once the
  message is gone. Leaving the page or closing the tab (`pagehide`) sends held deletions at once,
  with whatever else is queued, in a request that outlives the page (`fetch` with `keepalive`):
  the browser would cancel an ordinary one.
- The bar to add a task has the same due date, reminder and repeat menus as the sidebar
  (`DueDateMenu.vue`, `ReminderMenu.vue`, `RepeatMenu.vue`). A task just added shows: the page
  scrolls its row into view as little as it takes (`revealTask.ts`), down to the bottom of a long
  list or up to its top with *Add new tasks on top*.
- *Pick a date* and *Pick a date & time* use Nextcloud's date picker, not the browser's, so their
  weeks start on the user's first day of the week (`getFirstDay()`). *Pick a date* opens it in the
  menu and takes a day as soon as it is clicked. *Pick a date & time* opens a dialog
  (`ReminderDialog.vue`) with the calendar and a time field below it: Nextcloud's own date and
  time picker takes a day only once a time is picked in a second step, which an inline picker
  never finishes.
- Reminders follow `src/model/reminders.ts` (the cases are in `testdata/reminders.json`). A
  reminder is set in the browser's time zone, which is stored with it. The choices are worked out
  each time the menu opens. A task row shows a bell with the reminder's day and time, and
  *Planned* holds tasks with only a reminder by the reminder's date. Completing a repeating task
  moves the user's own reminder to the next task.
  The web client shows no notifications of its own, of reminders or of activity: the server posts
  them as Nextcloud notifications. It ignores the events in `/sync`, which are for Android.
- The layout uses Nextcloud's components: `NcContent`, `NcAppNavigation` for the lists,
  `NcAppContent` for the list, `NcAppSidebar` for the task, `NcAppSettingsDialog` for the
  settings. Colours come from Nextcloud's theming variables, so dark mode and the server's theme
  just work.
- A list's page has its theme behind the tasks, which scroll over it. A colour is a tint of the
  palette colour mixed with Nextcloud's background colour (CSS `color-mix` with
  `--color-main-background`), so it is light in light mode and dark in dark mode; the list's name
  and its icon in the navigation take the colour mixed with `--color-main-text`, so they stay
  readable. `ThemeBackground.vue` draws a background's layers from `src/model/themes.ts` as SVG,
  at the size of the page, with the same tints. *Change theme* opens `ThemeDialog.vue`, an
  `NcDialog` with the colours and small pictures of the backgrounds.
- *Duplicate list* creates the copy, its tasks and their steps as mutations, one after another,
  and opens it.
- Categories follow `src/model/categories.ts` (the cases are in `testdata/categories.json`). The
  settings list them with `Intl.Collator` in the user's locale; a name is saved with Enter or when
  its field loses focus, and a name another category has is not saved. *Pick a category*
  (`CategoryMenu.vue`) is a menu of checkable buttons with a field for a new category.
  `CategoryLabel.vue` shows a name as a label: a tint of its colour with its colour mixed into the
  text colour, so it is readable in light and dark mode. Renaming a category sends a mutation for
  every task that has it, one after another.
- Search works in the browser on the synced rows, with the rules in `src/model/search.ts` (the
  cases are in `testdata/search.json`): words and texts are compared in lower case, after Unicode
  decomposition without the combining marks. `NavigationSearch.vue`, in the navigation's search
  slot, opens `/search?q=…` with the first letter and then follows the field with
  `router.replace`, so one Back leaves the search. A task opened from the results keeps `q` in its
  address, and so does closing the sidebar. On a phone, Enter closes the navigation, which covers
  the results (`toggle-navigation` on `@nextcloud/event-bus`).
- Keyboard shortcuts use `useHotKey` from `@nextcloud/vue`, which leaves keys typed in a field
  or behind a dialog alone and follows Nextcloud's setting that turns shortcuts off.
  `src/components/shortcuts.ts` adds that they wait while a menu is open, and holds the shortcuts
  for tasks, which `App.vue` uses; the add bar, the navigation, the search field and the
  sidebars have their own. T and D act on the task row with the focus (its `data-task-id`), or
  else on the task in the address. When the row with the focus moves away, as a completed task
  does, the focus goes to the row after it. `ShortcutSettings.vue` lists them in the settings.
- Sharing follows [the spec](spec.md#sharing-and-assigning). `src/api/share.ts` makes the calls
  of [Sharing](api.md#sharing); after each one the store syncs, so the screen shows what the
  server made of it. *Share list*, in the list's header and in its menu in the navigation, opens
  `ShareDialog.vue`, an `NcDialog`. There the owner searches users and groups with `NcSelect`
  and `/sharees`, Nextcloud's own search for sharing, adds and removes them, and makes, renews or
  turns off the invite link; a member sees who has the list and can leave it. Opening the dialog
  syncs, so whoever joined with the link is there. The header shows the avatars of the people
  with access, and the navigation a people icon. A member's menus have *Leave list* instead of
  rename, theme and delete.
- `InviteView.vue`, at `/invite/<token>`, asks the server about the link and shows the list, its
  owner and how many others have it, with *Join list*, or *Open list* for a member. A link that
  was turned off or replaced says so.
- A list given to the user after an earlier sync may have rows older than the cursor, so the
  store gets its snapshot after the pages of that sync, as [sync.md](sync.md#access-that-changes)
  describes. A snapshot that fails is tried again with the next sync. Lost access removes the
  list and everything in it. A change to it that is still queued is not dropped beforehand: the
  server rejects it, as it rejects any change to a list the user does not have. Members and task
  moves come with the sync like other rows.
- *Assign to* in the sidebar (`AssignMenu.vue`) shows in a shared list and for an assigned task.
  Each time it opens it asks `/lists/<id>/users` who has the list, since only the server knows the
  members of a group. A task row shows the assignee's avatar and name. In a shared list, the
  sidebar's footer says who created the task and who completed it.
- *Print list* uses the browser's printing. `PrintList.vue` puts a plain view of the list at the
  end of the page and marks the page with a class; its print style sheet then prints that view
  and nothing else. The view goes again after printing (`afterprint`).
- The files of a task are in the sidebar, after the categories (`AttachmentList.vue`). *Add file*
  opens the browser's file picker; files dropped onto the sidebar are added too. The store
  (`addAttachment`) refuses a file larger than `maxAttachmentSize` in the capabilities before
  sending it, shows the file with a spinner meanwhile, sends a task that is not on the server yet
  first, uploads the file with its new ID (`src/api/attachments.ts`) and then syncs, so the
  attachment arrives like any row. A 413 or 507, also from a web server in front of Nextcloud,
  becomes Nextcloud's error message with the reason. Deleting is a mutation, so the file is gone
  from the screen at once.
- Clicking a file opens it in Nextcloud's Viewer when the Viewer shows its type: images, videos,
  audio, and PDFs when the PDF viewer is there (`OCA.Viewer.openWith('pdf', …)`, so an office
  app does not take them). The Viewer gets the download address as the file's `source`, and the
  task's other files it shows to page through. Other files, and every file without the Viewer,
  are downloaded. `PageController` dispatches the Viewer's `LoadViewer` event when the Viewer is
  installed, as Mail does, so its scripts are on the page. The icons are Nextcloud's own for each
  type (`OC.MimeType.getIconUrl`).
- *Import* in the settings (`ImportSettings.vue`) shows when `GET /imports` has a source. It opens
  `ImportDialog.vue`, which shows the code and checks whether the user has signed in, lets them choose
  lists, and then goes through the import with `src/model/imports.ts`. That keeps how far it is and
  moves on only after a step succeeded, so *Try again* goes on where it was. While it runs the dialog
  has no close button, and the browser asks before the page is left. The new tasks come with the
  usual polling. Closing the dialog makes the server forget the access.
  *Help with importing* opens the article in [`help/`](help/) in the user's language, on GitHub;
  `src/model/help.ts` has the addresses, and its test checks that the files exist.
- The completion sound is made in code with the Web Audio API (`src/sound.ts`): two short rising
  tones, so there is no sound file to ship or license. It plays when the user completes a task
  that was open. The theme backgrounds are drawn in code too; see [Themes](data-model.md#themes).

## Tests and code style

- **PHP**: PHPUnit in `tests/`, which runs inside a Nextcloud server: unit tests in
  `tests/Unit/`, with Nextcloud's services replaced by stubs, and integration tests in
  `tests/Integration/`, with the real services and database. Psalm at its strictest level, with
  Nextcloud's public API from `nextcloud/ocp` (the oldest supported version) and `doctrine/dbal`
  in the version Nextcloud ships, because the public API uses its types; code style with
  `nextcloud/coding-standard`. Each tool has its own folder in `vendor-bin/`
  (`bamarni/composer-bin-plugin`), so their dependencies cannot clash.
- **TypeScript and Vue**: Vitest for `src/model/` and the stores; ESLint with Nextcloud's
  configuration; `vue-tsc` for the types.
- **Shared cases** in `testdata/` (repeat rules, positions, settings, sorting, smart lists,
  merging) are run by the TypeScript tests and by Android's tests, so both clients follow the
  same rules.

How to run all of this is in [development.md](development.md).
