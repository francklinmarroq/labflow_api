## 1. Allocation by tier

- [x] 1.1 In `SalesRegisterAllocator`, add `AgeDiscountKind kind` and `boolean removed` to `OrderUnits` and add the pure static `splitAgeByTier(orders, applied, fallbackKind)` per design D2: proportional to rule weights, rounded to cents, remainder to the heavier tier, fallback to `discountKind` and then to THIRD_AGE. Spanish Javadoc. Verify with new cases in `SalesRegisterAllocatorTest`: single tier, mixed 60/40, applied below the rule (50 → 30/20), removed order weighs zero, zero weights with and without `discountKind`, and the cent remainder.
- [x] 1.2 Extend `allocate` and `Allocation` with `ageThird`, `ageFourth` and `other` (special + other rebate), keeping `discount` = their sum, distributing each tier only over its orders' line weights, and sending the safety-net gap to `other` (design D4). Verify that `SalesRegisterAllocatorTest` passes: update the cases that pinned single-line cents, and add assertions that per line `discount == ageThird + ageFourth + other` and that the line totals still add up to the invoice total.

## 2. Queries

- [x] 2.1 Add `bookInvoiceRows(from, to)` to `InvoiceRepository` and `bookOrderRows(from, to)` to `InvoiceOrderRepository` as projections without the fiscal filter (design D5), with Spanish Javadoc listing the columns. Extend `registerOrderRows` with `ageDiscountKind` and `ageDiscountRemoved`, keeping `fiscal = true`. Verify that the application starts (`mvn -B --settings .mvn/settings.xml test -Dtest=NativeImageLazyAssociationTest` stays green) and that the JPQL validates at boot.

## 3. Sales book service and endpoint

- [x] 3.1 Create `SalesBookDTO` under `payload/` with `from`, `to`, `fiscal` and `nonFiscal` (`Section { rows, totals }`). `Row` carries `invoiceId`, `issuedAt`, `issueDate`, `invoiceNumber`, `cai`, `status`, `customerRtn`, `customerName`, `gross`, `ageDiscountThird`, `ageDiscountFourth`, `otherDiscount`, `totalDiscount`, `exonerated`, `exempt`, `taxed15`, `taxed18`, `isv15`, `isv18`, `total` and `saleCondition`. `Totals` carries the same amounts plus `validCount` and `annulledCount`. Spanish Javadoc. Verify that it compiles and that the endpoint test in 3.3 asserts these exact JSON field names.
- [x] 3.2 Implement `getSalesBook(from, to)` in `AnalyticsReportService`/`AnalyticsReportServiceImp`: route rows to the fiscal or nonFiscal section by `fiscal`, compute the tier split with `splitAgeByTier`, compute `otherDiscount` as the residual (D3), set annulled rows to zero (D7), fill the fiscal columns through one helper shared with the register (D6), and read a null `subtotal`/`otherDiscountAmount` safely (D5). Verify with the service tests in 5.1.
- [x] 3.3 Expose `GET /reports/sales-book` on `AnalyticsReportController` with `@PreAuthorize("hasAuthority('REPORTS_VIEW')")` and required ISO `from`/`to` parameters. The controller only orchestrates. Verify with a permissions test modelled on `SalesRegisterPermissionsTest`: 200 with `REPORTS_VIEW`, 403 without it, and the invalid range rejected.

## 4. Register discount breakdown

- [x] 4.1 Add `ageDiscountThird`, `ageDiscountFourth` and `otherDiscount` to `SalesRegisterDTO.Row` and `Totals` (additive, `discount` unchanged in meaning), fill them in `getSalesDetail` from the extended `Allocation` (zero for annulled invoices), and pass the order kind and `removed` into `OrderUnits`. Verify with a test that the register response keeps every previous field and that `discount` equals the sum of the three new fields on every row and in the totals.

## 5. Behaviour tests

- [x] 5.1 Add service-level tests for the sales book covering each spec scenario: single-tier, mixed-tier, partial age rebate, special price in other discounts, removed age discount, exempt fiscal columns, annulled invoice in the middle of the correlative (zeros and totals), non-fiscal documents only in `nonFiscal`, the laboratory-zone date boundary, frozen RTN and name, and the empty period. Verify with `mvn -B --settings .mvn/settings.xml test -Dtest=SalesBook*`.
- [x] 5.2 Add a reconciliation test: over a fixture with mixed tiers, special prices, a partial age rebate and an old invoice with null `otherDiscountAmount`, for every valid invoice the sum of the register lines' `ageDiscountThird`, `ageDiscountFourth` and `otherDiscount` equals the book row's fields. Verify with `mvn -B --settings .mvn/settings.xml test -Dtest=SalesBookReconciliationTest`.
- [x] 5.3 Run the whole suite and verify it is green: `mvn -B --settings .mvn/settings.xml test`. Result: 421/422 pass. The only failure is `LabflowapiApplicationTests.contextLoads`, which needs `DB_URL` (a real database) and is unrelated to this change. `PostgresQueryCompatibilityTest` was also run against a real PostgreSQL 16: 20/20 pass.
