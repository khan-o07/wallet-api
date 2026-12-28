#!/usr/bin/env bash
# Use a disposable file database to exercise persistence across JVM restarts.
set -euo pipefail
work=$(mktemp -d)
pid=
base=http://127.0.0.1:18081
stop() {
  if [[ -n "$pid" ]]; then
    kill "$pid" 2>/dev/null || true
    wait "$pid" || true
    pid=
  fi
}
cleanup() {
  result=$?
  stop
  if (( result != 0 )); then tail -80 "$work/server.log" >&2; fi
  rm -rf -- "$work"
}
trap cleanup EXIT
start() {
  java -jar target/wallet-api-*.jar --server.port=18081 \
    --spring.datasource.url="jdbc:h2:file:$work/wallet" >>"$work/server.log" 2>&1 &
  pid=$!
  for _ in {1..90}; do
    kill -0 "$pid" || return 1
    if grep -q 'Started WalletApiApplication' "$work/server.log"; then return 0; fi
    sleep 1
  done
  return 1
}
post() {
  curl -fsS --max-time 10 -H 'Content-Type: application/json' "$@"
}
start
bash check.sh "$base"
id=$(post -d '{"ownerName":"Restart test"}' "$base/accounts" | python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])')
account="$base/accounts/$id"
deposit() {
  post -H "Idempotency-Key: restart-$id" -d '{"amount":42}' "$account/deposits"
}
response=$(deposit)
stop
: > "$work/server.log"
start
[[ $(deposit) == "$response" ]]
curl -fsS --max-time 10 "$account/balance" | python3 -c 'import json,sys; assert json.load(sys.stdin)["balancePaise"] == 42'
curl -fsS --max-time 10 "$account/transactions?afterId=0&limit=2" | python3 -c 'import json,sys; assert [e["amountPaise"] for e in json.load(sys.stdin)] == [42]'
echo 'PASS restart preserves balance, ledger and idempotency result'
