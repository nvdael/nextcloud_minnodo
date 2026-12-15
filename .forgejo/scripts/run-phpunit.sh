#!/bin/sh
# Runs the PHPUnit tests inside a Nextcloud server, once per database: SQLite, MariaDB and
# PostgreSQL. For CI: it runs in the official Nextcloud image, with the app and its PHPUnit
# installed in /usr/src/nextcloud/apps/minnodo, and the databases reachable as "mariadb" and
# "postgres" with the password "minnodo".
set -eu

cd /usr/src/nextcloud

# Nextcloud's commands must run as the user that owns its files.
as_nextcloud() {
	runuser -u www-data -- "$@"
}

# Waits until a database accepts connections.
wait_for() {
	tries=0
	until php -r "exit(@fsockopen('$1', $2) ? 0 : 1);"; do
		tries=$((tries + 1))
		if [ "$tries" -ge 60 ]; then
			echo "::error::$1 does not accept connections on port $2"
			exit 1
		fi
		sleep 1
	done
}

chown -R www-data:www-data .

for database in sqlite mysql pgsql; do
	echo "::group::Nextcloud with $database"
	# Starts every database with a new installation.
	rm -rf config/config.php data
	case "$database" in
		sqlite)
			set --
			;;
		mysql)
			wait_for mariadb 3306
			set -- --database-host=mariadb --database-user=root --database-pass=minnodo --database-name=nextcloud
			;;
		pgsql)
			wait_for postgres 5432
			set -- --database-host=postgres --database-user=postgres --database-pass=minnodo --database-name=nextcloud
			;;
	esac
	as_nextcloud php occ maintenance:install --database="$database" --admin-user=admin --admin-pass=admin "$@"
	as_nextcloud php occ app:enable minnodo
	(cd apps/minnodo && as_nextcloud php vendor-bin/phpunit/vendor/bin/phpunit -c tests/phpunit.xml)
	echo "::endgroup::"
done
