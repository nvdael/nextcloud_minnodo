# Translations

Minnodo speaks **English** (the base language), **Dutch** and **German**. Every new text goes into
all three, in the same commit.

Each part uses its platform's own system, so the server and web client work like any Nextcloud
app, and Android like any Android app. The [terms](#terms) below keep the same thing called the
same everywhere.

The articles in [`help/`](help/) are for the people who use Minnodo, so they are in all three languages
too: `<article>.md` in English, `<article>.nl.md` and `<article>.de.md`. They call buttons what the app
calls them; a change of such a text changes the articles in the same commit. The other documentation is
in English only.

## Writing style

- Short and plain, as in To Do: "Add a task", not "Click here to create a new task".
- **Decided:** every language addresses the user informally: Dutch with *je*, German with *du*,
  and every language added later with its informal form. There is no formal version of any
  language.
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
  $l->t('Reminder: {task}');
  $l->n('%n task', '%n tasks', $count);
  ```

- **Files**: `nextcloud/l10n/<language>.json` and `nextcloud/l10n/<language>.js`, for `nl` and
  `de`, plus `de_DE` (see [Formal German in Nextcloud](#formal-german-in-nextcloud)). English needs
  no file. The JSON file looks like this:

  ```json
  {
    "translations": {
      "Add a task": "Taak toevoegen",
      "_%n task_::_%n tasks_": ["%n taak", "%n taken"]
    },
    "pluralForm": "nplurals=2; plural=(n != 1);"
  }
  ```

- The `.json` files of `nl` and `de` are the ones we edit. `npm run l10n` (the script
  `scripts/l10n.mjs`) writes the `.js` files from them and copies `de` to `de_DE`. It also checks
  that every text used in `src/`, `lib/` and `templates/` has a translation in both languages, and
  that no translation is left that the code no longer uses. CI runs the same check with
  `npm run l10n:check`, which also fails when a generated file is out of date.
- The script finds a text in `t('minnodo', '…')` and `n('minnodo', '…', '…', …)` in TypeScript and
  Vue, and in `->t('…')` and `->n('…', '…', …)` in PHP. Write the text there as a plain string, not
  as a variable or a template literal, so the script can see it.
- Changing an English text changes its key: update the translations in the same commit.

### Formal German in Nextcloud

Nextcloud offers two kinds of German: *Deutsch (Persönlich: Du)*, language code `de`, and *Deutsch
(Förmlich: Sie)*, `de_DE`. Minnodo has only the informal texts, but ships them under both codes:
`de_DE.json` and `de_DE.js` are exact copies of `de`, written by `npm run l10n`, never edited by
hand.

- **Why:** when a user's language is `de_DE` and an app has no `de_DE` file, Nextcloud does not
  fall back to `de`. It tries the browser's language instead, and then English. Notifications made
  outside a browser would then come in English.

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
| Add step / Next step | Stap toevoegen / Volgende stap | Schritt hinzufügen / Nächster Schritt |
| Promote to task | Promoveren tot taak | Zur Aufgabe hochstufen |
| Add to My Day | Toevoegen aan Mijn dag | Zu „Mein Tag“ hinzufügen |
| Remove from My Day | Verwijderen uit Mijn dag | Aus „Mein Tag“ entfernen |
| Suggestions | Suggesties | Vorschläge |
| smart list | slimme lijst | intelligente Liste |
| Settings | Instellingen | Einstellungen |
| reminder / Remind me | herinnering / Herinner me | Erinnerung / Erinnere mich |
| due date | vervaldatum | Fälligkeitsdatum |
| Repeat | Herhalen | Wiederholen |
| Daily, Weekdays, Weekly, Monthly, Yearly | Dagelijks, Werkdagen, Wekelijks, Maandelijks, Jaarlijks | Täglich, Wochentags, Wöchentlich, Monatlich, Jährlich |
| category / Pick a category / New category | categorie / Categorie kiezen / Nieuwe categorie | Kategorie / Kategorie auswählen / Neue Kategorie |
| Blue, Green, Orange, Purple, Red, Yellow category (To Do's six) | Blauwe, Groene, Oranje, Paarse, Rode, Gele categorie | Blaue, Grüne, Orange, Lila, Rote, Gelbe Kategorie |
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
| Deleted user (a user who no longer exists) | Verwijderde gebruiker | Gelöschter Benutzer |
| Earlier, Today, Tomorrow, Later this week, Next week, Later | Eerder, Vandaag, Morgen, Later deze week, Volgende week, Later | Früher, Heute, Morgen, Später diese Woche, Nächste Woche, Später |
| Overdue | Te laat | Überfällig |
| theme / Change theme | thema / Thema wijzigen | Design / Design ändern |
| colour / background (of a theme) | kleur / achtergrond | Farbe / Hintergrund |
| Duplicate list / {name} (copy) | Lijst dupliceren / {name} (kopie) | Liste duplizieren / {name} (Kopie) |
| Print list | Lijst afdrukken | Liste drucken |
| Sort / Sorted by … | Sorteren / Gesorteerd op … | Sortieren / Nach … sortiert |
| Search / Searching for “…” | Zoeken / Zoeken naar “…” | Suchen / Suche nach „…“ |
| Keyboard shortcuts (Nextcloud's own words) | Sneltoetsen | Tastaturkürzel |
| Importance, Due date, Alphabetically, Creation date (sort choices) | Belangrijkheid, Vervaldatum, Alfabetisch, Aanmaakdatum | Wichtigkeit, Fälligkeitsdatum, Alphabetisch, Erstellungsdatum |
| Hide completed tasks / Show completed tasks | Voltooide taken verbergen / Voltooide taken tonen | Erledigte Aufgaben ausblenden / Erledigte Aufgaben anzeigen |
| New group / Ungroup lists | Nieuwe groep / Groep opheffen | Neue Gruppe / Gruppe auflösen |
| Due today / Due tomorrow (menu of a task) | Vervalt vandaag / Vervalt morgen | Heute fällig / Morgen fällig |
| Move task to… / Copy task to… | Taak verplaatsen naar… / Taak kopiëren naar… | Aufgabe verschieben nach… / Aufgabe kopieren nach… |
| Create new list from this task | Nieuwe lijst maken van deze taak | Neue Liste aus dieser Aufgabe erstellen |
| Import / Import from {name} | Importeren / Importeren uit {name} | Importieren / Aus {name} importieren |

Add a row when a new term appears in more than one place.
