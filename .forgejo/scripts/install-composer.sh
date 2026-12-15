#!/bin/sh
# Installs the latest stable Composer as /usr/local/bin/composer, after checking it against the
# checksum getcomposer.org publishes. For CI, in images that have PHP but no Composer.
set -eu

php -r '
$url = "https://getcomposer.org/download/latest-stable/composer.phar";
$phar = file_get_contents($url);
$sum = trim(file_get_contents("$url.sha256"));
if ($phar === false || hash("sha256", $phar) !== $sum) {
	fwrite(STDERR, "Composer does not match its checksum\n");
	exit(1);
}
file_put_contents("/usr/local/bin/composer", $phar);
chmod("/usr/local/bin/composer", 0755);
'
composer --version
