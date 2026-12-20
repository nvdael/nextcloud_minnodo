# Minnodo

Minnodo is a task manager for Nextcloud with everything Microsoft To Do offers: My Day, smart
lists, steps, reminders, repeating tasks, and lists you share with the people you live or work
with. Your tasks stay on your own Nextcloud server.

This repository holds:

| Folder | What |
|---|---|
| [`nextcloud/`](nextcloud/) | The Nextcloud app `minnodo`: the server side (PHP) and the web client (Vue 3) that runs inside Nextcloud. |
| [`android/`](android/) | The Android app as libraries, plus **Minnodo Dev**, an app to develop and test them with. |
| [`docs/`](docs/) | The specification and all other documentation. |

**Status:** in development, with 0.1.0 as its first release; it is not in the Nextcloud App Store
yet. The web client has lists and groups, My Day, the smart lists, steps, repeating tasks,
reminders, themes, categories, files, search, keyboard shortcuts, sharing with notifications of what
others do, and settings, and Nextcloud shows My Day on its dashboard, finds tasks in its search and
has an administration page for Minnodo; the Android app logs in, takes your Nextcloud's colours,
works offline, and shows the lists and smart lists, where you add tasks with a due date, reminder
and repeat, tick, star, swipe, drag, sort and delete them, use their menu and open them to change
everything, their files included, and My Day has its suggestions; you arrange, manage and share its
lists and groups, join a list with its invite link, search and change your settings, reminders ring
on time, it syncs in the background and tells you what others do in shared lists, a widget shows a
list on your home screen, and you add tasks from text shared from other apps and from shortcuts.

## Documentation

Start with the [index](docs/README.md).

- [Specification](docs/spec.md): what Minnodo does.
- [Architecture](docs/architecture.md): how the parts fit together, and why.
- [Data model](docs/data-model.md), [sync protocol](docs/sync.md) and [API](docs/api.md).
- [The Nextcloud app](docs/nextcloud-app.md) and [the Android app](docs/android.md).
- [Development](docs/development.md), [releasing](docs/releasing.md) and
  [translations](docs/translations.md).

## Licence

MIT, see [LICENSE](LICENSE). Made by Nathan van Dael, support@vandael.nu.

Minnodo is not affiliated with Microsoft or Nextcloud. Microsoft To Do is a trademark of
Microsoft; Nextcloud is a trademark of Nextcloud GmbH.
