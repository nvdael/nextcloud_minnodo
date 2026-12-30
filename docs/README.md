# Minnodo documentation

Everything about Minnodo: what it does, how it is built, and how to work on it.

## Where to start

- **Using Minnodo?** The help: [import from Microsoft To Do](help/import-microsoft-to-do.md).
- **New to Minnodo?** Read the [specification](spec.md), then the [architecture](architecture.md).
- **Working on the server or web client?** Then [the Nextcloud app](nextcloud-app.md), the
  [API](api.md) and [development](development.md).
- **Working on Android?** Then [the Android app](android.md), the [sync protocol](sync.md) and
  [development](development.md).
- **Building an app from these libraries?** [Building an app from these
  libraries](android.md#building-an-app-from-these-libraries) and [releasing](releasing.md#android).

## The documents

| Document | About |
|---|---|
| [spec.md](spec.md) | **What** Minnodo does: every feature, marked *Decided*, *Proposed* or *Open*. |
| [architecture.md](architecture.md) | The parts, the repository layout, the technology, the key decisions and why, the licence rules for dependencies, supported platforms. |
| [data-model.md](data-model.md) | Every table and field, what is shared and what is personal, IDs, positions, time. |
| [sync.md](sync.md) | How clients and server keep the same data: change numbers, mutations, merging, offline work. |
| [api.md](api.md) | The HTTP API: endpoints, authentication, errors, versions. |
| [nextcloud-app.md](nextcloud-app.md) | The server code, notifications, background jobs, dashboard, search, and the web client. |
| [android.md](android.md) | The Android modules, login, local database, reminders, notifications, screens, widget. |
| [development.md](development.md) | Setting up a local Nextcloud, building, testing, working agreements. |
| [releasing.md](releasing.md) | Versions, commit messages, workflows, releases, the App Store. |
| [help/](help/) | Help for the people who use Minnodo, in every language of the app. |
| [translations.md](translations.md) | Languages, how texts are translated in each part, and the terms. |

## Words used in these documents

| Word | Meaning |
|---|---|
| **List** | A list of tasks, made by a user. Can be shared. |
| **Default list** | The list *Tasks* every user has. Cannot be renamed, deleted or shared. |
| **Smart list** | A view that collects tasks from all lists: My Day, Important, Planned, Assigned to me, All, Completed. |
| **Group** | A group of lists in a user's navigation. Personal. (Not a Nextcloud group; that is always called a *Nextcloud group*.) |
| **Step** | An item of the checklist inside a task. |
| **My Day** | A personal list of tasks for today that starts empty every day. |
| **Owner** | The user who created a list. Manages who has access. |
| **Member** | A user, or a Nextcloud group, the owner gave access to a list. |
| **Personal** | Data that belongs to one user, even in a shared list, such as My Day and reminders. |
| **Change number** (`seq`) | The number the server gives every change; clients ask for changes above the last one they saw. |
| **Cursor** | A client's record of the last change number it processed. |
| **Mutation** | One change a client sends: create or change a row, or delete it. |
| **Clock** | The moment of a mutation, used to decide which change wins. |
| **Outbox** | The mutations Android has made but the server has not yet acknowledged. |
| **Tombstone** | A deleted row, kept for at least 90 days so every device hears of the deletion. |
| **Minnodo Dev** | The development app in this repository. Never published. |
| **An app built from this repository** | A finished Android app made in another repository from the libraries here. |
