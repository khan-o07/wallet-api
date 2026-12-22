# Project Instructions

## Goal and constraints

- Build a small wallet API. Prefer simple, direct code over clever abstractions or unnecessary services and libraries.
- Use Java 21, Spring Boot, Maven Wrapper, and H2. Use file-backed H2 for normal runtime and in-memory H2 for tests.
- Keep the design to controller, service, and repository layers, with request and response DTOs and one consistent JSON error format.
- Represent money as `long` paise. Reject non-positive amounts, prevent arithmetic overflow, and never allow a negative balance.
- Keep each transfer in one transaction and make transfers safe under concurrent requests.
- The API uses `ownerName`, `fromAccountId`, and `toAccountId` as its public field names.
- Idempotency replays the original status and response body. Store only successful requests; failed requests can be retried.
- Add tests with each feature and run the relevant tests before reporting that step complete.
- Ignore generated build output, Maven caches, and H2 database files in Git.

## Working sequence

- Work one step at a time. After each step, summarize the changes and verification, then stop for the user's next instruction.
- Ask the user only when a choice changes money behavior, the API, or the project scope. Decide smaller implementation details and record them under **Assumptions** in the README.
- Implement in this order: project guidance and setup; account creation, balance lookup, and deposit; atomic transfer; concurrency and transfer tests; idempotency; strict review and fixes for confirmed issues; README.
- During strict review, list issues before making changes. Fix only confirmed real issues after the user asks for fixes.

## API and correctness

- Validate request DTOs at the API boundary and return a clear 404 for unknown accounts.
- Use one structured error response for validation and business errors.
- For money operations, check positive amounts and use overflow-safe arithmetic before writing balances.
- For transfers, reject same-account requests. Debit conditionally only when the source has enough funds, and update accounts in ascending account-ID order within the transaction. Roll back all changes on any failure.
- For idempotent operations, persist the idempotency key and request identity/result in the same transaction as a successful operation, with a database uniqueness constraint. A matching replay returns the stored status and body; a body mismatch returns 422.

