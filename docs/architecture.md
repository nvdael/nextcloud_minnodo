# Architecture

How Minnodo is built, and why. What Minnodo does is in the [specification](spec.md).

## Overview

```
            Nextcloud server
 +------------------------------------------------+
 |  Nextcloud app "minnodo"                        |
 |                                                 |
 |  web client (Vue 3)  --+                        |
 |   in the browser       |  OCS API /api/v1       |
 |                        v                        |
 |  controllers -> services -> tables minnodo_*    |
 |                    |                            |
 |                    +-> app data (attachments)   |
 |                    +-> Nextcloud notifications  |
 |                    +-> dashboard, unified search|
 |  background jobs: reminders, clean-up           |
 +------------------------^-----------------------+
                          |  OCS API /api/v1 (HTTPS,
                          |  app password)
 +------------------------+-----------------------+
 |  Android                                        |
 |  ui (Compose) -> data (Room, sync) -> model     |
 |  alarms, notifications, widget                  |
 +------------------------------------------------+
```

- The **server** is a normal Nextcloud app. It owns all data: its own tables, plus the
  attachments in the app's data folder.
- The **web client** is the app's page. It runs in the browser and talks to the same API as
  Android. It keeps no data of its own between visits.
- The **Android app** keeps a full copy of the user's data in a local database, works on that
  copy, and syncs it with the server.
- Both clients use one API, described in [api.md](api.md), and one sync protocol, described in
  [sync.md](sync.md).

## Repository layout

```
nextcloud_minnodo/
├── README.md, LICENSE, CLAUDE.md
├── docs/                    the documentation (this folder)
├── testdata/                test cases shared by the PHP, TypeScript and Kotlin tests
├── dev/                     docker-compose.yml for a local Nextcloud
├── .forgejo/
│   ├── workflows/           CI and release
│   └── scripts/             the scripts they run
├── nextcloud/               the Nextcloud app; installed as custom_apps/minnodo
│   ├── appinfo/info.xml
│   ├── lib/                 PHP: OCA\Minnodo
│   ├── src/                 the web client: Vue 3 + TypeScript
│   ├── templates/           the pages that load the web client and the admin page
│   ├── img/                 app icon and icons for the dashboard and search
│   ├── l10n/                translations
│   ├── tests/               PHPUnit tests
│   ├── scripts/             l10n.mjs, which checks and generates the translations
│   ├── vendor-bin/          the PHP tools, each with its own composer.json
│   ├── composer.json, package.json, vite.config.ts
│   └── openapi*.json        generated from the controllers
└── android/                 the Gradle project
    ├── model/               pure Kotlin: types and rules
    ├── data/                Android library: database, API client, sync
    ├── ui/                  Android library: screens, notifications, widget
    └── app-dev/             the app Minnodo Dev
```

The details of each part are in [nextcloud-app.md](nextcloud-app.md) and
[android.md](android.md).

## Technology

| Part | Choice |
|---|---|
| Server | PHP, as a Nextcloud app (`OCA\Minnodo`), using Nextcloud's public API (`OCP\…`) only. |
| Database | Nextcloud's database layer (`IDBConnection` with its query builder, migrations): MySQL/MariaDB, PostgreSQL and SQLite. |
| API | Nextcloud OCS controllers with attribute routing; the `openapi*.json` files generated with Nextcloud's `openapi-extractor`. |
| Web client | Vue 3, TypeScript, `@nextcloud/vue` 9, Pinia, Vue Router, Vite with `@nextcloud/vite-config`. |
| Android | Kotlin, Jetpack Compose, Material 3, Room, WorkManager, OkHttp, kotlinx.serialization, Glance (widget), Coil (images). |
| Android build | Gradle with the Android Gradle Plugin 9 and its built-in Kotlin; all versions in `gradle/libs.versions.toml`. |
| CI and releases | Forgejo Actions; a copy of the repository and its releases on GitHub. |

Look up the current stable version of each tool and library when adding it; this document
names no versions on purpose.

## Key decisions

Each decision with its reason, so that it is not reopened by accident.

### Own tables instead of CalDAV

Tasks live in Minnodo's own tables, not as VTODOs in Nextcloud's calendars.

- **Why:** Minnodo must be its own app. To Do has much that CalDAV cannot express, or only
  awkwardly: My Day and reminders per user in shared lists, list groups and order, themes,
  assignment, steps as simple checklists. Our own tables hold exactly that, and syncing them is
  simple.
- **The price:** other task apps (Nextcloud Tasks, Thunderbird, Apple Reminders) cannot see
  Minnodo's tasks. Showing tasks in a calendar may come later, as a read-only feed.

### One API for both clients

The web client and Android use the same OCS API and the same sync protocol.

- **Why:** one set of rules for permissions and conflicts, on the server. The web client is
  simply a client that is always online.

### Offline-first Android, per-field "latest change wins"

Android works on its own copy and syncs. Conflicts are settled per field: the latest change
wins, and deleting wins over editing.

- **Why:** To Do works offline, and a task app is used where the connection is poor (in a shop,
  on the road). Merging per field keeps both changes when two people edit different fields of the
  same task, which is the common case. See [sync.md](sync.md).

### No push in the first version

Clients poll: every few seconds while open, every 15 minutes in the background on Android.

- **Why:** push without Google needs UnifiedPush: an extra app on the phone and an extra app on
  the server. Reminders do not depend on it, because the phone sets its own alarms. Push can come
  later.

### Attachments in the app's data folder

Attachments are stored with `IAppData`, not in the user's Files.

- **Why:** this is what To Do does, and access stays in one place: the list. Files in the user's
  Files would have to be shared and unshared with every change of members, and break when someone
  moves them.
- **The price:** attachments do not count towards the user's quota, so the app limits their size
  itself.

### Login Flow v2 on Android

- **Why:** it is Nextcloud's standard login for clients, works with two-factor authentication
  and gives an app password the user can revoke. Nextcloud's Single Sign-On library is not an
  option: it is GPL, and apps built from this repository may be closed source.

### Android as libraries plus a development app

`android/` provides libraries and Minnodo Dev, which is never published. Finished apps are built in
other repositories, which include this repository as a Git submodule and add the application ID,
name, icon, signing and store listing.

- **Why:** this repository stays the open-source core and can be developed and tested on its own,
  without anything that belongs to a published app.

### Importing from other apps

The server reads from the other app and writes what it finds as ordinary changes. For Microsoft To
Do it uses Microsoft Graph, with an app the administrator registers and OAuth's sign-in with a code.

- **Why Graph:** To Do has no useful export to a file, and only Graph has all of a task's fields and
  its files.
- **Why an app per server:** a client ID in this repository would tie every installation to one
  Microsoft account, and Microsoft could turn it off for all.
- **Why a code:** it needs no client secret and no redirect address, which differ per server. The
  price: an organisation can forbid this way of signing in to its work accounts.
- **Why through the server:** the access never reaches the browser, and the server applies the same
  rules and limits as to any change.
- **Other apps:** a source only turns the other app's data into neutral lists, tasks, steps and
  files; writing them is shared. See [nextcloud-app.md](nextcloud-app.md#importing).

### Separate translations per part

The server and web client use Nextcloud's `l10n` files; Android uses string resources.

- **Why:** each part then works like any other Nextcloud app or Android app, with the tools
  those platforms offer. The [translations guide](translations.md) keeps the terms the same.

## Dependencies and licences

- **Android:** apps built from this repository may be closed source, so every Android dependency
  must allow that. Allowed: Apache-2.0, MIT, BSD-2-Clause, BSD-3-Clause and ISC. Not allowed:
  GPL, LGPL and AGPL in any version, and proprietary SDKs such as Google Play Services or
  Firebase. Ask the user before adding anything under another licence. Dependencies used only
  by the tests never end up in an app, so they may have another open-source licence: JUnit 4
  (EPL-1.0) is used that way.
- **Server and web client:** dependencies must be open source and compatible with distributing
  the app. The web client uses `@nextcloud/vue`, which is AGPL-3.0: our own code stays MIT, but
  the built JavaScript in a release contains AGPL code. That is fine for a Nextcloud app, which is
  open source anyway.
- **Everywhere:** no analytics, tracking or crash-reporting services, and no calls to servers
  other than the user's Nextcloud, except by the server during an [import](#importing-from-other-apps)
  the user started.
- **Images, sounds and other assets:** only with a licence that allows redistribution, recorded
  next to the file. The theme backgrounds are drawn in code and need none.

## Supported platforms

| Platform | Supported |
|---|---|
| Nextcloud | The versions that still get maintenance: 34 and 35 at the start. |
| PHP | 8.4 and later, up to the newest version all those Nextcloud versions support: 8.4 to 8.5 at the start. Nextcloud 34 and 35 also run on 8.3, but Nextcloud's Docker image (8.5) and All-in-One (8.4) already run a newer PHP, and Nextcloud 36 marks 8.3 as deprecated. The lowest version goes up when PHP stops its security updates (for 8.4 at the end of 2028) or a supported Nextcloud drops it. |
| Database | MySQL/MariaDB, PostgreSQL, SQLite (the latter for small installations and tests). CI tests MariaDB 11.8 and PostgreSQL 18, which both Nextcloud versions support. Oracle is not tested. |
| Browsers | Those Nextcloud supports. |
| Android | 12 (API 31) and later; target the newest stable API level. |

## Scale

Minnodo is designed for households and small teams:

- up to about 100 users on one server;
- up to about 10,000 tasks per user, completed tasks included;
- lists shared with up to about 50 people.

The web client and Android both hold all of a user's data. Beyond these numbers that needs a
second look.

## Security

- **Authentication** is Nextcloud's: the session in the browser, an app password on Android
  (HTTP Basic over HTTPS). Minnodo stores no passwords.
- **Every request is checked** on the server: a user only reads and changes lists they have
  access to, and only the owner manages access and deletes a list.
- **Invite links** contain a random token of 32 characters. Joining is protected by Nextcloud's
  brute-force protection.
- **Importing**: the access to the other app is only in the user's Nextcloud session, which
  Nextcloud stores encrypted, and is removed when the import closes. It is sent to that app's own
  servers only, and can only read.
- **Attachments** are served only to members of the list, with `Content-Disposition: attachment`
  and a type the server gave from the file's name, so they never run as a page in the browser.
  The web client shows images, videos, audio and PDFs in Nextcloud's Viewer, which loads them
  from that same address.
- **Android** keeps the app password encrypted with a key from the Android Keystore, and excludes
  its data from Android's cloud backup: it can always be synced again.
