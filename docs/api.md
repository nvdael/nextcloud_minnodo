# API

The HTTP API of the Nextcloud app, used by the web client and Android alike. The rules behind
`/sync` are in [sync.md](sync.md); the fields are in [data-model.md](data-model.md).

The authoritative description is generated from the controllers with Nextcloud's
`openapi-extractor`: `nextcloud/openapi.json` for users, `nextcloud/openapi-administration.json` for
[administrators](#administration), and `nextcloud/openapi-full.json` with both. This page explains
the API; when they differ, the code and the generated files are right and this page must be fixed.

## Basics

- **Base URL**: `https://<server>/ocs/v2.php/apps/minnodo/api/v1`
- **Format**: JSON in and out. Every response is wrapped in Nextcloud's OCS envelope:

  ```json
  { "ocs": { "meta": { "status": "ok", "statuscode": 200, "message": "OK" },
             "data": { … } } }
  ```

- **Headers** on every request: `OCS-APIRequest: true` and `Accept: application/json`.
- **Authentication**:
  - web client: the Nextcloud session, with the `requesttoken` header (`@nextcloud/axios` adds
    both);
  - Android: HTTP Basic with the login name and the app password from Login Flow v2.
- **Unknown fields**: clients ignore fields they do not know. The server may add fields and
  endpoints within version 1 without notice.

## Capabilities

Clients read Minnodo's capabilities from Nextcloud's `GET /ocs/v2.php/cloud/capabilities`:

```json
"minnodo": {
  "version": "1.0.0",
  "apiVersion": 1,
  "pollInterval": 5,
  "maxAttachmentSize": 26214400
}
```

- Without a `minnodo` entry, Minnodo is not installed or not enabled for the user: Android says so
  after login.
- `apiVersion` is the highest API version the server offers. A client that needs a newer one
  asks the user to update Minnodo on the server.
- `pollInterval` (seconds) and `maxAttachmentSize` (bytes) are the administrator's settings.
- From the same response Android reads `color` in the entry of Nextcloud's theming app,
  `theming`: the user's own colour, or the server's when they chose none or the administrator
  turned off the users' own colours. The app's colours are made from it; see
  [android.md](android.md#colours).

## Sync

### `GET /sync`

| Parameter | |
|---|---|
| `cursor` | The cursor from the previous response; empty for a first sync. |
| `limit` | Rows per response, 1–5,000; 1,000 by default. |

```json
{
  "cursor": "c2VxOjQ4MjE",
  "hasMore": false,
  "resyncRequired": false,
  "serverTime": "2026-12-14T09:30:00.123Z",
  "firstDayOfWeek": 1,
  "lists":       [ { "id": "…", "ownerId": "anna", "name": "🛒 Groceries", "theme": "color:green",
                     "isDefault": false, "inviteToken": null, "createdAt": "…",
                     "seq": 4810, "deletedAt": null } ],
  "members":     [ … ],
  "access":      [ { "listId": "…", "role": "member", "granted": true, "seq": 4811 } ],
  "listPrefs":   [ … ],
  "listGroups":  [ … ],
  "tasks":       [ … ],
  "steps":       [ … ],
  "taskPrefs":   [ … ],
  "categories":  [ … ],
  "attachments": [ … ],
  "settings":    [ { "key": "addToTop", "value": true, "seq": 4790 } ],
  "events":      [ … ],
  "taskMoves":   [ { "taskId": "…", "fromListId": "…", "seq": 4815 } ],
  "people":      [ { "id": "anna", "displayName": "Anna de Vries" },
                   { "id": "bram", "displayName": "Bram" } ]
}
```

- Every row carries `seq`, and `deletedAt` where rows can be deleted. Rows never include
  `field_clock`. Task preferences are never deleted, so their rows have no `deletedAt`:
  `{ "taskId": "…", "myDayDate": "2026-12-14", "myDayPosition": "a1", "seq": 4816 }`.
- List preferences are never deleted either: `{ "listId": "…", "groupId": "…", "position":
  "a2", "sortBy": "manual", "sortReversed": false, "showCompleted": true, "seq": 4812 }`. A list
  without a row has the defaults (see [data-model.md](data-model.md#list-preferences-minnodo_list_prefs-personal)).
- A list group: `{ "id": "…", "name": "Home", "position": "a1", "seq": 4813, "deletedAt": null }`.
- A category: `{ "id": "…", "name": "Work", "color": "teal", "seq": 4814, "deletedAt": null }`.
- `firstDayOfWeek` is the user's first day of the week in Nextcloud, 0 for Sunday to 6 for
  Saturday: the day they chose in Nextcloud's personal settings, or else the one of their
  Nextcloud locale. Nextcloud offers it to its own pages only, so Minnodo passes it on for
  Android; it is in every response, so a change shows with the next sync.
- `people` has the display names of the users the rows in this response mention. A user that no
  longer exists is called "Deleted user", in the caller's language.
- A member: `{ "id": "…", "listId": "…", "type": "user", "principal": "bram", "displayName":
  "Bram", "state": "member", "addedBy": "anna", "createdAt": "…", "seq": 4818, "deletedAt": null
  }`. `type` is `user` or `group`; `principal` is the user's or group's ID, and `displayName` its
  name (not stored). `state` is `left` for a user who left a list they have through a group.
- A list's `inviteToken` is only sent to its owner; others get null.
- A step: `{ "id": "…", "taskId": "…", "title": "Oat milk", "done": false, "position": "a0",
  "seq": 4817, "deletedAt": null }`.
- A client treats an array that is missing as empty. The server sends the arrays of the data it
  has: so far `lists`, `members`, `access`, `listPrefs`, `listGroups`, `tasks`, `steps`,
  `taskPrefs`, `categories`, `settings`, `events`, `taskMoves` and `people`.
  `settings` has only the settings the user changed; the others have their default.
- An event: `{ "id": "…", "type": "taskAdded", "listId": "…", "taskId": "…",
  "taskTitle": "Milk", "actorId": "anna", "createdAt": "…", "seq": 4819 }`. `taskId` and
  `taskTitle` are null for `memberJoined` and `listShared`. Events have no `deletedAt`: the server
  removes them after 30 days without a tombstone, and clients ignore events older than that.
- 400 `invalid` when the cursor is not one the server handed out, or the limit is outside
  1–5,000.

### `POST /sync`

The body is the batch of mutations described in [sync.md](sync.md#sending-changes); at most 500
per batch. The response:

```json
{
  "serverTime": "2026-12-14T09:30:01.002Z",
  "results": [
    { "status": "applied" },
    { "status": "applied" },
    { "status": "rejected", "reason": "forbidden" }
  ]
}
```

`results` has one entry per mutation, in the same order. The whole request gets 400 `invalid`
when `deviceId` is not a UUID in lower case, or the batch has more than 500 mutations.

### `GET /lists/{listId}/snapshot`

Everything of one list the caller may see, in the same shape as `GET /sync`: the list, its
members, tasks, steps and attachments, the caller's preferences for the list and its tasks, and
the people. Used when access to a list is granted (see [sync.md](sync.md#access-that-changes)).
Deleted rows are left out. The arrays so far: `lists`, `members`, `listPrefs`, `tasks`, `steps`,
`taskPrefs` and `people`, with `serverTime`. 404 `notFound` when the caller does not have the
list.

## Sharing

These need the server there and then, so they are endpoints of their own and not mutations.
Their effects reach every client through `/sync`. Only the owner may add or remove members and
manage the link; anyone else gets 403 `forbidden`, or 404 `notFound` without access to the list.

| Request | Does |
|---|---|
| `GET /sharees?search=<text>` | Finds users and groups to share with, with Nextcloud's search for sharing, which follows the server's sharing settings. Returns `[{ "type": "user", "id": "bram", "displayName": "Bram" }, …]`, without the caller; empty when the caller may not share. |
| `POST /lists/{listId}/members` | Body `{ "type": "user" \| "group", "principal": "<id>" }`. Adds a member and returns its row. Adding one that is a member already returns that row. |
| `DELETE /lists/{listId}/members/{memberId}` | Removes a member. Removing one that is gone changes nothing. |
| `POST /lists/{listId}/leave` | The caller leaves the list (also when they have it through a group). Not for the owner (400 `invalid`). |
| `POST /lists/{listId}/stop-sharing` | Removes all members and turns the link off. |
| `POST /lists/{listId}/invite` | Turns the link on, or makes a new one (the old one stops working). Returns `{ "token": "…", "url": "https://<server>/apps/minnodo/invite/<token>" }`. |
| `DELETE /lists/{listId}/invite` | Turns the link off. |
| `GET /invites/{token}` | What the link is for: `{ "listId", "name", "ownerId", "ownerName", "memberCount", "isMember" }`. |
| `POST /invites/{token}/join` | The caller joins the list, and gets `{ "listId": "…" }`. Joining a list they have changes nothing. |
| `GET /lists/{listId}/users` | Everyone who has the list, the owner first: whom a task can be assigned to. Returns `[{ "id": "anna", "displayName": "Anna de Vries", "role": "owner" }, …]`. For anyone who has the list. |

- The default list cannot be shared: adding a member to it, or making a link for it, returns 400
  `defaultList`.
- A member must be a user or group that exists, and not the owner: otherwise 400 `invalid`.
  Sharing that the server's sharing settings do not allow gets 403 `forbidden`.
- An invite link works while it is on and the server still lets its owner share; otherwise
  404 `notFound`. `GET` and `POST /invites/{token}…` are protected by Nextcloud's brute-force
  protection: every wrong token counts.

## Attachments

| Request | Does |
|---|---|
| `POST /tasks/{taskId}/attachments` | `multipart/form-data` with `id` (the new UUID) and `file`. Stores the file and creates the attachment row; returns the row. Sending the same `id` again returns the existing row. |
| `GET /attachments/{attachmentId}/content` | Downloads the file, with `Content-Disposition: attachment`. Not wrapped in the OCS envelope, and needs no `OCS-APIRequest` header, so a browser can open it as a link. |

An attachment row: `{ "id": "…", "taskId": "…", "name": "receipt.pdf", "mimeType":
"application/pdf", "size": 48213, "uploadedBy": "anna", "createdAt": "…", "seq": 4820,
"deletedAt": null }`. It comes in `attachments` in `/sync` and in snapshots.

- The upload keeps only the last part of the file's name, without folders or control characters;
  a name of more than 255 characters, or none, is `invalid`. The server sets `mimeType` from the
  name: what the browser says is not trusted.
- Only members of the task's list upload and download: a task that does not exist or is deleted
  is 404 `notFound`, one in a list the caller does not have 403 `forbidden`. An `id` in use by
  another row is `invalid`.
- The download sends the stored `mimeType` as `Content-Type`, with `Content-Disposition:
  attachment` and the file name in `filename*` (UTF-8). It may be cached privately: a file never
  changes.

Deleting an attachment is a mutation. The PHP settings `upload_max_filesize` and `post_max_size`
must allow the administrator's limit; the administration page warns when they do not.

An upload above the largest attachment gets `tooLarge`; one that does not fit in the user's
attachment quota gets `quotaExceeded` (see [Errors](#errors)). Clients do not retry those.

## Importing

Importing from another task app (see the [specification](spec.md#importing)), in small steps that the
client asks for one after another. The access to the other app is in the Nextcloud session, so these
are for the web client: a client with an app password may have no session. `<source>` is the ID of a
source, so far `microsoftTodo`. IDs of lists and tasks "there" are those of the other app.

| Request | Does |
|---|---|
| `GET /imports` | The sources this server offers: `[{ "id": "microsoftTodo", "name": "Microsoft To Do" }]`. Empty when the administrator set none up. |
| `POST /imports/<source>/sign-in` | Starts signing in. Returns `{ "code": "ABCD1234", "url": "https://…", "interval": 5 }`: the user enters the code at the address. |
| `POST /imports/<source>/sign-in/check` | Returns `{ "status": "waiting", "interval": 5 }`. `status` is `waiting`, `signedIn`, `declined` or `expired`; wait `interval` seconds before asking again. |
| `DELETE /imports/<source>/sign-in` | Forgets the access. |
| `GET /imports/<source>/lists` | The lists there: `[{ "id": "…", "name": "🛒 Groceries", "isDefault": false }]`. |
| `POST /imports/<source>/lists` | Body `{ "listId" }`. Makes the list to import into, or takes the caller's *Tasks* for the default list there. Returns `{ "listId": "…" }`, the list in Minnodo. |
| `POST /imports/<source>/tasks` | Body `{ "listId", "intoListId", "timeZone", "cursor", "completed" }`. Imports a page of tasks. Returns `{ "imported": 98, "skipped": 0, "withFiles": ["…"], "cursor": "…" }`; `cursor` is null after the last page, and `withFiles` has the tasks there that have files. |
| `POST /imports/<source>/files` | Body `{ "listId", "taskId" }`. Imports the files of a task that was imported. Returns `{ "imported": 1, "skipped": ["film.mp4"] }`, with the names of the files that are too large, do not fit or cannot be fetched. |

- Doing a step again adds nothing twice, also in a later import: a list or task that was imported
  before stays as it is, and counts as imported. One the user deleted since then is made anew.
- `timeZone` is the user's IANA time zone, for due dates and reminders. `completed` is whether
  completed tasks come too (true by default).
- What is imported reaches every client with `/sync`.
- After `sourceBusy`, and when there is no answer, the client waits and does the same step again; after `notSignedIn` the user signs
  in again and the import goes on (see [Errors](#errors)).

## Lists

| Request | Does |
|---|---|
| `DELETE /lists/{listId}/notifications` | Withdraws the caller's Nextcloud notifications about the list: the activity in it and its sharing. The web client calls it when the user opens the list from one. |

The other requests for a list are in [Sharing](#sharing); everything else goes through `/sync`.

## Tasks

| Request | Does |
|---|---|
| `POST /tasks/{taskId}/complete` | Marks the task completed, with the server's clock. For a repeating task the server then creates the next task, as a device would (see [sync.md](sync.md#repeating-tasks)). Used by the *Mark as completed* button of a Nextcloud notification. Completing a completed task changes nothing. 404 `notFound` when the task does not exist, 403 `forbidden` without access to its list. |
| `DELETE /tasks/{taskId}/notifications` | Withdraws the caller's Nextcloud notifications about the task: its reminder and its assignment. The web client calls it when the user opens the task from one. |

## Administration

For Nextcloud administrators, and for the groups an administrator handed the administration page
to. Others get 403.

| Request | Does |
|---|---|
| `GET /admin/settings` | Returns `{ "pollInterval": 5, "maxAttachmentSize": 26214400, "attachmentQuota": null, "microsoftClientId": null, "phpUploadLimit": 536870912, "backgroundJobsMode": "cron" }`. |
| `PUT /admin/settings` | Body with `pollInterval` (2–60), `maxAttachmentSize` (bytes, at least 1), `attachmentQuota` (bytes per user, or `null` for no limit) and/or `microsoftClientId` (the UUID of the app registered with Microsoft, or `null` for no import from Microsoft To Do). A setting left out stays as it is. Returns the settings as `GET` does. 400 `invalid` when one of them is not valid; nothing changes then. |

- `phpUploadLimit` is the largest upload PHP accepts, in bytes (the lower of
  `upload_max_filesize` and `post_max_size`), or `null` when PHP sets no limit. A web server in
  front of Nextcloud may allow less, which the server cannot see.
- `backgroundJobsMode` is how Nextcloud runs background jobs: `ajax`, `webcron` or `cron`.
  Reminders are on time only with `cron`.

## Errors

Errors use the HTTP status, with an OCS envelope whose `data` has `error` (a fixed code) and
`message` (English, for logs; clients show their own translated text).

| Status | `error` | When |
|---|---|---|
| 400 | `invalid` | A parameter or body is not valid. |
| 400 | `defaultList` | The default list cannot be shared. |
| 401 | | Not logged in, or the app password was revoked. Android then asks to log in again. |
| 403 | `forbidden` | The caller has no access, or is not the owner. |
| 404 | `notFound` | The list, task, attachment or invite does not exist, or the caller may not know it exists. |
| 409 | `notSignedIn` | Importing: the user has not signed in to the other app, or the access has expired. |
| 413 | `tooLarge` | The attachment is above the limit. |
| 429 | | Too many attempts (brute-force protection). |
| 502 | `sourceFailed` | Importing: the other app cannot be reached or refused. The server's log says why. |
| 503 | `sourceBusy` | Importing: the other app asks to try again later. |
| 507 | `quotaExceeded` | The attachment does not fit in the user's attachment quota. |

Problems with single mutations in `POST /sync` are not HTTP errors: the request returns 200 and
the result of that mutation says `rejected` (see [sync.md](sync.md#sending-changes)).

## Versions of the API

- **Version 1** stays compatible: fields and endpoints are added, never removed or changed in
  meaning.
- A change that breaks this gets `/api/v2`. The server then offers v1 and v2 side by side for at
  least six months, so that Android apps can be updated.
- Android reads `apiVersion` from the capabilities and uses the highest version both sides know.
