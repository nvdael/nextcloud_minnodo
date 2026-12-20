# Minnodo: notes for Claude

Minnodo replaces Microsoft To Do on a Nextcloud server: a Nextcloud app (server and web client)
and the open-source part of an Android app. Talk with the user in Dutch. Code, comments, docs and
commit messages are in English.

## This repository stands on its own

- This repository is Nathan van Dael's open-source project. The only maker it names is Nathan van
  Dael (support@vandael.nu).
- Apps are also built from it in other repositories. Those apps may be closed source and published
  by someone else. Never name such a company, publisher or app, or their application IDs, anywhere
  in this repository: not in code, docs, comments, examples, test data or commit messages, and no
  links to them. Where it must be said, write "an app built from this repository".
- Because such an app may be closed source, the Android part uses only dependencies whose licence
  allows that (see [docs/architecture.md](docs/architecture.md#dependencies-and-licences)).

## Goals

- **Everything Microsoft To Do does**, without its Microsoft integrations.
  [docs/spec.md](docs/spec.md) is the specification. Build what it marks *Decided* or
  *Proposed*, and ask the user about *Open* points. Where it says nothing, do what Microsoft To
  Do does.
- To Do decides *what* is on the screen and *where*. The platform decides how it looks: Nextcloud's
  components and theming on the web, Material 3 in the colours of the user's Nextcloud on
  Android.

## Fixed decisions

These are explained in [docs/architecture.md](docs/architecture.md#key-decisions).

- Own database tables and an own API. No CalDAV.
- Android is offline-first. Every change merges per field: the latest change wins, and deleting
  wins over editing. There is no push.
- Nextcloud app ID `minnodo`, PHP namespace `OCA\Minnodo`, tables `minnodo_*`. Never change the
  app ID once it is in the Nextcloud App Store.
- Android: Kotlin packages `nu.vandael.minnodo`. The dev app is "Minnodo Dev", application ID
  `nu.vandael.minnodo.dev`; it is never published.
- We support the Nextcloud versions that still receive maintenance, starting with 34 and 35.

## Conventions

- Where things live and which tools to use: [docs/architecture.md](docs/architecture.md) and
  [docs/development.md](docs/development.md).
- Keep the docs in step with the code: a change that alters behaviour, the API, the data model or
  the sync protocol updates the matching document in `docs/` in the same commit.
- The status in [README.md](README.md) says in at most two sentences what works and what is still
  to come. A commit that adds a feature updates it in the same commit. At the first App Store
  release it makes way for a link to the App Store (see
  [docs/releasing.md](docs/releasing.md#the-nextcloud-app-store)).
- Look up current stable versions of tools and libraries; don't guess them.
- Translations: English, Dutch and German, in each part's own format; see
  [docs/translations.md](docs/translations.md). Every new text goes into all three. Every
  language addresses the user informally: Dutch *je*, German *du*, and the informal form in any
  language added later.
- Commit messages are the release notes: see
  [docs/releasing.md](docs/releasing.md#commit-messages-are-the-release-notes).
