#!/usr/bin/env bash
# Puts the built release APK on the server: tablets see it through download/oyla.json.
# Usage: deploy/scripts/publish-app.sh user@host [releases dir on the host]
set -euo pipefail
host=${1:?"Usage: $0 user@host [releases dir]"}
dir=${2:-/srv/apps/oyla/releases}
out="$(cd "$(dirname "$0")/../.." && pwd)/app/build/outputs/apk/release"
apk="$out/app-release.apk"
meta="$out/output-metadata.json"
[ -f "$apk" ] && [ -f "$meta" ] || { echo "No signed release APK in $out" >&2; exit 1; }
code=$(sed -n 's/.*"versionCode": *\([0-9]*\).*/\1/p' "$meta" | head -1)
name=$(sed -n 's/.*"versionName": *"\([0-9A-Za-z.-]*\)".*/\1/p' "$meta" | head -1)
[ -n "$code" ] && [ -n "$name" ] || { echo "Cannot read the version from $meta" >&2; exit 1; }
sum=$(sha256sum < "$apk" | cut -d' ' -f1)
file="oyla-$name.apk"

old=$(ssh "$host" "mkdir -p '$dir' && cat '$dir/oyla.json' 2>/dev/null || true" | sed -n 's/.*"versionCode": *\([0-9]*\).*/\1/p')
if [ -n "$old" ] && [ "$code" -le "$old" ]; then echo "versionCode $code is not newer than the published $old" >&2; exit 1; fi

scp -q "$apk" "$host:$dir/$file.part"
# The description goes last and in one move, so that a tablet never sees it before the APK.
ssh "$host" "set -e; cd '$dir'
echo '$sum  $file.part' | sha256sum -c --quiet
chmod 644 '$file.part'; mv '$file.part' '$file'; ln -sfn '$file' oyla.apk
printf '{\"versionCode\": %s, \"versionName\": \"%s\", \"file\": \"%s\", \"sha256\": \"%s\"}\n' '$code' '$name' '$file' '$sum' > oyla.json.part
chmod 644 oyla.json.part; mv oyla.json.part oyla.json; cat oyla.json"
