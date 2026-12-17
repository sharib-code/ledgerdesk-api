# Ledgerdesk · INR banking simulator

A Java 21 and Spring Boot application for a single local operator. Open zero-balance accounts, credit or debit funds and move money between accounts. The React console displays the latest 100 postings across accounts.

[![Windows verification](https://github.com/sharib-code/ledgerdesk-api/actions/workflows/verify.yml/badge.svg)](https://github.com/sharib-code/ledgerdesk-api/actions/workflows/verify.yml) · [See the operator console](https://github.com/sharib-code/ledgerdesk-ui#what-happens-when-you-click-post-transaction)

## How a ₹25 transfer works

Priya has ₹90 and Alex has ₹0. A single POST to `/api/postings` must leave them with ₹65 and ₹25, even if another request arrives during the transfer.

| Step | Implementation | Reason |
| --- | --- | --- |
| Validate | Java records, Bean Validation and BigDecimal | Reject missing IDs, nonpositive amounts, extra decimal places and self-transfers before posting. |
| Lock | SELECT … ORDER BY id FOR UPDATE | Both directions acquire account locks in the same order to reduce deadlock risk. |
| Record | Insert one posting keyed by the request UUID | A retry with a committed ID gets HTTP 409. A new UUID is a new instruction. |
| Move funds | Conditional debit followed by recipient credit | The debit requires sufficient funds. If it updates zero rows, an exception triggers rollback. |
| Commit | Spring @Transactional and JdbcClient | Balances and history commit together. A failed transfer leaves no partial debit or posting. |

[Ledger.java](src/main/java/bank/Ledger.java) handles HTTP requests and transactional SQL in one small Spring Boot service. [Desk.java](src/main/java/bank/Desk.java) configures session authentication and CSRF protection. [The schema](src/main/resources/schema.sql) stores balances as NUMERIC(18,2) and enforces nonnegative balances. This simulator uses a mutable balance and a posting history. A production double-entry ledger would also need balanced journal entries and reconciliation.

## Verification

- **Automated** — [LedgerTest](src/test/java/bank/LedgerTest.java) uses H2 to verify the transfer, duplicate rejection and rollback of an overdraft. GitHub Actions runs Maven verify on Windows with JDK 21.
- **Browser and PostgreSQL 19** — Signed in, opened two accounts, credited ₹100, debited ₹10 and transferred ₹25. Confirmed ₹65 and ₹25, then signed out.
- **Concurrent HTTP requests against PostgreSQL** — Sent two distinct ₹50 debits against ₹65. One returned 204, the other 400. The account ended at ₹15. Replaying the successful UUID returned 409 and left the balance at ₹15. History contained four successful postings.

## Run on Windows

Install JDK 21 and Maven 3.9. In PowerShell run

```powershell
git clone https://github.com/sharib-code/ledgerdesk-api.git ledgerdesk-api
cd ledgerdesk-api
$env:DESK_PASSWORD = Read-Host "Choose a local demo password"
mvn test
mvn spring-boot:run
```

Start the [React client](https://github.com/sharib-code/ledgerdesk-ui) in another terminal. Sign in as **operator** with the password above. Use sample data only.

The API listens on 127.0.0.1 port 8080. H2 stores demo data under data/ by default. To use PostgreSQL, create an empty database and set DB_URL (for example jdbc:postgresql://localhost:5432/ledgerdesk), DB_USER and DB_PASSWORD before startup. The application creates tables on startup.

## Transaction behavior

Spring Security protects the API with a session cookie. Before each POST the UI retrieves a fresh CSRF token from GET /api/token and sets X-CSRF-TOKEN. Login accepts form fields username and password at /api/login.

- POST /api/accounts takes a holder name in a JSON object. GET /api/accounts lists account numbers, holders and balances.
- POST /api/postings accepts CREDIT, DEBIT or TRANSFER. Supply recipient only for transfers.
- GET /api/history returns the most recent activity. POST /api/logout ends the session.

```json
{
  "requestId": "f3716c65-fd79-4261-a1a6-63545c3c4df0",
  "kind": "TRANSFER",
  "accountId": 1,
  "recipient": 2,
  "amount": "40.50"
}
```

Each posting locks the accounts in ascending order. A conditional debit prevents overdrafts. The history insert and balance changes share a transaction, so a failure rolls them back together. Reusing a committed request ID yields HTTP 409. After a timeout, check history before generating another ID.
