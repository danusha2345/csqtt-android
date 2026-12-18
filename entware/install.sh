#!/bin/sh
set -eu

if [ "$(id -u)" -ne 0 ]; then
	echo "Запустите установку от root." >&2
	exit 1
fi

if [ ! -d /opt/etc ]; then
	echo "Каталог /opt/etc не найден — проверьте, что Entware установлен." >&2
	exit 1
fi

bundle_dir=$(CDPATH='' cd -- "$(dirname -- "$0")" && pwd)
binary=$bundle_dir/opt/bin/csqtt-client
[ -x "$binary" ] || { echo "В архиве нет opt/bin/csqtt-client" >&2; exit 1; }

if [ -x /opt/etc/init.d/S99csqtt ]; then
	/opt/etc/init.d/S99csqtt stop 2>/dev/null || true
fi

mkdir -p /opt/bin /opt/libexec /opt/etc/init.d /opt/var/run/csqtt
cp "$binary" /opt/bin/csqtt-client
cp "$bundle_dir/opt/libexec/csqtt-tun" /opt/libexec/csqtt-tun
cp "$bundle_dir/opt/etc/init.d/S99csqtt" /opt/etc/init.d/S99csqtt
if [ ! -f /opt/etc/csqtt.conf ]; then
	cp "$bundle_dir/opt/etc/csqtt.conf" /opt/etc/csqtt.conf
	chmod 0600 /opt/etc/csqtt.conf
else
	echo "Существующий /opt/etc/csqtt.conf сохранён."
fi
chmod 0755 /opt/bin/csqtt-client /opt/libexec/csqtt-tun /opt/etc/init.d/S99csqtt

echo "CSQTT для Entware установлен. Заполните /opt/etc/csqtt.conf (ENABLED=1) и запустите:"
echo "  /opt/etc/init.d/S99csqtt start"
echo "  /opt/etc/init.d/S99csqtt status"
