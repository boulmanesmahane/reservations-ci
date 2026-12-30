#!/bin/sh
set -eu
jar=target/reservations-1.0.0.jar
actual=$(sha256sum "$jar")
actual=${actual%% *}
echo "SHA256 reference=$TP6_SHA256 copie=$actual"
if [ "$actual" != "$TP6_SHA256" ]; then
    echo TP6_INTEGRITE_REFUSEE >&2
    exit 1
fi

stop_service() {
    kill -TERM "$pid" 2>/dev/null || :
    for delay in 1 2 3 4 5; do
        kill -0 "$pid" 2>/dev/null || break
        sleep 1
    done
    kill -KILL "$pid" 2>/dev/null || :
    wait "$pid" || :
    echo "STOP pid=$pid"
}
java -jar "$jar" "$TP6_PORT" >service.log 2>&1 &
pid=$!
trap stop_service EXIT
trap 'exit 1' HUP INT TERM
echo "START pid=$pid"
for attempt in 1 2 3 4 5 6 7 8 9 10; do
    sleep 1
    kill -0 "$pid" 2>/dev/null || { cat service.log; exit 1; }
    grep -Fxq "Code 212 : http://127.0.0.1:$TP6_PORT" service.log || continue
    url="http://127.0.0.1:$TP6_PORT/health"
    code=$(curl -q --noproxy '*' -sS --max-time 2 -o health.txt -w '%{http_code}' "$url") || continue
    if [ "$code" = 200 ] && [ "$(cat health.txt)" = ok ] && kill -0 "$pid"; then
        echo "GET $url HTTP 200 ok"
        exit 0
    fi
    echo "Reponse /health incorrecte (HTTP $code)" >&2
    exit 1
done
echo 'Service indisponible apres 10 tentatives' >&2
exit 1
