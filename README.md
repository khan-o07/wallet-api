# Wallet API

A Java 21 Spring Boot API for deposits, transfers, balances, and transaction history.
Money is stored as a `long` in paise. For example, 1,250 paise is ₹12.50.

## Run and test

Install JDK 21 and run these commands from the project root. The Maven Wrapper
downloads Maven on first use.

| Task | PowerShell | Linux or macOS |
| --- | --- | --- |
| Run tests | `.\mvnw.cmd test` | `./mvnw test` |
| Start the API | `.\mvnw.cmd spring-boot:run` | `./mvnw spring-boot:run` |

The server listens on port 8080. H2 saves data under `./data/walletdb` across
restarts. Tests use in-memory H2.

For nine live checks, leave the server running and run `bash check.sh` in
Bash (Git Bash on Windows) with curl and Python 3.8+ on PATH. Python handles
JSON and parallel curl calls. Each run creates two accounts and leaves 10,000
paise in the second account. Use a test database. For a different server,
run `bash check.sh http://127.0.0.1:18081`.

## Try it with curl

Run either example in a second terminal. Each run creates two accounts and
uses their returned IDs. Repeat just the transfer command to try a safe retry.

### PowerShell

```powershell
$base = 'http://localhost:8080'
$json = 'Content-Type: application/json'
$mina = '{"ownerName":"Mina"}' | curl.exe -sS -H $json --data-binary '@-' "$base/accounts" | ConvertFrom-Json
$sam = '{"ownerName":"Sam"}' | curl.exe -sS -H $json --data-binary '@-' "$base/accounts" | ConvertFrom-Json
$from = $mina.id
$to = $sam.id

'{"amount":1250}' | curl.exe -sS -H $json -H "Idempotency-Key: deposit-$from" --data-binary '@-' "$base/accounts/$from/deposits"
$payment = @{ fromAccountId = $from; toAccountId = $to; amount = 300 } | ConvertTo-Json -Compress
$payment | curl.exe -sS -H $json -H "Idempotency-Key: transfer-$from-$to" --data-binary '@-' "$base/transfers"

curl.exe -sS "$base/accounts/$from/balance"
curl.exe -sS "$base/accounts/$to/balance"
curl.exe -sS "$base/accounts/$from/transactions"
```

### Bash

This example uses Python 3 to read the account IDs.

```bash
base=http://localhost:8080
json='Content-Type: application/json'
py=python3
python3 --version >/dev/null 2>&1 || py=python
account_id() {
  "$py" -c 'import json, sys; print(json.load(sys.stdin)["id"])'
}
from=$(curl -fsS -H "$json" -d '{"ownerName":"Mina"}' "$base/accounts" | account_id)
to=$(curl -fsS -H "$json" -d '{"ownerName":"Sam"}' "$base/accounts" | account_id)

curl -fsS -H "$json" -H "Idempotency-Key: deposit-$from" \
  -d '{"amount":1250}' "$base/accounts/$from/deposits"
payment=$(printf '{"fromAccountId":%s,"toAccountId":%s,"amount":300}' "$from" "$to")
curl -fsS -H "$json" -H "Idempotency-Key: transfer-$from-$to" \
  -d "$payment" "$base/transfers"

curl -fsS "$base/accounts/$from/balance"
curl -fsS "$base/accounts/$to/balance"
curl -fsS "$base/accounts/$from/transactions"
```

Expect `balancePaise` of **950** for Mina and **300** for Sam. Mina’s history
shows +1250 and −300 paise. The two sides of a transfer share a `transactionId`.

## Design and retries

- Transfers lock both accounts in ascending ID order. The debit requires enough
  funds, and the credit checks for overflow. Balances and ledger entries commit
  or roll back together.
- Deposits and transfers accept an optional `Idempotency-Key`. The unique key,
  HTTP status, and JSON body commit with the balance change. Only successes are
  stored. Failed requests can be retried with the same key.
- A matching operation, account IDs, and amount replay the original status and
  body. Changing any of these under a saved key returns HTTP 422. Without a key,
  each request runs independently.

## Assumptions

- Accounts start at zero. `ownerName` must be nonblank and at most 255 characters.
- Use positive whole paise, distinct accounts for transfers, and each JSON field
  only once. Keys are case-sensitive and shared across operations. Send at most
  one key, nonblank and up to 255 characters, without commas.
- Invalid input returns HTTP 400, unknown accounts return 404, and insufficient
  funds or balance overflow return 422.

## Limitations and next step

This local demo has no authentication or authorization. Anyone who can reach
the API can read balances and move money. The next step is to restrict account
access to authenticated owners.
