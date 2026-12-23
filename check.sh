#!/usr/bin/env bash
for py in python python3; do
  if "$py" -c 'import sys; sys.exit(sys.version_info < (3, 8))' 2>/dev/null; then
    break
  fi
  py=
done
if [[ -z "$py" ]] || ! command -v curl >/dev/null; then
  echo "FAIL requires curl and Python 3.8+"
  exit 1
fi

exec "$py" - "${1:-http://localhost:8080}" <<'PY'
import json
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from threading import Barrier
from uuid import uuid4

base = sys.argv[1].rstrip("/")
run = uuid4().hex

def expect(actual, expected, label):
    if actual != expected:
        raise ValueError(f"{label} expected {expected}, got {actual}")

def request(path, body=None, key=None, allowed=(200,)):
    cmd = ["curl", "-q", "-sS", "--max-time", "30", "-w", "\n%{http_code}", base + path]
    if body is not None:
        cmd += ["-H", "Content-Type: application/json", "--data-binary", json.dumps(body)]
    if key:
        cmd += ["-H", f"Idempotency-Key: {run}-{key}"]
    raw, code = subprocess.check_output(cmd, text=True).rsplit("\n", 1)
    if int(code) not in allowed:
        raise ValueError(f"{path} expected {allowed}, got HTTP {code} {raw}")
    return int(code), json.loads(raw)

def create(name):
    _, account = request("/accounts", {"ownerName": name}, allowed=(201,))
    expect(account["balancePaise"], 0, name)
    return account["id"]

def balance(account):
    return request(f"/accounts/{account}/balance")[1]["balancePaise"]

def balances(left, right):
    expect((balance(a), balance(b)), (left, right), "balances A/B")

def transfer(amount, target, key, allowed=(200,)):
    body = {"fromAccountId": a, "toAccountId": target, "amount": amount}
    return request("/transfers", body, key, allowed)[0]

def parallel(i):
    ready.wait(timeout=20)
    return transfer(1000, b, f"parallel-{i}", (200, 422))

def passed(detail):
    global step
    print(f"PASS {step}  {detail}", flush=True)
    step += 1

step = 1
try:
    a, b = create("A"), create("B")
    if a == b:
        raise ValueError("duplicate account ID")
    balances(0, 0)
    passed(f"A (id {a}) = 0, B (id {b}) = 0")

    deposit = (f"/accounts/{a}/deposits", {"amount": 10000}, "deposit")
    original = request(*deposit)
    balances(10000, 0)
    passed("deposited 10000, A=10000")

    expect(request(*deposit), original, "replayed status and body")
    balances(10000, 0)
    passed("same key and response, A=10000")

    transfer(3000, b, "payment")
    balances(7000, 3000)
    passed("transferred 3000, A=7000 B=3000")

    transfer(999999, b, "excess", (422,))
    balances(7000, 3000)
    passed("999999 returned 422, balances unchanged")

    for amount, target, key in [(0, b, "zero"), (-100, b, "negative"), (1, a, "self")]:
        transfer(amount, target, key, (400,))
        balances(7000, 3000)
    passed("0, -100 and A to A returned 400, balances unchanged")

    request("/accounts/9223372036854775807/balance", allowed=(404,))
    passed("unknown account returned 404")

    ready = Barrier(20)
    with ThreadPoolExecutor(max_workers=20) as pool:
        codes = list(pool.map(parallel, range(20)))
    expect((codes.count(200), codes.count(422)), (7, 13), "parallel successes/refusals")
    balances(0, 10000)
    passed("20 transfers of 1000, 7 succeeded, 13 refused, A=0 B=10000")

    for account, count, total in [(a, 9, 0), (b, 8, 10000)]:
        _, entries = request(f"/accounts/{account}/transactions")
        expect(len(entries), count, f"entry count for {account}")
        for entry in entries:
            expect(entry["accountId"], account, "ledger account")
        expect(sum(e["amountPaise"] for e in entries), total, "ledger sum")
        expect(balance(account), total, "balance")
    passed("ledger sums match both balances, A=0 B=10000")
except Exception as error:
    print(f"FAIL {step}  {error}")
    for remaining in range(step + 1, 10):
        print(f"FAIL {remaining}  blocked by step {step}")
    sys.exit(1)
PY
