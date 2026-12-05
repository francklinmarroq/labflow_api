## Why

The only invoice-level export today is the sales report (`GET /reports/sales` plus the per-line register `GET /reports/sales/detail`). It is built for management, not for the laboratory's accountant: it has one row per invoice *line*, a single `discount` column that mixes the special price, the age discount and the other rebates, no customer RTN and no CAI. The documents issued without CAI are left out of the register entirely, and only appear as a count and an amount in the summary, so nobody gets an itemized list of them. The accountant needs a **Libro de ventas**: one row per document in correlative order with the fiscal breakdown, and with the senior-citizen discounts (*tercera edad*, *cuarta edad*) separated from the rest, because those have their own tax treatment. The data is already frozen on each invoice and its orders; it is only being added together.

## What Changes

- **New endpoint `GET /api/v1/reports/sales-book?from&to`**, the sales-side counterpart of `GET /reports/purchase-book`. It returns two sections over the same date range (issue date in the laboratory's zone):
  - **Fiscal book**: the CAI invoices, one row per invoice in correlative order: date, number, CAI, status, customer RTN, customer name, gross (list-price subtotal), *tercera edad* discount, *cuarta edad* discount, other discounts, total discount, exonerated, exempt, taxed 15%, taxed 18%, ISV 15%, ISV 18%, total and sale condition (contado/crédito). Annulled invoices are listed with their amounts in zero so the correlative has no gaps. The totals count only the invoices that are still valid.
  - **Non-fiscal documents**: the same columns for documents issued without CAI, kept out of the fiscal book and its totals.
- **"Other discounts" = special price (price list) + the document's other rebate.** The age discount is split between *tercera* and *cuarta edad* from the orders of the invoice, so a mixed-tier invoice still lands in the right columns. For every row, gross − (tercera + cuarta + other) = total.
- **The per-line register (`GET /reports/sales/detail`) also breaks the discount down.** Each row gains `ageDiscountThird`, `ageDiscountFourth` and `otherDiscount` (and the same in its totals). `discount` stays as their sum, so existing consumers keep working. Added up per invoice, a line's columns equal that invoice's row in the book.
- No schema change and no change to how invoices are issued, printed or posted to accounting.

## Capabilities

### New Capabilities

- `sales-book`: the accountant-facing sales book (fiscal and non-fiscal sections, discount breakdown by kind, fiscal columns, correlative completeness), and the discount breakdown that the per-line sales register carries so both reports reconcile.

### Modified Capabilities

None. The sales report and register have no spec yet. The register's new discount columns are specified as part of `sales-book`.

## Impact

- **Code**: new `SalesBookDTO` (under `payload/`, so the native image registers it for Jackson), a `getSalesBook` method on `AnalyticsReportService`/`AnalyticsReportServiceImp`, a new endpoint on `AnalyticsReportController`, extended projection queries on `InvoiceRepository`/`InvoiceOrderRepository` (RTN, CAI, fiscal flag, sale condition, the age tier per order), and `SalesRegisterAllocator` extended to return the discount split by kind. `SalesRegisterDTO` gains three fields per row and in its totals (additive).
- **API**: one new read-only endpoint behind `REPORTS_VIEW`, plus additive fields on `/reports/sales/detail`.
- **Consumers**: `labflow_frontend` change `sales-book` (new Libro de ventas page and Excel export; split discount columns in the register sheet).
- **Data**: none. Everything is derived from data already frozen on `invoices`, `invoice_items` and `invoice_orders`.
