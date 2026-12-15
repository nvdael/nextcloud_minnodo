#!/bin/sh
# Checks that Minnodo's version is the same in every file that holds it (see
# docs/releasing.md#versions). Given a tag, such as v0.3.0, checks that it matches too.
set -eu
cd "$(dirname "$0")/../.."

info=$(sed -n 's:^[[:space:]]*<version>\(.*\)</version>$:\1:p' nextcloud/appinfo/info.xml)
package=$(sed -n 's/^  "version": "\(.*\)",$/\1/p' nextcloud/package.json)
lock=$(sed -n 's/^  "version": "\(.*\)",$/\1/p' nextcloud/package-lock.json)
gradle=$(sed -n 's/^minnodo\.version=//p' android/gradle.properties)

echo "nextcloud/appinfo/info.xml      $info"
echo "nextcloud/package.json          $package"
echo "nextcloud/package-lock.json     $lock"
echo "android/gradle.properties       $gradle"

if [ -z "$info" ] || [ "$package" != "$info" ] || [ "$lock" != "$info" ] || [ "$gradle" != "$info" ]; then
	echo "::error::The version numbers differ"
	exit 1
fi

if [ $# -gt 0 ] && [ "$1" != "v$info" ]; then
	echo "::error::Tag $1 does not match version $info"
	exit 1
fi
