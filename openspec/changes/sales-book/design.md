## Context

See proposal.md (Why). Relevant current state:

- `Invoice` freezes `subtotal` (gross at list price), `discountAmount` (the age discount **actually applied**), `otherDiscountAmount` (nullable on older invoices, meaning 0), `total`, `discountKind` (null when the orders mix tiers), `fiscal`, `cai`, `customerName`, `customerRtn` and `saleCondition`. The special price lives only on the lines (`listPrice` vs `price` × `quantity`).
- `InvoiceOrder` freezes per order `ageDiscountKind`, `agePercent` and `ageDiscountAmount`. The amount is **what the rule gives**, not what was applied: when the cashier rebates less than the rule, only `Invoice.discountAmount` reflects reality. When the discount was removed by hand, `ageDiscountRemoved` is true and the percent and amount are zero (the kind stays as a record).
- `GET /reports/sales/detail` (`AnalyticsReportServiceImp.getSalesDetail`) already loads invoices, lines, orders and order units through four projection queries restricted to `fiscal = true`, and splits each invoice's discount across its lines with the pure `SalesRegisterAllocator` (special + age by rule weights + other rebate pro rata, with a cent-rounding safety net toward the largest line).
- `GET /reports/purchase-book` (`PurchaseReportController`) is the purchase-side book this change mirrors in shape.

## Goals / Non-Goals

**Goals:**
- A single, read-only endpoint that returns the whole book for a range, so the screen and the Excel export are built from one response.
- The book and the per-line register produce the same numbers per invoice, because both come from one allocation routine.

**Non-Goals:**
- Storing a fiscal breakdown on the invoice (exempt, taxed) or a per-line discount split. Everything stays derived.
- Pagination. A month of a single laboratory is a few thousand rows at most, the same assumption the register already makes.
- Capturing the senior citizen's identity or card number for the discount's tax support (see Open Questions).
- Changing the summary sales report (`GET /reports/sales`).

## Decisions

### D1. One endpoint, two sections

`GET /api/v1/reports/sales-book` returns `SalesBookDTO { from, to, fiscal: Section, nonFiscal: Section }` with `Section { rows, totals }`, and `totals` carrying the summed amounts plus `validCount` and `annulledCount`. It lives on `AnalyticsReportController` next to `/sales` and `/sales/detail`, behind `REPORTS_VIEW` (the same people who already export the register). The accountant needs both lists for the same period, and returning them together keeps their date range and timezone handling identical.

*Alternative considered*: a `fiscal=true|false` query parameter. Rejected because the frontend always needs both lists for one export, and it would make two round trips for one screen.

*Alternative considered*: putting it on `PurchaseReportController` (as a "books" controller). Rejected because purchase permissions (`PURCHASES_VIEW`) are not the right gate for sales.

### D2. Splitting the applied age discount into tiers

For each invoice: take the rule weight per tier = Σ `InvoiceOrder.ageDiscountAmount` grouped by `ageDiscountKind`, over orders not removed by hand. Then distribute `Invoice.discountAmount` (the applied amount) across the tiers in proportion to those weights. Round to cents and give the remainder to the heavier tier, the same rule `SalesRegisterAllocator.distribute` uses. This mirrors how the register already scales rule amounts to the applied amount.

Fallbacks, in order, when the weights are all zero but the applied amount is not (old or inconsistent data):
1. If `Invoice.discountKind` is THIRD_AGE or FOURTH_AGE, the whole amount goes to that tier.
2. Otherwise it goes to *tercera edad*. This is the common tier, and keeping it in an age column is closer to the truth than calling it "other". A test pins this case, and it is logged at debug level.

*Alternative considered*: using `InvoiceOrder.ageDiscountAmount` directly. Rejected because it is the rule amount and would not add up to the invoice when the cashier rebated less.

### D3. "Other discounts" is the residual

`otherDiscount = (subtotal − total) − ageThird − ageFourth`. This includes the line-level reductions (special price from a price list, or a discount-catalog discount: both lower the line's charged price) and `otherDiscountAmount`, and it guarantees the row adds up exactly even on old invoices whose stored components do not add up perfectly. The user decided the special price belongs in "other discounts". On the printed invoice, the "Otros descuentos" line shows only `otherDiscountAmount`, while the special price appears in the line "Descuento" column. The book's column is therefore larger than that printed line whenever there was a special price. Both reports state the same `totalDiscount`. Because D4 computes the components separately, splitting this column later is cheap.

### D4. One allocation routine for book and register

Extend `SalesRegisterAllocator`:
- `OrderUnits` gains the order's `AgeDiscountKind` (and `removed`, so removed orders weigh zero).
- A new pure static `splitAgeByTier(orders, applied, fallbackKind)` implements D2 at invoice level.
- `allocate` first calls `splitAgeByTier`, then distributes each tier's amount across lines using only the rule weights of that tier's orders. If a tier has no line weights, it falls back to lines pro rata to charged, as today. `Allocation` grows `ageThird`, `ageFourth` and `other` (special + other rebate), with `discount` kept as their sum.
- The existing safety-net gap (stored total vs. line sum) is added to `other` on the line with the largest charge, so age columns never absorb data inconsistencies.

The book computes its row from the same `splitAgeByTier` plus D3. It needs no line distribution, but uses the same tier split, so line sums equal book rows by construction. A test asserts that equality over a fixture with mixed tiers, special prices, a partial age rebate and an old invoice with a null `otherDiscountAmount`.

*Alternative considered*: computing the book by summing the register lines. Rejected because it would load every line just to add it back up, and would tie the book to the line-allocation fallbacks.

### D5. Queries

- Add `bookInvoiceRows(from, to)` to `InvoiceRepository`: `[id, issuedAt, invoiceNumber, status, customerName, customerRtn, cai, fiscal, saleCondition, subtotal, discountAmount, otherDiscountAmount, total, discountKind]`, **without** the `fiscal = true` filter, ordered by `issuedAt, invoiceNumber`. It is a projection, as the existing comment requires (loading `Invoice` drags EAGER to-ones).
- Add `bookOrderRows(from, to)` to `InvoiceOrderRepository`: `[invoiceId, ageDiscountKind, ageDiscountAmount, ageDiscountRemoved]`, without the fiscal filter.
- Extend `registerOrderRows` with `ageDiscountKind` and `ageDiscountRemoved`, so the register can split by tier. It keeps `fiscal = true`.
- `subtotal` null on very old invoices is read as `total` (zero discount), matching how the printed invoice computes "Descuentos y rebajas".
- `registerInvoiceRows` also returns `discountKind`, which is the D2 fallback, so the register splits a weightless age discount exactly as the book does.
- In the register, a line without `listPrice` (lines older than price lists) uses its `price` as list price, as `InvoiceItem.listPriceOrPrice()` does. Before this change it was read as 0, which gave such lines a zero subtotal and a negative discount.

### D6. Fiscal columns

Same rule as the register today: `exempt = total`, and `exonerated`, `taxed15`, `taxed18`, `isv15` and `isv18` are 0. Extract the rule into one private helper used by both reports, so that when taxed services appear it changes in one place.

### D7. Annulled and dates

Annulled rows carry status `ANULADA`, keep number, date, CAI, RTN and name, and have every amount in zero. They are excluded from the amount totals and counted in `annulledCount`. Dates use the existing `startInstant`/`endInstant`/`requireRange` helpers (laboratory zone), and `issueDate` is derived the same way as in the register.

## Risks / Trade-offs

- [Rounding differs from the current register by a cent on some lines] → The per-tier distribution can move a cent between lines compared to today. Per-invoice totals and `total = subtotal − discount` per line are preserved, and the spec only promises those. Existing `SalesRegisterAllocatorTest` cases are updated wherever they pinned single-line cents.
- [Fallback D2.2 mislabels a *cuarta edad* discount on inconsistent old data] → It only applies when no order carries a rule weight and the invoice has no `discountKind`. A test documents the case. The total discount is unaffected.
- [Accountant expects "Otros descuentos" to match the printed line] → The difference is explained in D3, and the frontend shows a short note under the table.
- [Native image serializes the new DTO as `{}`] → `SalesBookDTO` and its nested classes live under `payload/`, and a test hits the endpoint and asserts the field names.

## Migration Plan

Additive only: a new endpoint and new fields on an existing response, with no schema change. Deploy the API before the frontend. Rollback is a redeploy of the previous image, and no data is touched.

## Open Questions

- Does the accountant need the senior citizen's identity or card number per invoice to support the discount for tax purposes? If so, it is a separate change: the data is not captured today.
- Is the accountant fine with a single "Otros descuentos" column, or will they ask to see the special price apart? D4 already computes both, so splitting it only adds a column.
