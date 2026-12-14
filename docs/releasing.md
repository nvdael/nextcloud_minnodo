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
  `MAJOR.MINOR.PATCH`. It is in `nextcloud/appinfo/info.xml`, `nextcloud/package.json` and
  `android/gradle.properties` (`minnodo.version`), and these three always match.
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

In `.forgejo/workflows/`:

| Workflow | Runs on | Does |
|---|---|---|
| `ci.yml` | Every push and pull request | PHP: syntax, code style, Psalm, PHPUnit against Nextcloud 34 and 35 with SQLite, MariaDB and PostgreSQL; checks that `openapi.json` is up to date. Web client: lint, Vitest, build. Android: unit tests, lint, building Minnodo Dev. Checks that the three version numbers match. |
| `release.yml` | A tag `v*` | Runs `ci.yml` for the tagged commit; builds the app archive; publishes the Forgejo release with its notes and the archive. |

### The app archive

`minnodo-<version>.tar.gz` holds one folder, `minnodo/`, as Nextcloud expects:

- included: `appinfo/`, `lib/`, `templates/`, `img/`, `l10n/`, the built `js/`, `vendor/` when the
  app has runtime PHP dependencies (installed with `composer install --no-dev`), `LICENSE` and
  `README.md`;
- left out: `src/`, `tests/`, `node_modules/`, development configuration and anything else not
  needed on a server.

### The release notes step

The step "Publish release notes" makes the notes from the commits as described above. It is the
same step as in the owner's other repositories: take it from one of those rather than writing a
new one, so all repositories publish their notes the same way. Adjust its tag pattern to `v*`.

It goes through all tags in version order and publishes a release for every tag that has none yet,
so a release that failed is published by the next run.

## Making a release

1. Make sure `main` is green in CI.
2. Raise the version in the three files and commit: `chore: release 0.3.0`.
3. Tag the commit and push the tag:

   ```sh
   git tag v0.3.0
   git push origin v0.3.0
   ```

4. The release workflow builds and publishes the release. Check the release page and its notes.

Administrators update by downloading the archive and replacing `custom_apps/minnodo` with it,
then running `occ upgrade` (or opening Nextcloud, which offers the update).

## The Nextcloud App Store

Minnodo goes into the App Store once the first version is stable. Until then, releases are only on
Forgejo. The steps, for when the time comes:

1. Make the repository visible to the public: the App Store requires a public repository.
2. Make a private key and a certificate signing request for the app ID:

   ```sh
   openssl req -nodes -newkey rsa:4096 -keyout minnodo.key -out minnodo.csr -subj "/CN=minnodo"
   ```

3. Send `minnodo.csr` in a pull request to Nextcloud's certificate repository on GitHub, with a
   link to the public repository. Nextcloud answers with `minnodo.crt`.
4. Register the app in the App Store with the certificate and a signature of the app ID.
5. Store the private key and an App Store token as secrets in Forgejo. The release workflow then
   signs each archive (`openssl dgst -sha512 -sign`) and uploads it to the App Store after
   publishing it on Forgejo.

Keep the private key safe and out of the repository: renewing the certificate deletes all earlier
releases in the App Store. The App Store has its own rules for apps; read them again before
registering.

## Android

- This repository releases no APK and no Android packages. Minnodo Dev is built in CI only to
  prove the libraries work.
- Apps built from this repository include it as a Git submodule, pinned to a release tag, and
  release on their own schedule.
- The server stays compatible with older Android builds within an API version (see
  [api.md](api.md#versions-of-the-api)). A change that needs a newer server raises the minimum
  `apiVersion` the Android code accepts, and is mentioned in the release notes.
