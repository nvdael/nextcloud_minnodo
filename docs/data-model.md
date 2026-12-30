# Data model

The data Minnodo stores, on the server and on Android. The server's tables are the source of
truth; Android keeps a copy with the same shape (see [android.md](android.md#local-database)).
How changes travel between them is in [sync.md](sync.md).

## Shared and personal data

Some data belongs to a list and is the same for every member. Other data belongs to one user,
even inside a shared list. This split follows To Do:

| Shared by all members of a list | Personal to each user |
|---|---|
| The list: name, theme, members, invite link | Where the list is in your navigation, and in which group |
| Tasks: title, note, importance, due date, repeat, categories, assignment, completion, order | Your list groups |
| Steps | How you sort and show a list |
| Attachments | Whether a task is in your My Day, and its place there |
| | Your reminder on a task |
| | Your categories and their colours |
| | Your settings |
| | Your activity notifications |

## Entities

Field names are given as the API uses them (camelCase). The tables use the same names in
snake_case, except a task's `repeat`, which is the column `repeat_rule`. How the server stores
each kind of value is in [nextcloud-app.md](nextcloud-app.md#database).

### List (`minnodo_lists`)

| Field | Type | Notes |
|---|---|---|
| `id` | UUID | |
| `ownerId` | user ID | Changes only when ownership is handed over. |
| `name` | string, 1–255 | May start with an emoji, which clients show as the icon. |
| `theme` | string | `color:<name>` or `background:<name>`; see [Themes](#themes). |
| `isDefault` | boolean | The user's list *Tasks*. Exactly one per user; never shared, renamed or deleted. The server stores the name `Tasks`; clients show the name in the user's language. |
| `inviteToken` | string or null | 32 random characters; null when the link is off. Only the owner sees it. |
| `createdAt` | timestamp | |

### Member (`minnodo_members`)

Who the owner gave access to. The owner is not a member row.

| Field | Type | Notes |
|---|---|---|
| `id` | UUID | |
| `listId` | UUID | |
| `type` | `user` or `group` | |
| `principal` | user ID or group ID | |
| `state` | `member` or `left` | `left` records a user who left a list they had through a group. |
| `addedBy` | user ID | |
| `createdAt` | timestamp | Used to pick the new owner when the owner is deleted. |

Only the server writes member rows, through the [sharing endpoints](api.md#sharing). A row never
changes: removing a member deletes it, and adding them again makes a new one. The API adds the
member's `displayName`, which is not stored.

### Access (`minnodo_access`)

Derived, never sent by clients: which users can see which list, worked out from the owner, the
member rows and Nextcloud's groups. The server rebuilds the rows of a list when its members
change, and the rows of a user when their groups change. Sync and every permission check read
this table.

| Field | Type | Notes |
|---|---|---|
| `listId` | UUID | |
| `userId` | user ID | |
| `role` | `owner` or `member` | |
| `granted` | boolean | `false` once access is lost; kept so sync can tell the client. |

### List preferences (`minnodo_list_prefs`), personal

One row per user and list, only when the user has something set. A list without a row has the
defaults: at the top level, never moved, in its own order, with its completed tasks shown. A row
is never deleted; a client changes its fields instead.

| Field | Type | Notes |
|---|---|---|
| `listId` | UUID | Together with the user, the key. A list the user has access to. |
| `groupId` | UUID or null | The user's list group. Null, or a group that is deleted: at the top level. |
| `position` | position key or null | Order in the navigation, within the group or at the top level. Null until the list is moved: such lists come after the others, the oldest first. |
| `sortBy` | `manual`, `importance`, `dueDate`, `myDay`, `title`, `createdAt` | `manual` (the default) is the user's own order. |
| `sortReversed` | boolean | The other way round from the sort's natural direction; see [Sorting](#sorting). Default false. |
| `showCompleted` | boolean | Default true. |

### List group (`minnodo_list_groups`), personal

| Field | Type | Notes |
|---|---|---|
| `id` | UUID | Made by the client, like a list's; unique across all rows. |
| `name` | string, 1–255 | |
| `position` | position key | Among the top-level lists and groups. |

Deleting a group leaves its lists in the navigation: a list whose group is deleted is at the top
level. Clients move the lists out first (*Ungroup lists*), so they keep their place. Whether a
group is collapsed is kept on the device only.

### Task (`minnodo_tasks`)

| Field | Type | Notes |
|---|---|---|
| `id` | UUID | |
| `listId` | UUID | |
| `title` | string, 1–1000 | |
| `note` | string, up to 50,000 | Plain text. |
| `important` | boolean | The star. |
| `dueDate` | date or null | `YYYY-MM-DD`, no time, no time zone. |
| `repeat` | object or null | See [Repeat rules](#repeat-rules). |
| `categories` | list of strings | Category names; see the [specification](spec.md#categories). |
| `assigneeId` | user ID or null | Must have access to the list. |
| `position` | position key | Manual order in the list. |
| `completedAt` | timestamp or null | |
| `completedBy` | user ID or null | |
| `previousId` | UUID or null | For a repeating task: the task it was created from. |
| `createdAt` | timestamp | |
| `createdBy` | user ID | |

### Step (`minnodo_steps`)

| Field | Type | Notes |
|---|---|---|
| `id` | UUID | |
| `taskId` | UUID | The task it belongs to; it never changes. |
| `title` | string, 1–1000 | |
| `done` | boolean | |
| `position` | position key | Order in the task. |

### Task preferences (`minnodo_task_prefs`), personal

One row per user and task, only when the user has something set.

| Field | Type | Notes |
|---|---|---|
| `taskId` | UUID | Together with the user, the key. |
| `myDayDate` | date or null | The task is in My Day when this is today in the user's time zone. |
| `myDayPosition` | position key or null | Order in My Day. |
| `reminderAt` | timestamp or null | The moment of the reminder (UTC). |
| `reminderTimeZone` | IANA time zone or null | The zone the reminder was set in, to move it along with a repeat. |

The server also keeps, in the same table and not sent to clients, when it handled the reminder
(`reminder_handled_at`): when it posted the Nextcloud notification, or passed it by because the
task was completed, the settings were off or the reminder was more than a day old. A new value of
`reminderAt` clears it.

### Category (`minnodo_categories`), personal

| Field | Type | Notes |
|---|---|---|
| `id` | UUID | |
| `name` | string, 1–100 | Unique among the user's categories that are not deleted, ignoring case. |
| `color` | string | One of the colour names of the palette; see [Themes](#themes). `blue` when a new category has none. |

A new user gets To Do's six categories with their first sync, named in their Nextcloud language
then: *Blue category*, *Green category*, *Orange category*, *Purple category*, *Red category*
and *Yellow category*, each in its colour. A client shows a colour it does not know in gray.
`testdata/categories.json` holds the cases of the colour a name shows in, of giving a task a
category or renaming one on it, and of the colour a new category gets.

### Attachment (`minnodo_attachments`)

| Field | Type | Notes |
|---|---|---|
| `id` | UUID | Also the file's name in the app's data folder. |
| `taskId` | UUID | |
| `name` | string | The original file name, without folders; at most 255 characters. |
| `mimeType` | string | Given by the server from the name. |
| `size` | integer | Bytes; at most the administrator's limit (25 MB by default). |
| `uploadedBy` | user ID | Who added it; the file counts towards their attachment quota. |
| `createdAt` | timestamp | |

Only the server writes these rows: an upload creates one, and a client can only delete one. The
file itself is not part of the row; it is downloaded separately (see
[api.md](api.md#attachments)).

### Setting (`minnodo_settings`), personal

One row per user and setting, only when the user changed it; the value is JSON. The settings and
their defaults are in the [specification](spec.md#settings) and in `testdata/settings.json`. A
setting without a row has its default. Each smart list has a setting of its own, so that turning
two of them on or off on two devices merges like any two fields.

| Key | Value |
|---|---|
| `confirmDelete` | boolean |
| `addToTop` | boolean |
| `starredToTop` | boolean |
| `completionSound` | boolean |
| `dueTodayInMyDay` | boolean |
| `showImportant`, `showPlanned`, `showAssignedToMe`, `showAll`, `showCompleted` | boolean: whether the smart list is shown |
| `autoHideEmptySmartLists` | boolean |
| `remindersEnabled` | boolean |
| `sharedListActivity` | boolean |
| `nextcloudNotifications` | boolean |
| `rightClickMenus` | boolean (web only) |
| `myDaySortBy`, `importantSortBy`, `assignedToMeSortBy`, `allSortBy` | the smart list's sort, as a list's `sortBy`; each offers only the orders in `sortOrders` of `testdata/settings.json` |
| `myDaySortReversed`, `importantSortReversed`, `assignedToMeSortReversed`, `allSortReversed` | boolean, as a list's `sortReversed` |

### Event (`minnodo_events`), personal

Activity in shared lists, one row per recipient. Written by the server only, and only for
recipients who have *Shared list activity* on; kept for 30 days. See
[the specification](spec.md#activity-in-shared-lists) for who gets which event.

| Field | Type | Notes |
|---|---|---|
| `id` | UUID | |
| `type` | `memberJoined`, `listShared`, `taskAdded`, `taskCompleted`, `taskUncompleted`, `taskDeleted`, `taskAssigned` | |
| `listId` | UUID | |
| `taskId` | UUID or null | |
| `taskTitle` | string or null | Kept so the event still reads well after the task is deleted. |
| `actorId` | user ID | Who did it. |
| `createdAt` | timestamp | |

The server also keeps, in the same table and not sent to clients, which combined Nextcloud
notification an event of activity belongs to (`notification`: the ID of the first event of it).
Events have no field clocks and are never deleted by clients, so they have no `field_clock` or
`deleted_at`.

### Tables for sync only

| Table | Holds |
|---|---|
| `minnodo_counter` | The change counter, and the number up to which the clean-up removes tombstones. See [sync.md](sync.md#change-numbers) and [Tombstones](sync.md#tombstones-and-full-resync). |
| `minnodo_task_moves` | Task ID, the list it left, and `seq`: tells members of the old list that a task is gone. See [sync.md](sync.md#tasks-that-leave-your-sight). |

## Columns every synced table has

| Column | Purpose |
|---|---|
| `seq` | The change number: a 64-bit integer, higher for every write. See [sync.md](sync.md#change-numbers). |
| `field_clock` | JSON: for each field, the clock (moment and device) of the change that last set it. See [sync.md](sync.md#merging-changes). |
| `deleted_at`, `deleted_by` | Set when the row is deleted. The row is kept as a tombstone for at least 90 days, so every device learns about the deletion. |

Tables with a user in their key (`list_prefs`, `task_prefs`, `settings`, `list_groups`,
`categories`, `events`) also have `user_id`.

## Identifiers

- **IDs are UUIDs** made by whoever creates the row, usually the client. A client can then create
  lists, list groups, tasks and steps offline without asking the server for an ID. The other
  personal tables are keyed by the user and the row they belong to.
- **New IDs are version 7 UUIDs** (time-ordered), which keeps database indexes compact.
- **Derived IDs are version 5 UUIDs** in Minnodo's namespace,
  `79e4825a-290e-491e-b125-5d3824de561b`. They are used where two devices must arrive at the same
  ID independently:
  - the next task of a repeating task: name `"<previous task ID>/next"`;
  - a step of that next task: name `"<next task ID>/<previous step ID>"`;
  - a list or task that an [import](nextcloud-app.md#importing) makes: name
    `"import/<user ID>/<source>/<list or task>/<number>/<ID in the source>"`. `<number>` is 1, and one
    higher each time the user deleted the one before. Importing again then adds nothing twice;
  - a step or file of an imported task: name `"<task ID>/<step or file>/<ID in the source>"`.
- The server checks that a new ID is a valid UUID and not in use by another kind of row.

## Positions

Manual order (tasks, steps, lists, groups, My Day) uses **position keys**: strings that sort in
the intended order by plain byte comparison. To place an item between two others, the client
makes a key between theirs; no other item changes. This is the "fractional indexing" technique.

- Keys use the characters `0-9`, `A-Z` and `a-z`, in ASCII order.
- Keys are made with the algorithm of David Greenspan's "Implementing Fractional Indexing". A key
  is an integer part, whose first letter gives its length, followed by a fraction that never ends
  in `0`. The first key is `a0`; adding at the end counts up (`a1`, `a2`, … `az`, `b00`), so a long
  list keeps short keys.
- When two devices make the same key, the item with the lower ID comes first.
- The server refuses a key that this algorithm cannot make, such as `zz` (shorter than its integer
  part) or `a00` (a fraction ending in `0`): a client cannot place anything next to it.
- The algorithm is implemented in TypeScript and Kotlin, and both are tested against the same
  cases in `testdata/positions.json`.
- The server makes keys only for what it imports, from a number instead of two neighbours: a task's
  from the moment it was created (`h` and eight digits), so the oldest comes first and all come after
  the tasks that are there; a step's from its index (`b` and two digits).
- A list that was never moved has no position. When the user drags an item in among such lists,
  the client first gives them positions in the order they are shown.

## Sorting

A list, or a smart list, is sorted by one key; tasks that are equal on it keep their own order.
The natural direction of each key:

| `sortBy` | First |
|---|---|
| `manual` | The user's own order (positions). |
| `importance` | Starred tasks. |
| `dueDate` | The earliest due date. Tasks without a due date come last, also when reversed. |
| `myDay` | Tasks in the user's My Day today. |
| `title` | A to Z, as the user's language sorts, ignoring case. |
| `createdAt` | The newest. |

`sortReversed` turns the natural direction round; it does nothing with `manual`. The setting
*Move starred tasks to top* applies only with `manual`. `testdata/sorting.json` holds the cases,
shared by the Kotlin and TypeScript tests.

## Repeat rules

```json
{ "frequency": "weekly", "interval": 2, "weekdays": ["sa", "su"], "weekStart": "su" }
```

| Field | Values |
|---|---|
| `frequency` | `daily`, `weekly`, `monthly`, `yearly` |
| `interval` | 1–999: every *n* days, weeks, months or years |
| `weekdays` | Only for `weekly`: the days, `mo` to `su`, each once. Empty or missing: the weekday of the due date. The server sends them in the order `mo` to `su`. |
| `weekStart` | Only for `weekly`: the day its weeks start on, `mo` to `su`. Clients set it to the first day of the week of whoever sets the rule. Missing: `mo`. |

The choice *Weekdays* in the interface is `weekly`, interval 1, Monday to Friday. How the next
date is found is in the [specification](spec.md#repeating-tasks). For `weekly` with an interval
above 1, weeks start on `weekStart` and are counted from the week of the current due date: the
next date is a later chosen day in that week, or a chosen day in the week *interval* weeks on.
With interval 1 the start of the week makes no difference. Every rule counts from the current due date only, so *monthly* from 31 January gives
28 February and then 28 March.

`testdata/repeat.json` holds the cases of the next due date and of the [derived IDs](#identifiers)
of the next task and of its steps, shared by the Kotlin and TypeScript tests.

## Themes

A theme is `color:<name>` or `background:<name>`.

- **Decided:** the colours are a fixed palette of ten names (`blue`, `purple`, `pink`, `red`,
  `orange`, `yellow`, `green`, `teal`, `gray`, `brown`). Each client maps a name to colours that
  fit its platform and work in light and dark mode. Categories use the same names.
- **Decided:** a background is a gradient or simple shapes in colours of the palette. Each
  client draws it in code, so there are no image files and it works in light and dark mode. The
  names and how each background looks are fixed when they are built, and the same on every
  client.
- The backgrounds are `sunrise`, `ocean`, `forest`, `bubbles`, `dusk` and `autumn`.
  `testdata/themes.json` describes each one, and both clients are tested against it:
  - its **accent**, a palette colour for the list's name and icon;
  - its **layers**, drawn in order, each over the ones before: a *fill* that covers the whole
    area, a *linear* gradient between two points with colour stops, or a *circle* with a centre
    and a radius, with an opacity. Points are fractions of the width and the height from the top
    left; a radius is a fraction of the shorter side.
- A client draws a palette colour lighter in light mode and darker in dark mode, so the tasks
  stay readable on any theme.
- **Decided:** a client that does not know a theme, such as one added in a later version, shows
  `color:blue`. That leaves room for other kinds later, such as uploaded images.
- The server accepts any name of at most 50 lower-case letters, digits and hyphens that starts
  with a letter, so a new theme needs no new server. A new list gets `color:blue` when the client
  sends no theme.

## Time

- **Timestamps** are UTC, in ISO 8601 with milliseconds in the API (`2026-12-14T09:30:00.000Z`).
- **Dates** (`dueDate`, `myDayDate`) are calendar dates without a time zone.
- **"Today"** is the date in the user's time zone: the device's on Android, the browser's on the
  web, and the Nextcloud user setting `core`/`timezone` on the server (for the dashboard widget,
  search results and notification texts).

## Limits

| What | Limit |
|---|---|
| List and group names | 255 characters |
| Task and step titles | 1,000 characters |
| Note | 50,000 characters |
| Position key | 255 characters |
| Steps per task | 100 |
| Categories per task | 25 |
| Category names | 100 characters |
| Attachment | 25 MB by default (administrator setting) |
| Attachment names | 255 characters |
| Attachments per user, in total | The sum of `size` over the user's attachments (`uploadedBy`) that are not deleted. No limit by default (administrator setting). |

The server rejects a change that breaks a limit; see [api.md](api.md#errors).
