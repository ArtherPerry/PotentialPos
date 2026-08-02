# Potential POS

Offline-first POS for a single mini mart in Myanmar. One owner, two staff.
No server, no cloud, no internet dependency.

## Stack — do not change
- **Java**, not Kotlin
- **XML views**, not Compose
- minSdk 26, targetSdk 36
- View binding everywhere, never findViewById
- `:core-money` is pure Java with no Android imports — keep it that way

## Money and quantities
- MMK, whole kyat, stored as `long`. Never double, never BigDecimal in storage.
- No decimals in the UI. MMK has no working subunit.
- Quantities are **milli-units** (qty × 1000). 3 items = 3000. Supports
  weighed goods later without a migration.
- All formatting goes through `Kyat` and `Qty`. No manual string formatting
  of money anywhere.
- Cash rounding to 50/100 is a real business rule, stored as its own field.
  Applies to cash only, never digital payments.

## Business rules already decided
- **No customer credit.** Every sale is paid in full at checkout.
- **No pack breaking.** Stock is counted in the selling unit only.
  Receiving 24 sachets means typing 24, not "1 box".
- Sales are **append-only**. Never edit or delete a completed sale.
  Refunds are new records with a note.
- Cashiers cannot add products, edit prices, or touch the catalog.
- A failed print never blocks a sale.

## Roles
- STAFF: sale screen only
- OWNER: sale, inventory, reports

## Design tokens
- Colours come from `values/colors.xml`. No hardcoded hex in layouts except
  `activity_scan.xml` and `activity_qr_display.xml`, which are deliberately
  outside the theme.
- Text styles in `values/type.xml`. All numeric fields use `Text.Numeric*`
  which sets tabular figures so price columns align.
- Burmese needs `lineSpacingExtra` — stacked consonants clip without it.
- Burmese does not sort by Unicode codepoint order. Never `ORDER BY name`
  for human-scannable lists; use an explicit sort_order.

## Known debt — the current task
- No inset handling; app targets SDK 36 so edge-to-edge is enforced
- Six deprecated `setStatusBarColor` calls to remove
- 11 hardcoded dp heights, no dimens.xml
- 52 hardcoded strings, strings.xml has one entry
- Nested LinearLayout instead of ConstraintLayout
- No layout-sw600dp; tablet unsupported
- `UserStore` uses plaintext passwords — prototype scaffolding, delete
  when Room lands
- QrSetupActivity and QrDisplayActivity missing from the manifest (crash)