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
$base = 'http://127.0.0.1:8080'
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
base=http://127.0.0.1:8080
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

## API reference

| Method and path | Input | Success |
| --- | --- | --- |
| POST /accounts | `{"ownerName":"Mina"}` | 201 with id, ownerName, balancePaise |
| GET /accounts/{id}/balance | None | 200 with current account |
| POST /accounts/{id}/deposits | `{"amount":1250}` | 200 with account at deposit time |
| POST /transfers | `{"fromAccountId":1,"toAccountId":2,"amount":300}` | 200 with transfer fields |
| GET /accounts/{id}/transactions | Optional afterId and limit | 200 with entries in ascending ID order |

For long histories start with `GET /accounts/1/transactions?limit=50`. Pass the last entry's **id** as the next exclusive cursor, for example `?afterId=72&limit=50`. Stop on an empty array. IDs can have gaps across accounts. Later commits can appear on subsequent pages. This is a live feed, not a point-in-time snapshot.

**Assumptions for paging**
Omitting both parameters keeps the original full array. Supplying only afterId selects 50 rows. Valid limits are 1–200, and afterId must be nonnegative. An invalid bound returns 400. For new clients, always supply a limit.

Example business error for a transfer with insufficient funds

```json
{"timestamp":"2026-01-01T00:00:00Z","status":422,"error":"Unprocessable Content","message":"Insufficient balance","path":"/transfers"}
```

## Running in Docker

Run `docker compose up --build` and use http://127.0.0.1:8080. The multi-stage build runs the tests. The JVM runs as UID 10001. Compose publishes the port on host loopback and stores H2 files in the wallet-data volume. Run `docker compose down` to stop while retaining the volume. Containers on the same network can reach the API. Keep that network private.

For a packaged smoke test with Java 21, Bash, Python 3.8+ and curl, run `./mvnw clean verify` followed by `bash verify-live.sh`. Leave port 18081 free. The script starts two successive JVMs on a temporary file database and checks the original deposit response, balance and ledger after restart. CI also validates the Compose file.

## How money moves

```mermaid
flowchart TD
    Client --> Controllers
    Controllers -->|Reads and account creation| AccountService
    Controllers -->|Money writes| IdempotencyService
    IdempotencyService --> AccountService
    IdempotencyService --> StoredRequestRepository
    AccountService --> AccountRepository
    AccountService --> LedgerEntryRepository
    AccountRepository --> H2
    LedgerEntryRepository --> H2
    StoredRequestRepository --> H2
```

```mermaid
sequenceDiagram
    participant C as Client
    participant W as Wallet
    participant D as H2
    C->>W: POST transfer with key
    W->>D: Look up key
    alt Stored result
        W-->>C: Replay or 422 on mismatched identity
    else New key
        W->>D: Begin and claim unique key
        W->>D: Lock lower then higher account ID
        W->>D: Conditional debit and checked credit
        alt Success
            W->>D: Append both entries, store result and commit
            W-->>C: 200
        else Business failure
            W->>D: Roll back including key
            W-->>C: Error response
        end
    end
```

If a competing insert wins the unique key, the losing transaction rolls back before looking up the winner. Reuse the same key and payload after an uncertain network outcome. A replay can show an older balance. Read the balance endpoint to get the current value.

```mermaid
erDiagram
    ACCOUNTS ||--o{ LEDGER_ENTRIES : records
    ACCOUNTS {
        bigint id PK
        string owner_name
        bigint balance_paise
        bigint version
    }
    LEDGER_ENTRIES {
        bigint id PK
        bigint account_id FK
        uuid transaction_id
        bigint amount_paise
        string type
        timestamp created_at
    }
    IDEMPOTENCY_REQUESTS {
        bigint id PK
        string request_key UK
        string request_identity
        int response_status
        blob response_body
    }
```

A transfer has two signed entries with the same transaction ID. A deposit has one. The application exposes no ledger edits. The database administrator can still change rows. Before serving HTTP, startup records opening entries for legacy positive balances without history, locking and rechecking each candidate in ID order.

## Operational boundaries

Use synthetic data only. The native server binds to 127.0.0.1 by default. Anyone with access can deposit or transfer. Owner names are labels, not authenticated identities. The H2 file is intended for a single instance. Back up the stopped database before upgrades. Hibernate schema updates do not provide versioned migrations. Ledger entries and replay bodies have no automatic expiry. Monitor disk use and avoid logging key values or response bodies. Never prune replay records without defining a retry window with clients.
