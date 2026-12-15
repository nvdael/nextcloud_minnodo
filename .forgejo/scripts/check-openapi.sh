#!/bin/sh
# Checks that nextcloud/openapi.json describes the controllers as they are (see docs/api.md).
# Until the app has an API, an OCS route or capabilities, there is nothing to describe and no
# openapi.json.
set -eu
cd "$(dirname "$0")/../../nextcloud"

work=$(mktemp -d)
had_spec=false
if [ -f openapi.json ]; then
	cp openapi.json "$work/before.json"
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
	echo "::error::openapi.json is missing: run composer run openapi and commit the file"
	exit 1
fi
if ! cmp -s "$work/before.json" openapi.json; then
	echo "::error::openapi.json is out of date: run composer run openapi and commit the file"
	diff -u "$work/before.json" openapi.json || true
	exit 1
fi
echo "openapi.json is up to date"
