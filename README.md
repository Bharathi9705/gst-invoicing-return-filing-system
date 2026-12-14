# GST Invoicing & Return Filing System for SMEs (Spring Boot version)

Backend: **Java 17 + Spring Boot 3 (REST API, JSON)**. Frontend: separate **HTML / CSS / JavaScript** pages that call the API with `fetch()`. Database: **Oracle XE 21c** (tables, triggers, PL/SQL package, views). The business logic (GST calculation, invoice numbering, audit, return generation, GSTIN check digit) stays in Oracle PL/SQL.

Demo business: *ASGBAK Traders* (all data is fictitious).

## Architecture

```
Browser (static HTML/JS, Chart.js)  --fetch-->  Spring Boot REST API  --JDBC-->  Oracle XE
  src/main/resources/static                      controllers + services           tables, triggers,
                                                 JdbcTemplate                     gst_pkg, views
```

## REST API

| Method | Endpoint | Purpose |
|---|---|---|
| GET | `/api/health`, `/api/meta` | DB check, business + states + bank |
| GET | `/api/dashboard?period=YYYY-MM` | KPIs, trends, charts, due dates, top lists |
| GET, POST | `/api/customers` | List, add (GSTIN validated) |
| GET, POST, PUT | `/api/products`, `/api/products/{id}` | List, add, update price/rate |
| GET, POST | `/api/invoices?q=&from=&to=` | Search, create (calls `calc_invoice_tax`) |
| GET | `/api/invoices/{id}` | Invoice detail with amount in words |
| GET, POST | `/api/purchases` | List, add (ITC split by supplier state) |
| GET | `/api/returns?period=` | GSTR-1, invoice-wise, HSN summary, GSTR-3B |
| POST | `/api/returns/gstr3b?period=` | Generate GSTR-3B (calls `generate_gstr3b`) |
| GET | `/api/audit?table=` | Audit log and PL/SQL error log |
| GET | `/api/export/invoices.csv`, `gstr1.csv`, `hsn.csv` | CSV downloads |

Errors are returned as `{"error": "message"}` with an HTTP 4xx/5xx status.

## Project structure

```
gst-springboot/
├── pom.xml
├── sql/                         00_user.sql ... 06_gst_pkg_v2.sql (Oracle objects)
├── setup_db.py, check_module1.py   run SQL scripts / verify the database
└── src/main
    ├── java/com/asgbak/gst
    │   ├── GstApplication.java
    │   ├── common/              Db (JdbcTemplate helper), ApiException, handler, States, Csv, AmountInWords
    │   ├── gstin/               GstinService (check digit, uses gst_pkg.is_valid_gstin)
    │   ├── meta/ dashboard/ party/ invoice/ purchase/ returns/ audit/ export/
    └── resources
        ├── application.properties
        └── static/              index.html, customers.html, products.html, invoice-new.html,
                                 invoices.html, invoice.html, purchases.html, returns.html,
                                 audit.html, css/style.css, js/app.js, js/chart.umd.js
```

## Upgrade log

### Module 1: multi-client foundation (CA firm console)
- New navy enterprise UI shell: grouped navigation (15 modules; the ones not built yet are marked *Soon*)
- Client Management: register/edit/search/filter clients with GSTIN validation and basic activity totals (`/api/clients`)
- GSTIN Management: checker and register of stored GSTINs (`/api/gstin/validate`, `/api/gstin/register`)
- Oracle: `client` table, `client_id` on customer/invoice/purchase/gst_return (existing rows belong to client 1), `gst_pkg` v2 with user-defined exception `e_invalid_gstin`, `gstin_error`, `validate_gstin`, `gst_split`, SQL-callable `gst_split_amount`, client audit trigger
- Scripts: `sql/05_multiclient.sql`, `sql/06_gst_pkg_v2.sql`, optional `sql/90_demo_clients_optional.sql`; verify with `python check_module1.py`
- Existing invoices, purchases, returns and audit features are unchanged and still work on client 1

### Module 2: sign-in, roles and premium UI
- Login page (`login.html`): split-screen layout, show/hide password, remember me, loading state, validation and error messages
- Spring Security: form login against the Oracle table `app_user`, BCrypt hashes, roles ADMIN and ACCOUNTANT, HttpOnly + SameSite=Lax session cookie, 30 minute idle timeout, logout, remember-me
- Server-side rules: `/api/users` and `/api/audit` and `users.html`/`audit.html` are ADMIN only; creating or editing clients is ADMIN only; everything else needs a signed-in user
- First run creates `admin` and `accountant` when `app_user` is empty (passwords from `GST_ADMIN_PASSWORD` / `GST_ACCOUNTANT_PASSWORD`, defaults in `application.properties`; change them after the first sign-in)
- User Management page, change-password dialog, profile menu, notifications (GST due dates and recent activity), global search, collapsible sidebar, toasts, modals, loading skeletons
- Setup: `python setup_db.py --only 07_auth.sql`
- Known limits: CSRF tokens are not used (cookie is SameSite=Lax); password reset is done by an administrator (no email); no account lockout yet

### Module 3: suppliers, ITC reconciliation, filing status, reports, settings
- **Suppliers** (`/api/suppliers`): per-client vendor master; purchase bills create or reuse a supplier from the GSTIN
- **ITC reconciliation** (`/api/itc/*`, view `v_itc_recon`): purchases vs ITC ledger by supplier GSTIN and invoice number. Statuses: MATCHED, MISMATCH_TAXABLE, MISMATCH_TAX, MISMATCH_INVOICE_NO, MISMATCH_GSTIN, MISSING_IN_LEDGER (Oracle `NOT EXISTS`), NOT_IN_BOOKS. Ledger entries are added manually or imported from CSV; nothing is fetched from the GST portal
- **Filing status** (`/api/filing/*`, view `v_filing_status`, procedure `generate_filing_calendar`): GSTR-1 and GSTR-3B per client and month, statuses NOT_STARTED / IN_PROGRESS / PREPARED / FILED plus a derived OVERDUE; overdue-clients and by-client queries. Status is a record kept by the firm; the application does not file on the GST portal
- **Monthly tax liability** (procedures `compute_monthly_liability`, `compute_liability_all`, table `gst_liability`): output tax minus eligible ITC (ITC matched in the ledger; simplified rule)
- **Reports** (`/api/reports/*`): liability, sales, purchases, ITC reconciliation with CSV download and print
- **Settings** (ADMIN only): firm name, GSTR-1/GSTR-3B due days, ITC match tolerance
- **Dashboard**: CA firm overview built from these tables (`/api/ca-overview`)
- Setup: `python setup_db.py --only 08_suppliers_itc.sql` then `--only 09_filing.sql`. Optional fictitious data: `90_demo_clients_optional.sql`, `91_demo_compliance_optional.sql`
- Limits: sales invoicing, the dashboard analytics and the original Returns page still work on the original business (client 1); invoices are not yet created per client. PDF export is print-to-PDF from the browser

## Prerequisites

- Oracle Database XE 21c with the schema already built (`sql/00` to `sql/04`)
- JDK 17 or newer, Maven 3.9+

## Run

```
mvn spring-boot:run
```

Open http://localhost:8081

Settings (environment variables, defaults in `application.properties`): `ORA_URL` (`jdbc:oracle:thin:@//localhost:1521/XEPDB1`), `ORA_USER` (`gstapp`), `ORA_PASSWORD` (`gstapp123`, sample).

Build a jar: `mvn clean package`, then `java -jar target/gst-system-1.0.0.jar`.

## Limitations

- Prepares return summaries; it does not file on the GST portal
- No login/roles, credit notes, e-invoice, e-way bill, stock tracking
- Verify GST rates and due dates on the official GST portal
- Sample GSTINs and bank details are fictitious

## Author

Bharathi A ([@Bharathi9705](https://github.com/Bharathi9705)). Licensed under MIT.
