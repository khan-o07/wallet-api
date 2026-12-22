# Wallet API

A Java 21 / Spring Boot wallet API. Amounts are whole paise (`long`).

## Run and test

```powershell
.\mvnw.cmd spring-boot:run
.\mvnw.cmd test
```

On macOS or Linux, use `./mvnw` instead of `.\mvnw.cmd`.

The application stores data in a file-backed H2 database at `./data/walletdb`.
Tests use an in-memory H2 database.

## API examples

Create an account (starts with a zero balance):

```sh
curl -i -X POST http://localhost:8080/accounts \
  -H "Content-Type: application/json" \
  -d '{"ownerName":"Mina"}'
```

Deposit 1,250 paise and read the balance (replace `1` with the returned account ID):

```sh
curl -i -X POST http://localhost:8080/accounts/1/deposits \
  -H "Content-Type: application/json" \
  -d '{"amount":1250}'

curl -i http://localhost:8080/accounts/1/balance
```

Transfer 300 paise between accounts:

```sh
curl -i -X POST http://localhost:8080/transfers \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: transfer-example-1" \
  -d '{"fromAccountId":1,"toAccountId":2,"amount":300}'
```

The idempotency header is optional. Reusing a key for the same operation and values
replays the saved status and JSON body; reusing it for different values returns 422.
Only successful operations reserve a key.

## Design and current limitations

- Controllers call services, which use Spring Data JPA repositories.
- Transfers run in one transaction, lock accounts in ascending ID order, and debit
  only when the source has enough funds. Failed transfers roll back.
- Deposits and transfer credits use overflow-checked arithmetic. Requests must use
  positive whole-paise amounts; an unknown account returns 404.
- Validation and business errors use a shared JSON response with timestamp, status,
  error, message, and path.
- There is no authentication or authorization. The H2 console is enabled at
  `/h2-console`; the configured database user is `sa` with a blank password.

## Next

Add authentication and authorization, and disable the H2 console outside local
development before exposing the API beyond a trusted environment.
