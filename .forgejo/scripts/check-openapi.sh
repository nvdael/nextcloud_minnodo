#!/bin/sh
# Checks that the OpenAPI descriptions in nextcloud/ describe the controllers as they are (see
# docs/api.md): openapi.json for users, openapi-administration.json for administrators, and
# openapi-full.json with both. Until the app has an API, an OCS route or capabilities, there is
# nothing to describe and no openapi.json.
set -eu
cd "$(dirname "$0")/../../nextcloud"

work=$(mktemp -d)
mkdir "$work/before"
had_spec=false
if [ -f openapi.json ]; then
	cp openapi*.json "$work/before/"
	had_spec=true
fi

if ! vendor-bin/openapi-extractor/vendor/bin/generate-spec >"$work/log" 2>&1; then
	if [ "$had_spec" = false ] && grep -q "No routes or capabilities defined" "$work/log"; then
		echo "The app has no API yet, so there is no openapi.json"
		exit 0
	fi
	cat "$work/log"
	exit 1
fi

if [ "$had_spec" = false ]; then
	echo "::error::openapi.json is missing: run composer run openapi and commit the files"
	exit 1
fi
mkdir "$work/after"
cp openapi*.json "$work/after/"
if ! diff -ru "$work/before" "$work/after"; then
	echo "::error::The OpenAPI descriptions are out of date: run composer run openapi and commit the files"
	exit 1
fi
echo "The OpenAPI descriptions are up to date"
