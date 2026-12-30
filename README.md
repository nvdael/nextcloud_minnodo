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

**Status:** version 1.0.0; it is not in the Nextcloud App Store yet. The web client has lists and
groups, My Day, the smart lists, steps, repeating tasks, reminders, themes, categories, files,
search, keyboard shortcuts, sharing with notifications of what others do, importing from Microsoft
To Do, and settings, and
Nextcloud shows My Day on its dashboard, finds tasks in its search and
has an administration page for Minnodo; the Android app logs in, takes your Nextcloud's colours,
works offline, and shows the lists and smart lists, where you add tasks with a due date, reminder
and repeat, tick, star, swipe, drag, sort and delete them, use their menu and open them to change
everything, their files included, and My Day has its suggestions; you arrange, manage and share its
lists and groups, join a list with its invite link, search and change your settings, reminders ring
on time, it syncs in the background and tells you what others do in shared lists, a widget shows a
list on your home screen, and you add tasks from text shared from other apps and from shortcuts.

## Screenshots

With made-up example data.

**In Nextcloud:** a task with its steps, reminder, due date and note; a list shared with someone
else; the planned tasks; My Day on Nextcloud's dashboard; and dark mode.

![A task open next to its list](docs/images/web-task.png)

<p>
  <img src="docs/images/web-shared-list.png" width="49%" alt="A list shared with someone else">
  <img src="docs/images/web-planned.png" width="49%" alt="The planned tasks, by when they are due">
</p>
<p>
  <img src="docs/images/web-dashboard.png" width="49%" alt="My Day on Nextcloud's dashboard">
  <img src="docs/images/web-dark.png" width="49%" alt="My Day in dark mode">
</p>

**On Android:** the lists, My Day, a task, and a list in dark mode.

<p>
  <img src="docs/images/android-lists.png" width="24%" alt="The lists">
  <img src="docs/images/android-my-day.png" width="24%" alt="My Day">
  <img src="docs/images/android-task.png" width="24%" alt="A task with its steps">
  <img src="docs/images/android-dark.png" width="24%" alt="A list in dark mode">
</p>

## Documentation

Start with the [index](docs/README.md).

- Help: [import from Microsoft To Do](docs/help/import-microsoft-to-do.md).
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
