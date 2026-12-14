# Translations

Minnodo speaks **English** (the base language), **Dutch** and **German**. Every new text goes into
all three, in the same commit.

Each part uses its platform's own system, so the server and web client work like any Nextcloud
app, and Android like any Android app. The [terms](#terms) below keep the same thing called the
same everywhere.

## Writing style

- Short and plain, as in To Do: "Add a task", not "Click here to create a new task".
- **Proposed:** Dutch addresses the user with *je*, German with *du*.
- Sentence case for buttons and headings: "Add to My Day", not "Add To My Day".
- The names of the smart lists are names: they keep their capitals in running text ("Added to My
  Day").

## Server and web client

Nextcloud's translation system: the English text itself is the key.

- **Web client** (TypeScript and Vue), with `@nextcloud/l10n`:

  ```ts
  t('minnodo', 'Add a task')
  t('minnodo', 'Shared by {name}', { name })
  n('minnodo', '%n task', '%n tasks', count)
  ```

- **Server** (PHP), with `IL10N`; the `Notifier` gets one for the recipient's language through
  `IFactory`:

  ```php
  $l->t('Reminder: %s', [$title]);
  $l->n('%n task', '%n tasks', $count);
  ```

- **Files**: `nextcloud/l10n/<language>.json` and `nextcloud/l10n/<language>.js`, for `nl` and
  `de`. English needs no file. The JSON file looks like this:

  ```json
  {
    "translations": {
      "Add a task": "Taak toevoegen",
      "_%n task_::_%n tasks_": ["%n taak", "%n taken"]
    },
    "pluralForm": "nplurals=2; plural=(n != 1);"
  }
  ```

- **Proposed:** the `.json` files are the ones we edit. A script (`npm run l10n`) writes the `.js`
  files from them, and checks that every text used in `src/` and `lib/` has a translation in both
  languages. CI runs the check.
- Changing an English text changes its key: update the translations in the same commit.
- **Open:** Nextcloud also offers formal German (`de_DE`, *Sie*). Decide whether Minnodo provides
  it, and check which file Nextcloud falls back to when it is missing.

Nextcloud's own translation platform (Transifex) is only for Nextcloud's own apps, so Minnodo's
translations are kept in this repository.

## Android

Android's string resources, in the `ui` module:

- `android/ui/src/main/res/values/strings.xml` (English), `values-nl/strings.xml`,
  `values-de/strings.xml`.
- Plurals as `<plurals>`, used with `pluralStringResource`.
- All resource names start with `minnodo_` (the modules set `resourcePrefix`), so they cannot clash
  with the resources of an app built from these libraries.
- `minnodo_app_name` ("Minnodo") is marked `translatable="false"`; an app built from these
  libraries overrides it.
- Lint's `MissingTranslation` and `ExtraTranslation` are errors.
- The app supports Android's per-app language setting, with English, Dutch and German as the
  choices.

## Terms

The same words in the web client, the notifications and the Android app.

| English | Dutch | German |
|---|---|---|
| My Day | Mijn dag | Mein Tag |
| Important | Belangrijk | Wichtig |
| Planned | Gepland | Geplant |
| Assigned to me | Aan mij toegewezen | Mir zugewiesen |
| Tasks (the default list) | Taken | Aufgaben |
| All | Alles | Alle |
| Completed | Voltooid | Erledigt |
| list | lijst | Liste |
| group (of lists) | groep | Gruppe |
| task | taak | Aufgabe |
| step | stap | Schritt |
| Add to My Day | Toevoegen aan Mijn dag | Zu „Mein Tag“ hinzufügen |
| Suggestions | Suggesties | Vorschläge |
| reminder / Remind me | herinnering / Herinner me | Erinnerung / Erinnere mich |
| due date | vervaldatum | Fälligkeitsdatum |
| Repeat | Herhalen | Wiederholen |
| Daily, Weekdays, Weekly, Monthly, Yearly | Dagelijks, Werkdagen, Wekelijks, Maandelijks, Jaarlijks | Täglich, Wochentags, Wöchentlich, Monatlich, Jährlich |
| category | categorie | Kategorie |
| attachment / Add file | bijlage / Bestand toevoegen | Anhang / Datei hinzufügen |
| note | notitie | Notiz |
| Mark as important | Markeren als belangrijk | Als wichtig markieren |
| Mark as completed | Markeren als voltooid | Als erledigt markieren |
| Share list | Lijst delen | Liste teilen |
| invite link | uitnodigingslink | Einladungslink |
| member / owner | lid / eigenaar | Mitglied / Besitzer |
| Assign to | Toewijzen aan | Zuweisen an |
| Leave list | Lijst verlaten | Liste verlassen |
| Stop sharing | Delen stoppen | Teilen beenden |
| Earlier, Today, Tomorrow, Later this week, Next week, Later | Eerder, Vandaag, Morgen, Later deze week, Volgende week, Later | Früher, Heute, Morgen, Später diese Woche, Nächste Woche, Später |
| theme | thema | Design |
| Print list | Lijst afdrukken | Liste drucken |

Add a row when a new term appears in more than one place.
