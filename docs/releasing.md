# Releasing

How a version of Minnodo is made and published.

## Contents

- [Versions](#versions)
- [Commit messages are the release notes](#commit-messages-are-the-release-notes)
- [Workflows](#workflows)
- [Making a release](#making-a-release)
- [The Nextcloud App Store](#the-nextcloud-app-store)
- [Android](#android)

## Versions

- One version for the whole repository, in [semantic versioning](https://semver.org):
  `MAJOR.MINOR.PATCH`. It is in `nextcloud/appinfo/info.xml`, `nextcloud/package.json` with
  `nextcloud/package-lock.json`, and `android/gradle.properties` (`minnodo.version`), and these
  always match. CI checks that with `.forgejo/scripts/check-versions.sh`.
- A release is a tag `vMAJOR.MINOR.PATCH` on a commit of `main`.
- Nextcloud only updates an installed app when the version in `info.xml` goes up, so every release
  raises it.
- Before 1.0.0, versions are `0.x.y`, and anything may still change.

## Commit messages are the release notes

The notes of a release are the commit messages since the previous release, so every commit message
is written as a release note:

- In English.
- The subject starts with its type in lower case, a colon, and the change in lower case:
  `feat: add the settings screen`. The types:

  | Type | For |
  |---|---|
  | `feat` | Something new or changed for the people who use Minnodo. |
  | `fix` | Something that did not work as it should. |
  | `docs` | The README, the documentation, comments or the licence. |
  | `refactor` | Other code, the same behaviour. |
  | `build` | Dependencies and the build. |
  | `ci` | The workflows. |
  | `test` | Only tests. |
  | `chore` | Anything else. |

- The subject says what changes for the people who use Minnodo, not which files changed.
- The body tells the rest in plain words, as a list when there is more than one change.
- Nothing that must not be on the release page, such as a password or a token.

The release notes leave the type out and start each subject with a capital (`Add the settings
screen`), followed by its body. `Co-Authored-By` and `Signed-off-by` lines are left out.

## Workflows

In `.forgejo/workflows/`, with the scripts they use in `.forgejo/scripts/`:

| Workflow | Runs on | Does |
|---|---|---|
| `ci.yml` | Every push to `main` and every pull request | See the jobs below. |
| `release.yml` | A tag `v*` | Runs `ci.yml` for the tagged commit; checks that the tag matches the version; builds the app archive; publishes the Forgejo release with its notes and attaches the archive; copies the releases to GitHub. |

The jobs of `ci.yml`:

| Job | Runner and image | Does |
|---|---|---|
| Version numbers | `docker`, `node:24` | Checks that the version numbers match. |
| Web client | `docker`, `node:24` | ESLint, type check, translations (`npm run l10n:check`), Vitest, build. |
| PHP | `docker`, `php:8.4-cli` | Syntax, code style and Psalm on the lowest supported PHP; checks that the `openapi*.json` files are up to date. |
| PHPUnit | `docker`, `nextcloud:34-apache` and `nextcloud:35-apache` | Installs Nextcloud three times, with SQLite, MariaDB 11.8 and PostgreSQL 18, enables Minnodo and runs PHPUnit each time. |
| Android | `android` | Builds Minnodo Dev, runs the unit tests, lint and ktlint. |

The `android` runner caps its containers at 2 GB and keeps the JDK, Gradle's caches and the
Android SDK in volumes; the job follows the owner's other Android repositories. To fit in 2 GB it
builds, runs the unit tests and lints in three Gradle runs, with a smaller Gradle JVM than on a
developer's machine. Each run gets those settings on its command line, so that nothing on the
runner can override them; the comments in `ci.yml` say why.

### The app archive

`minnodo-<version>.tar.gz` holds one folder, `minnodo/`, as Nextcloud expects:

- included: `appinfo/`, `lib/`, `templates/`, `img/`, `l10n/`, the built `js/` and `css/`,
  `LICENSE` and `README.md`; `vendor/` too, once the app has runtime PHP dependencies (installed
  with `composer install --no-dev`);
- left out: `src/`, `tests/`, `scripts/`, `vendor-bin/`, `node_modules/`, development
  configuration and anything else not needed on a server.

Its SHA-256 checksum is attached as `minnodo-<version>.tar.gz.sha256`.

### The release notes step

The step "Publish release notes" makes the notes from the commits as described above. It is copied
from the owner's other repositories, so all of them publish their notes the same way; only its tag
pattern is `v*` here. Change it in all of them, or not at all.

It goes through all tags in version order and publishes a release for every tag that has none yet,
so a release that failed is published by the next run. The step after it attaches the archive to
the release of the tag being built.

### The copy on GitHub

This repository has a public copy on GitHub, https://github.com/nvdael/nextcloud_minnodo, with the
releases and their archives, so that the archive can be downloaded from there (see
[The Nextcloud App Store](#the-nextcloud-app-store)). The work is done on Forgejo only: the copy
is overwritten with what Forgejo has, so a change made on GitHub is lost.

The app links to documents in this copy, on `main` (`nextcloud/src/model/help.ts`). Installed versions
keep those links, so do not move or rename those files or their headings.

- The branches and tags get there through a push mirror in the repository's settings on Forgejo
  (*Settings → Repository → Mirror settings*), which pushes on every push.
- The releases get there through the last step of `release.yml`, "Copy the releases to GitHub"
  (`.forgejo/scripts/copy-releases-to-github.mjs`). It gives every Forgejo release a GitHub release
  with the same tag, name and notes, and attaches the same files: those of the tag being built from
  `dist/`, older ones downloaded from Forgejo. It leaves alone what GitHub has already, so the next
  run completes a run that failed, and copies releases from before this step too. The newest
  release becomes GitHub's latest.
- That step needs the repository secret `MIRROR_GITHUB_TOKEN`; without it the release job fails
  there, after the Forgejo release is published. The mirror needs a token too. Each is a
  fine-grained GitHub token for that repository only, with *Contents: Read and write*.
- When the release job runs again, it uses the archive that is already on the Forgejo release
  instead of the one it just built, so both release pages have the same file with the same checksum.
- GitHub tokens expire. An expired token stops the mirror without a message anywhere but in its
  settings, so renew both tokens before they expire.

## Making a release

1. Make sure `main` is green in CI.
2. Raise the version and commit: `chore: release 0.3.0`. In `nextcloud/`, `npm version 0.3.0
   --no-git-tag-version` changes `package.json` and `package-lock.json`; change
   `appinfo/info.xml` and `android/gradle.properties` by hand.
3. Tag the commit and push the tag:

   ```sh
   git tag v0.3.0
   git push origin v0.3.0
   ```

4. The release workflow builds and publishes the release, on Forgejo and on GitHub. Check both
   release pages and their notes.

Administrators update by downloading the archive from either release page and replacing
`custom_apps/minnodo` with it, then running `occ upgrade` (or opening Nextcloud, which offers the
update).

## The Nextcloud App Store

Minnodo goes into the App Store once the first version is stable. Until then, releases are only on
Forgejo and GitHub. The steps, for when the time comes:

1. Make a private key and a certificate signing request for the app ID:

   ```sh
   openssl req -nodes -newkey rsa:4096 -keyout minnodo.key -out minnodo.csr -subj "/CN=minnodo"
   ```

2. Send `minnodo.csr` as `minnodo/minnodo.csr` in a pull request to Nextcloud's certificate
   repository on GitHub, with its pull request template filled in and a link to the
   [copy on GitHub](#the-copy-on-github). Its commit needs a `Signed-off-by` line, added by the
   person who sends it (`git commit -s`). Nextcloud answers with `minnodo/minnodo.crt`.
3. Register the app in the App Store with the certificate and a signature of the app ID.
4. Store the private key and an App Store token as secrets in Forgejo. The release workflow then
   signs each archive (`openssl dgst -sha512 -sign`) and, after copying the release to GitHub,
   uploads it to the App Store with the link to the archive there:
   `https://github.com/nvdael/nextcloud_minnodo/releases/download/v<version>/minnodo-<version>.tar.gz`.
   The App Store keeps that link, not the archive: every Nextcloud that installs or updates Minnodo
   downloads it from GitHub.
5. Replace the status in `README.md` with a link to Minnodo in the App Store.

Keep the private key safe and out of the repository. A new key needs a new certificate, and
registering the app with it deletes all earlier releases in the App Store; renewing a certificate
that expires keeps the key and the releases. The App Store has its own rules for apps; read them
again before registering.

## Android

- This repository releases no APK and no Android packages. Minnodo Dev is built in CI only to
  prove the libraries work.
- Apps built from this repository include it as a Git submodule, pinned to a release tag, and
  release on their own schedule.
- The server stays compatible with older Android builds within an API version (see
  [api.md](api.md#versions-of-the-api)). A change that needs a newer server raises the minimum
  `apiVersion` the Android code accepts, and is mentioned in the release notes.
