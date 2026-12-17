# Ledgerdesk · INR banking simulator

A Java 21 and Spring Boot application for a single local operator. Open zero-balance accounts, credit or debit funds and move money between accounts. The React console displays the latest 100 postings across accounts.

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
