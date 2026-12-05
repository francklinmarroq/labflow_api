## Purpose

Gives the laboratory's accountant a sales book (*Libro de ventas*): every document issued in a period, one row per document, with its fiscal breakdown and its discounts separated by kind, keeping CAI invoices apart from documents issued without CAI.

## ADDED Requirements

### Requirement: Sales book endpoint

The API SHALL expose `GET /api/v1/reports/sales-book` with required `from` and `to` ISO dates. It SHALL return the documents whose issue date, in the laboratory's time zone, falls within `[from, to]` inclusive. They SHALL be split into a `fiscal` section (invoices with CAI) and a `nonFiscal` section (documents issued without CAI), each with its own `rows` and `totals`. The endpoint SHALL require the `REPORTS_VIEW` authority and SHALL only return documents of the caller's laboratory. A missing date, or `from` after `to`, SHALL be rejected the same way the other report endpoints reject an invalid range.

#### Scenario: Caller with REPORTS_VIEW gets both sections

- **GIVEN** a laboratory that issued two CAI invoices and one document without CAI on 2026-11-10
- **WHEN** a caller with `REPORTS_VIEW` requests `from=2026-11-01&to=2026-11-30`
- **THEN** the response has two rows in `fiscal.rows` and one row in `nonFiscal.rows`

#### Scenario: Caller without REPORTS_VIEW is refused

- **WHEN** a caller without `REPORTS_VIEW` requests the sales book
- **THEN** the request is refused with 403

#### Scenario: Issue date uses the laboratory's zone

- **GIVEN** an invoice issued at 2026-12-01 01:00 UTC by a laboratory in America/Tegucigalpa (2026-11-30 19:00 local)
- **WHEN** the caller requests `from=2026-11-01&to=2026-11-30`
- **THEN** the invoice is included with date 2026-11-30

#### Scenario: Invalid range

- **WHEN** the caller requests `from=2026-11-30&to=2026-11-01`
- **THEN** the request is rejected as an invalid range and no rows are returned

### Requirement: One row per document in correlative order

Each section SHALL contain exactly one row per document, ordered by issue instant and then by document number. Each row SHALL carry: invoice id, issue date, document number, CAI (empty for non-fiscal documents), status, customer RTN as frozen on the document (empty when none), customer name as frozen on the document, gross, *tercera edad* discount, *cuarta edad* discount, other discounts, total discount, exonerated, exempt, taxed 15%, taxed 18%, ISV 15%, ISV 18%, total, and sale condition (CONTADO or CREDITO).

#### Scenario: Invoice with several lines is a single row

- **GIVEN** a CAI invoice with three lines totalling L 900.00
- **WHEN** the sales book covering its date is requested
- **THEN** `fiscal.rows` contains one row for it with `total` 900.00

#### Scenario: Frozen recipient data

- **GIVEN** an invoice issued to "Empresa X" with RTN 08011999123456, whose billing client was renamed afterwards
- **WHEN** the sales book is requested
- **THEN** the row shows "Empresa X" and 08011999123456, as printed on the invoice

### Requirement: Discounts are broken down by kind and reconcile

For every valid (non-annulled) row: `gross` SHALL be the document's list-price subtotal, `total` SHALL be the document's total, and `totalDiscount` SHALL equal `gross − total`. The age discount actually applied on the document SHALL be split into `ageDiscountThird` (*tercera edad*) and `ageDiscountFourth` (*cuarta edad*) according to the age tier of each order the document covers. `otherDiscount` SHALL be `totalDiscount − ageDiscountThird − ageDiscountFourth`, which comprises the line-level reductions (special price from a price list, or a discount from the discount catalog) and the document's other rebate. All amounts SHALL be rounded to cents, and `ageDiscountThird + ageDiscountFourth + otherDiscount` SHALL equal `totalDiscount` exactly.

#### Scenario: Single-tier invoice

- **GIVEN** an invoice with gross 500.00, a *tercera edad* discount applied of 100.00, an other rebate of 20.00 and total 380.00
- **WHEN** the sales book is requested
- **THEN** its row has `ageDiscountThird` 100.00, `ageDiscountFourth` 0.00, `otherDiscount` 20.00 and `totalDiscount` 120.00

#### Scenario: Mixed-tier invoice

- **GIVEN** an invoice covering one order of a *tercera edad* patient whose rule discount is 60.00 and one order of a *cuarta edad* patient whose rule discount is 40.00, with an age discount applied of 100.00
- **WHEN** the sales book is requested
- **THEN** its row has `ageDiscountThird` 60.00 and `ageDiscountFourth` 40.00

#### Scenario: Age discount applied below the rule is split proportionally

- **GIVEN** the mixed-tier invoice above, but the age discount actually applied was 50.00
- **WHEN** the sales book is requested
- **THEN** its row has `ageDiscountThird` 30.00 and `ageDiscountFourth` 20.00

#### Scenario: Special price goes to other discounts

- **GIVEN** an invoice with one line at list price 300.00 charged at a special price of 250.00, no age discount and no other rebate
- **WHEN** the sales book is requested
- **THEN** its row has `gross` 300.00, `otherDiscount` 50.00, `totalDiscount` 50.00 and `total` 250.00

#### Scenario: Removed age discount is not counted as age

- **GIVEN** an invoice whose only order had its age discount removed by hand and replaced by an other rebate of 30.00
- **WHEN** the sales book is requested
- **THEN** its row has `ageDiscountThird` and `ageDiscountFourth` 0.00 and `otherDiscount` 30.00

### Requirement: Fiscal columns as declared by the document

The fiscal columns SHALL follow the same rule the printed invoice uses. While laboratory services are fully exempt from ISV, `exempt` SHALL equal `total`, and `exonerated`, `taxed15`, `taxed18`, `isv15` and `isv18` SHALL be 0.00. The columns SHALL always be present in the response, even when they are zero.

#### Scenario: Exempt invoice

- **GIVEN** a valid invoice with total 380.00
- **WHEN** the sales book is requested
- **THEN** its row has `exempt` 380.00 and every other fiscal column 0.00

### Requirement: Annulled documents keep the correlative complete

An annulled document issued within the range SHALL appear in its section in its correlative position with status `ANULADA` and every amount (gross, discounts, fiscal columns, total) in 0.00. The section totals SHALL add up only the valid rows.

#### Scenario: Annulled invoice in the middle of the range

- **GIVEN** invoices 000-001-01-00000010, -00000011 (annulled, original total 200.00) and -00000012 issued in order within the range
- **WHEN** the sales book is requested
- **THEN** `fiscal.rows` lists the three numbers in that order, the second with status `ANULADA` and every amount 0.00
- **AND** `fiscal.totals.total` equals the sum of the first and third totals

### Requirement: Non-fiscal documents stay out of the fiscal book

Documents issued without CAI SHALL appear only in `nonFiscal`, with the same columns and rules (an empty CAI, annulled ones in zero). They SHALL never be counted in `fiscal.totals`, and CAI invoices SHALL never appear in `nonFiscal`.

#### Scenario: Mixed period

- **GIVEN** a period with CAI invoices totalling 5,000.00 and documents without CAI totalling 800.00
- **WHEN** the sales book is requested
- **THEN** `fiscal.totals.total` is 5,000.00 and `nonFiscal.totals.total` is 800.00

### Requirement: Section totals

Each section's `totals` SHALL hold the sum, over its valid rows, of gross, `ageDiscountThird`, `ageDiscountFourth`, `otherDiscount`, `totalDiscount`, exonerated, exempt, taxed 15%, taxed 18%, ISV 15%, ISV 18% and total. It SHALL also report how many valid and how many annulled documents the section holds.

#### Scenario: Empty period

- **WHEN** the sales book is requested for a range with no documents
- **THEN** both sections have no rows and all their totals and counts are zero

### Requirement: Per-line register carries the same discount breakdown

Each row of `GET /api/v1/reports/sales/detail` SHALL carry `ageDiscountThird`, `ageDiscountFourth` and `otherDiscount`, and its `totals` SHALL carry their sums. The existing `discount` field SHALL remain and SHALL equal their sum. For every valid invoice, the sum of these fields over its lines SHALL equal the corresponding fields of that invoice's row in the sales book. Annulled invoices SHALL keep their lines in zero.

#### Scenario: Register lines reconcile with the book

- **GIVEN** a mixed-tier invoice with two exam lines whose sales book row has `ageDiscountThird` 60.00, `ageDiscountFourth` 40.00 and `otherDiscount` 25.00
- **WHEN** the register covering its date is requested
- **THEN** its two lines' `ageDiscountThird` add up to 60.00, their `ageDiscountFourth` to 40.00 and their `otherDiscount` to 25.00
- **AND** on each line `discount` equals `ageDiscountThird + ageDiscountFourth + otherDiscount`

#### Scenario: Existing register consumers are unaffected

- **WHEN** the register is requested
- **THEN** every field it returned before this change is still present with the same meaning
- **AND** on each line `total` equals `subtotal − discount`, and the invoice's lines still add up to the invoice total
