#!/usr/bin/env bash
# Starts a real Paper server with the freshly built plugin and checks that it enables cleanly.
set -euo pipefail

JAR=$(ls target/minechess-*.jar | head -1)
rm -rf smoke && mkdir -p smoke/plugins
cp "$JAR" smoke/plugins/
cd smoke

curl -fsSL "https://fill.papermc.io/v3/projects/paper/versions/26.3/builds/latest" -o build.json
cat build.json | head -c 600; echo
URL=$(jq -r '.downloads["server:default"].url' build.json)
echo "Paper download: $URL"
curl -fsSL "$URL" -o paper.jar

echo "eula=true" > eula.txt
printf "level-type=minecraft\\:flat\ngenerate-structures=false\nspawn-protection=0\nonline-mode=false\n" > server.properties
cat server.properties
mkfifo console
java -Xmx2G -jar paper.jar --nogui < console > server.log 2>&1 &
SERVER=$!
exec 3> console

for _ in $(seq 1 180); do
  grep -q 'Done (' server.log && break
  kill -0 "$SERVER" 2>/dev/null || break
  sleep 2
done

echo "chess engine" >&3
sleep 3
echo "chess selftest" >&3
for _ in $(seq 1 120); do
  grep -qE 'SELFTEST (OK|FAILED)' server.log && break
  sleep 1
done
echo "chess" >&3
sleep 2
echo "stop" >&3
for _ in $(seq 1 40); do
  kill -0 "$SERVER" 2>/dev/null || break
  sleep 2
done
kill "$SERVER" 2>/dev/null || true
exec 3>&-

echo "---- server.log (MineChess lines and errors)"
grep -iE 'minechess|error|exception|selftest|Done \(' server.log || true

grep -q 'MineChess aktiv' server.log
grep -q 'Computergegner bereit' server.log
grep -q 'SELFTEST OK' server.log
if grep -q 'Error occurred while enabling' server.log; then exit 1; fi
echo "SMOKE TEST OK"
