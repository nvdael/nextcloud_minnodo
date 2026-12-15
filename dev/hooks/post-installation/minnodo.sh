#!/bin/sh
# Runs once, when the first start has installed Nextcloud (see docs/development.md): turns on
# debug mode and enables Minnodo.
set -eu
php /var/www/html/occ config:system:set debug --value=true --type=boolean
php /var/www/html/occ app:enable minnodo
