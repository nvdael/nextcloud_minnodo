# Sync protocol

How the clients and the server keep the same data. The endpoints are in [api.md](api.md); the
data is in [data-model.md](data-model.md).

## In short

- The server gives every change a **change number** (`seq`). A client asks for everything that
  changed since the last number it saw, and gets the **current state** of those rows.
- A client sends its own changes as a list of **mutations**. Each mutation carries a **clock**.
  The server merges them **per field**: the change with the latest clock wins. Deleting wins over
  everything.
- Android keeps unsent mutations in an **outbox** and shows its data as "server state plus
  outbox". The web client sends every mutation at once. Both hold back a task's deletion while the
  user can still undo it.
- Nothing is pushed: clients ask for changes when they open, after each change of their own, every
  few seconds while open, and on Android every 15 minutes in the background.

## Change numbers

- The server keeps one counter for the whole app (`minnodo_counter`). Every row it writes gets
  the next number in its `seq` column.
- A write takes the counter with a row lock and keeps it until the transaction commits. Writes
  therefore commit in the order of their numbers, and a client can never skip a number that
  commits later. Minnodo's scale (see [architecture.md](architecture.md#scale)) makes this lock
  harmless.
- A read takes no lock. It reads the committed counter first and returns rows up to that number
  only: every number up to it belongs to a write that has committed, so nothing is missed while
  others write.
- The client stores the highest number it has processed as its **cursor**. The API hands the
  cursor out as an opaque string; clients must not parse it.

## Reading changes

`GET /sync?cursor=<cursor>` returns, in order of `seq`, every row with a number above the cursor
that the user may see:

| Rows | Visible when |
|---|---|
| lists, members | the list is in the user's access |
| tasks | the task's list is in the user's access |
| steps, attachments | their task's list is in the user's access |
| access | it is the user's own row |
| list preferences, list groups, task preferences, categories, settings, events | they are the user's own |
| task moves | see [Tasks that leave your sight](#tasks-that-leave-your-sight) |

- **Rows are complete**: each carries all its fields and its `seq`, not a patch. A client keeps an
  incoming row only if its `seq` is higher than that of the copy it has.
- **Deleted rows** come with `deletedAt` set. The client deletes its copy, and everything under it
  (a list's tasks, a task's steps and attachments).
- **A step can come before its task**, in an earlier page, when the task changed after the step.
  The client keeps it until the last page; a step whose task is still missing then belongs to a
  task that was deleted, and the client drops it. The same goes for an attachment.
- **A task that moves to another list** gets a new change number, and so do its steps and
  attachments, so that whoever has the new list but not the old one gets them all.
- **People**: the response includes the display names of all users its rows mention.
- **Paging**: at most `limit` rows per response (1,000 by default). When there are more,
  `hasMore` is true and the client asks again with the new cursor.
- The **invite token** of a list is only sent to its owner.

The first sync of a device uses an empty cursor and receives everything the user can see,
deleted rows included.

## Access that changes

The `access` rows tell a client which lists it may have.

- **Access granted** (`granted: true`, a list the client does not have): the client fetches the
  whole list with `GET /lists/{id}/snapshot`. That is needed because the list's rows may have
  numbers below the client's cursor. A client that is doing its first sync skips this: it gets
  everything anyway.
- **Access lost** (`granted: false`): the client deletes the list and everything in it from its
  copy, and drops outbox mutations for it.

The server writes access rows when the owner adds or removes members, when someone joins with the
link or leaves, when Nextcloud adds a user to a group or removes one, when a group is deleted,
and when ownership is handed over. Whoever loses access is no longer assigned the list's tasks:
the server clears those assignments in the same transaction.

### Tasks that leave your sight

When a task moves from list A to list B, someone who has A but not B no longer sees the task, and
would never hear that it is gone. The server therefore writes a **task move** row
(`minnodo_task_moves`: task ID, from list, `seq`). A client receives it when it has access to the
"from" list but not to the task's current list, and then deletes the task from its copy.

## Sending changes

`POST /sync` sends a batch of mutations, in the order they were made:

```json
{
  "deviceId": "3f1c9e2a-…",
  "mutations": [
    { "type": "task", "op": "upsert", "id": "0193c1f0-…", "clock": 1797240600123,
      "fields": { "listId": "0193c1e2-…", "title": "Milk", "position": "a1" } },
    { "type": "taskPref", "op": "upsert", "id": "0193c1f0-…", "clock": 1797240600123,
      "fields": { "myDayDate": "2026-12-14" } },
    { "type": "step", "op": "delete", "id": "0193c1f7-…", "clock": 1797240600200 }
  ]
}
```

- **`type`**: `list`, `listPref`, `listGroup`, `task`, `step`, `taskPref`, `category`,
  `attachment` (delete only) or `setting`. For `listPref` and `taskPref` the `id` is the list's or
  the task's; the user is always the caller. For `setting` the `id` is the key.
- **`op`**: `upsert` creates the row or changes the given fields; `delete` deletes it.
- **`id`**: a UUID in lower case; for `setting` the key, such as `confirmDelete`.
- **`fields`**: only the fields that changed. A new row needs its required fields. A field the
  server does not know, or one clients may not write (such as `ownerId`, `createdAt` or
  `completedBy`), makes the mutation `invalid`.
- **`clock`**: milliseconds, see [Clocks](#clocks). The device in the clock is the batch's
  `deviceId`.

The server handles each mutation on its own and answers per mutation:

| Result | Meaning | What the client does |
|---|---|---|
| `applied` | Merged (some fields may have lost to newer changes). | Removes it from the outbox. |
| `ignored` | Nothing to do: the row is deleted, a row to delete does not exist, or every field lost. | Removes it from the outbox. |
| `rejected` | Not allowed or not valid; a `reason` says why: `forbidden` (no access, or not the owner), `notFound` (the list does not exist for the caller), `invalid` (a value is not valid) or `limit` (a value breaks a [limit](data-model.md#limits)). | Removes it from the outbox; the next sync restores the server's state. A rejected new row is deleted locally. |

Applying the same mutation twice changes nothing, so a client that is not sure whether a batch
arrived simply sends it again.

Sharing, joining, leaving and uploading attachments are not mutations: they need the server
there and then, and have their own endpoints (see [api.md](api.md)).

## Merging changes

- **Per field, the latest clock wins.** Each row keeps, per field, the clock of the change that
  set it (`field_clock`: the moment and the device). A field in a mutation is applied only if the
  mutation's clock is later. A field that no change has set yet, such as a default, loses to any
  change. Two people who change different fields of the same task both keep their change.
- **Deleting wins.** Once a row is deleted, later mutations on it are ignored, whatever their
  clock. There is no undelete; "undo" in the clients works by not sending the deletion yet (see
  the [specification](spec.md#working-with-tasks)).
- **Creating an existing row** merges like an update. This is how two devices that create the
  same derived ID end up with one row.
- **Rules the server adds**:
  - moving a task to another list clears its assignment (with the mutation's clock), as in To Do,
    unless the same mutation sets a new assignee. It also gives the task's steps new change
    numbers, so the members of the new list receive them;
  - a task can only move to a list the caller has access to, and an assignee must have access to
    the list. Otherwise that field is left out and the rest of the mutation is applied; when
    nothing is left, the mutation is rejected (`notFound` for the list, `invalid` for the
    assignee);
  - completing or reopening a task sets `completedBy` to the caller, or back to null;
  - `createdAt` of a new row is the clock of the mutation that created it, and `createdBy` (or a
    list's `ownerId`) is the caller;
  - only the owner may change a list's name and theme, or delete it; for others the mutation is
    rejected (`forbidden`);
  - the default list cannot be renamed or deleted (`forbidden`); its theme can change;
  - deleting a list deletes its tasks too, each with a change number of its own;
  - a user's preferences for a task (`taskPref`) are never deleted: a `delete` is `invalid`, and
    a client clears them by setting their fields to null. They can be set only for a task in a
    list the caller has (`notFound` when the task does not exist, `forbidden` without access); for
    a deleted task the mutation is ignored. A new row with no fields set is ignored too.
    `reminderTimeZone` must be a time zone the server knows by its IANA name (`invalid`
    otherwise);
  - steps can be added, changed and deleted only for a task in a list the caller has (`notFound`
    when the task does not exist, `forbidden` without access); for a deleted task the mutation is
    ignored. A step stays with its task: a mutation that names another `taskId` is `invalid`. A
    task has at most 100 steps that are not deleted; a new step beyond that is rejected (`limit`);
  - deleting a task leaves its steps as they are; clients delete them along with the task;
  - a user's preferences for a list (`listPref`) are never deleted either: a `delete` is
    `invalid`, and a client changes their fields instead. They can be set only for a list the
    caller has (`notFound` when the list does not exist, `forbidden` without access); for a
    deleted list the mutation is ignored. A new row with no fields set is ignored too;
  - a list group is the caller's own: a new group's ID must not be in use by any other row, also
    not by someone else's group (`invalid`). Deleting it wins like any deletion; deleting a group
    the caller does not have is ignored. The server leaves the lists in it as they are: a list
    whose group is deleted is at the top level, and clients move the lists out first to keep their
    place;
  - a category is the caller's own, like a list group: a new category's ID must not be in use by
    any other row (`invalid`). Two of the caller's categories that are not deleted never have the
    same name, ignoring case: a new category or a new name that another one has is `invalid`. The
    name of a deleted category is free again. Deleting a category leaves the tasks as they are:
    they hold names, not IDs;
  - settings are never deleted either: a `delete` is `invalid`, and a client changes a setting by
    setting its `value`. Only the keys in [data-model.md](data-model.md#setting-minnodo_settings-personal)
    are settings, each with a value of its kind; anything else is `invalid`. A sort setting takes
    only the orders its smart list offers. A new row without a value is ignored.

### Clocks

A clock is a moment in milliseconds since 1970, made by the device, plus the device's ID:

- **Device time, corrected.** Each sync response carries `serverTime`. The client estimates
  `offset = serverTime − (time the request was sent + time the response arrived) / 2` and uses
  `now + offset`. A phone with a wrong clock thus still stamps its changes in server time.
- **Never backwards.** A device uses `max(now + offset, last clock + 1)`.
- **Ties** (the same millisecond) are won by the higher device ID.
- **Changes the server makes itself** (handing over a list, turning its invite link on or off,
  clearing assignments when a member leaves, copying reminders to a repeating task) use the
  server's own time and the device ID `server`. What an
  [import](nextcloud-app.md#importing) writes has the moment the task was created and the device ID
  `import`.

## Local state on Android

- The local database holds the **server state**: the rows as last received.
- The **outbox** holds the mutations not yet acknowledged, in order. One the server applied stays
  until a pull that started after the server answered has finished: by then the server rows
  include it.
- Screens show the server state with the outbox applied on top. When new server rows arrive, the
  view is rebuilt from them plus the remaining outbox, so a local change never flickers away
  while it is on its way.
- The outbox survives restarts. Mutations for a list the user lost access to are dropped.
- A task's deletion that the user can still undo is held in memory, not in the outbox: the view
  leaves the task out. It goes into the outbox once the undo message is gone, and when the app goes
  to the background, before Android may stop it. Undo drops it, and the task is back.

## Repeating tasks

Completing a repeating task creates the next one on the device that completes it, also offline:

1. The device marks the task completed.
2. It creates the next task with the derived ID `uuid5(namespace, "<task ID>/next")`, the next due
   date, `previousId` set, and copies of the steps with derived IDs (see
   [data-model.md](data-model.md#identifiers)).
3. It moves its own reminder, if it had one, by as many days as the due date moved.

Two devices that complete the same task offline create the same IDs, so the server ends up with
one next task. When the server receives the first creation of a task with `previousId`, it also
moves the reminders of the *other* users who had one on the previous task, and who have the next
task's list. A user's reminder moves in the time zone it was set in, so it keeps its time of day
across a change to or from summer time (the cases are in `testdata/reminders.json`).

The *Mark as completed* button of a Nextcloud notification completes a task on the server
(`POST /tasks/{taskId}/complete`). For a repeating task the server then does what a device does:
it creates the next task with the same derived IDs, and moves the reminders of *everyone* who had
one.

## Attachments

- **Uploading** goes through `POST /tasks/{taskId}/attachments`, outside the mutation batch,
  with an ID the client made. The upload creates the attachment row; sending it again with the
  same ID returns that row. The task must be on the server first: a client sends the mutations
  made before the upload, the new task among them, and then uploads. The new row reaches the
  client with the next sync, like any row.
- On Android a file added offline waits in the outbox (as a file in the app's storage) and is
  uploaded before the mutations made after it. Until the server's row arrives the file shows as
  an attachment of its task; deleting it before it is uploaded takes back its upload
  ([android.md](android.md#attachments)).
- An upload the server refuses because of a limit (`tooLarge`, `quotaExceeded`) is not retried:
  the client drops the attachment from the task and tells the user why.
- **Deleting** is a normal mutation (`type: attachment`, `op: delete`), allowed for every member
  of the list. Upserting an attachment is `invalid`: only an upload makes one. The server removes
  the file at once and keeps the row as a tombstone.
- **Deleting a task or a list** deletes the files of its tasks at once, and their rows become
  tombstones, each with a change number of its own. So does deleting the lists of a deleted user
  that nobody takes over.
- Duplicating a list, copying a task and the next task of a repeating task do not copy the
  attachments.

## When clients sync

| Client | When |
|---|---|
| Android, app visible | At start; right after each own change (after a short pause, to batch a burst of changes); and every *n* seconds, *n* being the administrator's interval (5 by default). |
| Android, in the background | Every 15 minutes with WorkManager, when there is a network. After a sync, alarms, notifications and widgets are updated. |
| Web client, tab visible | At start; after each own change; every *n* seconds. |
| Web client, tab hidden | Not at all; it syncs at once when the tab becomes visible again. |

A sync with nothing new returns an empty response quickly.

## Tombstones and full resync

- A deleted row stays as a **tombstone** for at least **90 days**, so that every device hears of
  the deletion.
- Every day the server's clean-up notes the change counter. It then removes for good every
  tombstone with a number up to the one it noted 90 days before, with everything under it: a
  list's tasks, members, access rows and list preferences; a task's steps, attachments, task moves
  and task preferences. Access rows that no longer grant access, and task moves, up to that number
  go too.
- It goes by that number and not by `deletedAt`: a device that was offline sends the moment it
  deleted something, which may be long ago, and its deletion gets a new number.
- The server remembers the number it removes up to (`minnodo_counter`), and raises it before it
  removes anything.
- A client whose copy is older than that number gets `resyncRequired: true`. It then throws away its
  server state (keeping the outbox), syncs from an empty cursor, and sends its outbox again.
- A client that pages through changes counts from where it started, which its cursor keeps: a
  first sync is never told to start over, however old its pages are.
- The same job deletes events older than **30 days**; clients ignore older events themselves, so
  that deletion does not count towards the number.
- A device that was offline for less than 90 days never needs this.

## Edge cases

| Case | Outcome |
|---|---|
| Two people change the title of the same task offline. | The later change wins. |
| One completes a task, the other changes its title, both offline. | Both changes stay. |
| One deletes a task, the other edits it, both offline. | The task is deleted; the edit is ignored. |
| A member is removed while their phone is offline with changes for that list. | Their mutations are rejected; the list disappears from their phone at the next sync. |
| A list is deleted while a member adds tasks to it offline. | The new tasks are rejected; the list disappears. |
| A task is moved to a list someone has no access to. | It disappears for them through a task move row. |
| A phone's clock is an hour off. | The correction with `serverTime` makes its clocks right. |
| A phone that was offline for more than 90 days changes a task that was deleted, and removed by the clean-up, meanwhile. | The change is rejected, as it lacks what a new task needs; the phone syncs anew and the task is gone. |
