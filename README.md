# Wallet API

Java 21 / Spring Boot wallet API. All amounts are whole paise (`long`).

## Run and test

```sh
./mvnw spring-boot:run
./mvnw test
```

Windows: use `.\mvnw.cmd` in place of `./mvnw`. Runtime data is stored in file-backed
H2 at `./data/walletdb`; tests use in-memory H2.

## Try it

```sh
curl -X POST http://localhost:8080/accounts -H "Content-Type: application/json" -d '{"ownerName":"Mina"}'
curl -X POST http://localhost:8080/accounts -H "Content-Type: application/json" -d '{"ownerName":"Sam"}'
curl -X POST http://localhost:8080/accounts/1/deposits -H "Content-Type: application/json" -d '{"amount":1250}'
curl http://localhost:8080/accounts/1/balance
curl -X POST http://localhost:8080/transfers -H "Content-Type: application/json" -H "Idempotency-Key: transfer-1" -d '{"fromAccountId":1,"toAccountId":2,"amount":300}'
curl http://localhost:8080/accounts/1/transactions
```

Use the account IDs returned by account creation. The transaction history lists signed
ledger entries; the two sides of a transfer share a `transactionId`.

## Design and limitations

- Transfers lock accounts in ascending ID order, conditionally debit only when funds
  are sufficient, and credit with overflow checking. Balance updates and ledger entries
  commit or roll back together.
- Deposits and transfers accept an optional `Idempotency-Key`. Successful repeats with
  the same request replay the saved response; key reuse for a different request returns
  422. Failed operations do not reserve keys.
- Unknown accounts return 404; non-positive amounts and same-account transfers return
  400. Insufficient funds and balance overflow return 422. Errors share a JSON shape.
- There is no authentication or authorization. The app uses one file-backed H2
  database, and the H2 console is enabled at `/h2-console` with the `sa` user and blank
  password. Do not expose it to untrusted networks.

**Next:** add authentication and disable the H2 console outside local development.
