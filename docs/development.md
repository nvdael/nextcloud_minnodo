# Development

How to work on Minnodo on your own computer.

## What you need

- Git.
- Docker with Docker Compose, for a local Nextcloud and for Composer.
- Node.js 24, the version in `nextcloud/.nvmrc`, with npm. Nextcloud's packages do not support a
  newer Node.js yet: with Node.js 26 the build crashed.
- Android Studio, for the Android part. Gradle runs on JDK 25 (`android/gradle/gradle-daemon-jvm.properties`)
  and downloads it when no JDK 25 is installed.

PHP and Composer need not be installed: Composer runs in a container, and the tests run inside the
local Nextcloud.

## A local Nextcloud

`dev/docker-compose.yml` runs Nextcloud with MariaDB, and a second container that runs Nextcloud's
cron every five minutes, so background jobs work as on a real server. The folder `nextcloud/` is
mounted as `custom_apps/minnodo`, so changes are live without copying.

Build the web client first (see [Web client](#web-client)), then:

```sh
docker compose -f dev/docker-compose.yml up -d
```

- The first start installs Nextcloud, which takes a minute or two; `occ` works once it is done.
  Right after installing, `dev/hooks/post-installation/minnodo.sh` turns on debug mode and
  enables Minnodo.
- Debug mode shows errors in full, and only with it does `occ` have the `migrations:` commands.
- Browsers load the app's files again on every page load, so a new build shows after a normal
  reload: `dev/apache/minnodo-dev.conf` sends them with `Cache-Control: no-cache`. Without it they
  would keep the old files for half a year, because Nextcloud's `.htaccess` allows that and in
  debug mode Nextcloud leaves out the version in their address. A released app does not need
  this: there the address holds the app's version, which goes up with every release.
- Nextcloud caches its routes in APCu: for an hour, or 3 seconds in debug mode. A new address
  that still gives 404, for example right after turning debug mode on, needs
  `docker compose -f dev/docker-compose.yml restart nextcloud`.
- Nextcloud is at <http://localhost:8080>, with the user `admin` and password `admin`. These are
  for local development only.
- `localhost` and `10.0.2.2` (the host as seen from the Android emulator) are trusted domains.
- Nextcloud 35 is the default. To try 34, start over and choose it:
  `NEXTCLOUD_VERSION=34 docker compose -f dev/docker-compose.yml up -d`. Nextcloud cannot go back to
  an older version on the same data.
- To start over: `docker compose -f dev/docker-compose.yml down -v`.
- Nextcloud runs Minnodo's migrations when the app is enabled or its version goes up. A new
  migration while the version stays the same is run with
  `docker compose -f dev/docker-compose.yml exec -u www-data nextcloud php occ migrations:migrate minnodo`
  (in debug mode).
- To try the API by hand:
  `curl -u admin:admin -H 'OCS-APIRequest: true' -H 'Accept: application/json' http://localhost:8080/ocs/v2.php/apps/minnodo/api/v1/sync`.

Users and a group for trying out sharing (Nextcloud wants passwords of at least 10 characters):

```sh
dc="docker compose -f dev/docker-compose.yml exec -u www-data"
$dc -e OC_PASS=anna-minnodo-dev nextcloud php occ user:add --password-from-env anna
$dc -e OC_PASS=bram-minnodo-dev nextcloud php occ user:add --password-from-env bram
$dc nextcloud php occ group:add family
$dc nextcloud php occ group:adduser family anna
$dc nextcloud php occ group:adduser family bram
```

## The Nextcloud app

### Web client

In `nextcloud/`:

```sh
npm ci
npm run dev        # builds into js/ and css/, and again on every change; reload the page
npm run build      # production build
npm run lint       # ESLint with Nextcloud's rules (lint:fix to fix)
npm run typecheck  # vue-tsc
npm test           # Vitest
npm run l10n       # writes the generated translation files; see translations.md
```

### PHP

The PHP tools each have their own folder in `nextcloud/vendor-bin/`, so their dependencies cannot
clash. Composer runs in the `composer` container, from the repository's root:

```sh
composer="docker compose -f dev/docker-compose.yml run --rm composer"
$composer install           # the tools; again after a change in composer.json
$composer run lint          # PHP syntax
$composer run cs:check      # code style (cs:fix to fix)
$composer run psalm         # static analysis
$composer run openapi       # regenerate the openapi*.json files after changing the API
```

The container has the newest PHP. CI also runs lint, code style and Psalm on PHP 8.4, the lowest
version Minnodo supports, and Psalm checks against 8.4 here too.

The PHPUnit tests need a Nextcloud around them, so they run in the local Nextcloud:

```sh
docker compose -f dev/docker-compose.yml exec -u www-data nextcloud \
  php custom_apps/minnodo/vendor-bin/phpunit/vendor/bin/phpunit -c custom_apps/minnodo/tests/phpunit.xml
```

`tests/Unit/` tests classes on their own, with Nextcloud's services replaced by stubs;
`tests/Integration/` tests the app inside the running Nextcloud, with its real services and
database. Some tests run the [shared test cases](#shared-test-cases), which the compose file mounts
as `custom_apps/minnodo/testdata`; CI copies them there.

## Android

Open the folder `android/` in Android Studio and run the configuration **app-dev** (Minnodo Dev).

- **An emulator**: log in to `http://10.0.2.2:8080`. From Android 17 on, Minnodo Dev first asks
  for access to nearby devices, because `10.0.2.2` is on the local network (see
  [android.md](android.md#the-local-network)).
- **A phone on USB, or an emulator**: run `adb reverse tcp:8080 tcp:8080` and log in to
  `http://localhost:8080`, which needs no permission.

Minnodo Dev allows plain HTTP only for these two addresses; the libraries require HTTPS. Airplane
mode does not cut the connection through `adb reverse`: to try the app offline, run
`adb reverse --remove tcp:8080` instead.

From the command line, in `android/`:

```sh
./gradlew assembleDebug test   # build everything, Minnodo Dev included, and run the unit tests
./gradlew lintDebug ktlintCheck
./gradlew ktlintFormat         # fix the code style
./gradlew connectedDebugAndroidTest   # the instrumented tests, on the running emulator or phone
```

The instrumented tests bring their own fake server and do not need the development server. The
fake server lives in `data/src/sharedTest`; the tests of `data` on the JVM and on a device use it,
and so do the screen tests of `ui`, which log in to it as the app does. CI cannot run them,
because it has no emulator: run them before pushing a change to `data` or `ui`. The tests of a
large screen give the emulator or phone a tablet's size while they run, and its own size back
afterwards.

Check performance on a low-spec emulator (little memory, a slow CPU), not only on a fast phone.

## Shared test cases

`testdata/` is for JSON files with cases for the rules both clients implement:

| File | Rules |
|---|---|
| `repeat.json` | The next due date of a repeating task, and the IDs of its next task and of that task's steps. |
| `positions.json` | Making position keys between two others. |
| `settings.json` | The user's settings and their defaults, and the sort choices each smart list offers. |
| `sorting.json` | The order of a list's tasks with each sort choice, reversed or not. |
| `smart-lists.json` | Which tasks a smart list and the My Day suggestions show. |
| `themes.json` | The palette, the fallback theme, and each background's accent and layers. |
| `categories.json` | The colour a category name shows in, giving a task a category, renaming one on a task, and the colour of a new category. |
| `search.json` | Which tasks a search finds: every word, without regard to capitals and accents, in the title, the note or a step. |
| `reminders.json` | Moving a reminder by whole days in its time zone, and To Do's choices for a reminder: *Later today*, *Tomorrow* and *Next week*. |

Each case has an input and the expected result. The TypeScript tests (`nextcloud/src/model/`) and
the Kotlin tests (`android/model/`) both run every case. To change a rule, change the cases first,
then both implementations. The server's PHP tests run the cases of repeating tasks and of moving
reminders too, because the server completes tasks from a reminder's button, and those of the colour of
a new category, because it adds categories when it imports.

## Working agreements

- **English** for code, comments, docs and commit messages.
- **Docs move with the code**: a change in behaviour, API, data model or sync updates the matching
  page in `docs/` in the same commit. The [specification](spec.md) marks what is *Decided*,
  *Proposed* or *Open*; ask before building something *Open*.
- **Versions**: look up the current stable version of a tool or library when adding it.
- **Dependencies**: follow the [licence rule](architecture.md#dependencies-and-licences).
- **Commit messages** are the release notes: see
  [releasing.md](releasing.md#commit-messages-are-the-release-notes).
