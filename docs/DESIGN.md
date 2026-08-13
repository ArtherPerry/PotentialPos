# Mini Mart POS — Design Document

**Status:** Draft v0.3 — for review
**Target:** Single-store mini mart, Myanmar
**Platform:** Android (Java), phone + tablet
**License intent:** Open source

---

## 1. Product summary

An offline-first point-of-sale application for a single mini mart. It runs entirely on
one Android device with no server and no internet dependency. It handles selling,
inventory tracking, staff accountability, and reporting.

### Design constraints (fixed)

| Constraint | Value |
|---|---|
| Currency | MMK, whole kyat only, no subunit |
| Language | Burmese (Unicode) + English, user-switchable |
| Connectivity | Fully offline. Internet is never required for any operation. |
| Backend | None. The device is the system of record. |
| Payments | Cash and KPay/MMQR (static merchant QR, manually confirmed) |
| Credit / tab | **Not supported.** All sales are paid in full at checkout. |
| Inventory | Full tracking, from goods receipt through to sale |
| Catalog size | Design for 800–2,500 SKUs |
| Devices | Phone and tablet, both first-class |

### Non-goals

Explicitly out of scope, to keep the product coherent:

- Multi-store, cloud sync, or a web dashboard
- Customer credit ledgers, accounts receivable, layaway
- Loyalty points, membership, CRM
- Integrated card payment or EMV
- Accounting export to a specific package (generic CSV only)
- E-invoicing / fiscal device certification

---

## 2. Technical stack

| Layer | Choice | Note |
|---|---|---|
| Language | Java 17 | Per project preference |
| Min SDK | 26 (Android 8.0) | `java.time` (business-date logic is everywhere in this app) is natively available from API 26 without core library desugaring |
| Target SDK | Latest stable | |
| UI | XML views + Material Components | Compose is Kotlin-only |
| Architecture | MVVM — Activity/Fragment → ViewModel → Repository → DAO | |
| Async | `ExecutorService` + `LiveData` | Avoids RxJava dependency; adequate for this app |
| Database | Room over SQLCipher | Encrypted at rest |
| Background work | WorkManager | Nightly backup only |
| Barcode (camera) | ML Kit Barcode Scanning, on-device model | |
| Barcode (hardware) | Keyboard-wedge input capture + optional vendor SDK | |
| Printing | ESC/POS over Bluetooth SPP / USB / TCP | Unicode-capable printer, native text mode |
| Testing | JUnit + Robolectric; Espresso for the sale flow only | |

### Module layout

```
:app            UI, navigation, DI wiring
:core-data      Room entities, DAOs, repositories, migrations
:core-money     Kyat arithmetic, rounding, formatting  (pure Java, no Android)
:core-printing  ESC/POS command building, receipt layout, printer transports
:core-security  Keystore, key derivation, PIN hashing, backup encryption
:feature-sale   Sale screen, cart, tender, receipt
:feature-catalog
:feature-stock
:feature-reports
:feature-admin  Users, roles, settings, backup
```

`:core-money` being pure Java with no Android dependencies matters — it makes the
rounding and totalling logic fast to unit-test, and that is where money bugs live.

---

## 3. Data model

### 3.1 Conventions

These apply to every table.

**Money** — `long`, whole kyat. Never `double`, never `float`, never `BigDecimal`
in storage. MMK has no functioning subunit so no scaling is needed for prices.

**Cost** — `long`, in **milli-kyat** (kyat × 1000). Moving-average cost produces
fractional values, and truncating them causes drift across thousands of movements.
Only cost uses this scaling; sale prices do not.

**Quantity** — `long`, in **milli-units** (quantity × 1000). So 3 items = `3000`,
and 0.75 kg = `750`. Almost everything sold is a whole unit today, but weighed
goods are planned for a later phase and this avoids a painful schema migration
across every stock and sale table. All UI formats this back to a plain number.

**Timestamps** — `long`, epoch milliseconds, UTC.

**Business date** — `int`, `yyyyMMdd`. Stored alongside the timestamp on
transactional rows. A shift that opens at 08:00 and closes at 23:30 stays on one
business date; a shift that crosses midnight would otherwise split reports in
half. Reporting queries always use `business_date`, never the timestamp.

**Identity** — every table has an autoincrement `id` for local joins, and every
*transactional* table also carries a `uid` (`TEXT`, UUIDv4). The `uid` exists so
that exports, backups, and any future second-register merge can identify rows
without collisions. It costs almost nothing now and cannot be retrofitted.

**Deletion** — reference data (products, categories, suppliers, users) is never
hard-deleted, only `archived`. Historical sales must keep resolving to a product
name. Transactional data is never deleted or mutated at all; corrections are new
rows. See §3.6.

---

### 3.2 Catalog

#### `category`
| Column | Type | Notes |
|---|---|---|
| id | INTEGER PK | |
| name | TEXT | |
| sort_order | INTEGER | Manual ordering — see note on Burmese collation below |
| colour | INTEGER | ARGB, for quick-key tiles |
| archived | INTEGER | 0/1 |

#### `product`
| Column | Type | Notes |
|---|---|---|
| id | INTEGER PK | |
| uid | TEXT | |
| name | TEXT | Primary display name, Burmese or English as entered |
| name_alt | TEXT NULL | Secondary name — lets a shop store both scripts |
| search_key | TEXT | Lowercased, whitespace-stripped concatenation of name + name_alt + sku, for `LIKE` search |
| sort_order | INTEGER | See collation note |
| category_id | INTEGER FK | |
| sku | TEXT NULL | Internal code for non-barcoded goods |
| barcode | TEXT NULL | Unique when present. Single column — see below. |
| unit_label | TEXT | Display only: "ခု", "kg", "bottle" |
| price | INTEGER | Whole kyat |
| avg_cost_milli | INTEGER | Moving average cost × 1000 |
| track_stock | INTEGER | 0/1 — allows services or untracked sundries |
| tracks_expiry | INTEGER | 0/1. **Defaults on.** Off for soap, matches, buckets. |
| stock_qty_milli | INTEGER | **Denormalised cache.** See §3.4 |
| reorder_level_milli | INTEGER | Low-stock alert threshold, 0 = disabled |
| tax_group_id | INTEGER NULL | See §3.7 |
| image_path | TEXT NULL | Local file, for quick-key tiles |
| archived | INTEGER | |
| created_at, updated_at | INTEGER | |

Index on `category_id`, `archived`, `search_key`, `sort_order`.

> **Burmese collation.** `ORDER BY name` gives Unicode codepoint order, which is
> not Burmese alphabetical order, and Android's `Collator` support for the `my`
> locale is unreliable across versions. Every list that a human scans by eye uses
> `sort_order` (an integer the owner controls by drag-and-drop), not `name`.
> Substring search via `LIKE '%x%'` on `search_key` works correctly on Unicode
> Burmese and is what the search box uses. **Verify this on the actual target
> device before building any alphabetical list screen.**

> **One barcode per product — decided.** An earlier draft proposed a separate
> `product_barcode` table so a single can and a 24-pack could scan differently.
> That exists to support pack breaking, which this shop does not do (see
> "Receiving units" below), so `product.barcode` is a single nullable column
> with a unique index. It is the hot lookup path at checkout and is held in an
> in-memory `HashMap` at runtime.

> **Receiving units — decided.** Goods are counted in the **selling unit only**.
> A box of 24 sachets is received by typing `24`, not `1 box`. There is no pack
> size, no unit conversion, and no carton/single relationship anywhere in the
> schema. Cost is entered per selling unit, so a 7,200 box of 24 is entered as
> a unit cost of 300.

#### `quick_key`
The tile grid on the sale screen. Essential here, because a large share of a
Myanmar mini mart's stock — loose rice, decanted oil, local snacks — has no
barcode, and typing Burmese product names at checkout speed is not viable.

| Column | Type | Notes |
|---|---|---|
| id | INTEGER PK | |
| page | INTEGER | Tabs of tiles |
| position | INTEGER | Slot within the page |
| product_id | INTEGER FK NULL | |
| label_override | TEXT NULL | |
| colour | INTEGER NULL | |

---

### 3.3 Sales

#### `sale`
| Column | Type | Notes |
|---|---|---|
| id | INTEGER PK | |
| uid | TEXT | |
| receipt_no | TEXT UNIQUE | `yyyyMMdd-NNN`, sequence resets daily. See below. |
| status | TEXT | `COMPLETED`, `VOIDED`, `RETURN`, `VOID_OF` — **not what's implemented, see note below** |
| voids_sale_id | INTEGER NULL FK | Set on a reversal row — **implemented as `refunds_sale_id`, see note below** |
| shift_id | INTEGER FK | |
| user_id | INTEGER FK | Cashier |
| completed_at | INTEGER | |
| business_date | INTEGER | |
| subtotal | INTEGER | Sum of line totals before sale-level discount |
| discount_amount | INTEGER | Sale-level discount |
| tax_amount | INTEGER | 0 if tax disabled |
| rounding_adjustment | INTEGER | Signed. See §3.5 |
| total | INTEGER | What the customer pays |
| note | TEXT NULL | |

> **Receipt numbering — decided.** Format is `yyyyMMdd-NNN`, e.g.
> `20260803-047` for the 47th sale on 3 August. The date is readable on the
> receipt, and a customer returning goods hands you the date for free.
>
> The sequence resets each business date, so it is gapless **within a day**
> rather than continuous across the year. The combination stays unique. Note
> the consequence: deleted receipts are detectable within a day but the yearly
> total is not a running count.
>
> The next number must be derived inside the same transaction that inserts the
> sale — `MAX(sequence) WHERE business_date = ?`. A counter held anywhere else
> drifts from reality after a crash or a restore.

> **Current code does not match this table — recorded here, not silently
> contradicted.** The shipped `SaleEntity` has three statuses —
> `COMPLETED`, `REFUNDED` (the original, once reversed), and `REFUND_OF`
> (the reversal row) — not `VOIDED`, `RETURN`, or `VOID_OF`. The
> reversal-row column is `refunds_sale_id`, not `voids_sale_id`. §3.6's two
> separate cases — a same-day void of a just-completed sale, and a later
> customer return — collapse into a single `refund()` operation: it always
> reverses every line of the original sale (no partial-line selection,
> despite §4.2 listing "choose lines and quantities" for Return), requires
> a non-empty note, and is callable by any logged-in user — nothing gates
> it to manager/owner as §3.6 describes, and nothing writes to
> `audit_log`, which has no table or entity yet. §3.6 and the "Refunds" row
> in §9 describe the intended design; this is what actually ships today.

#### `sale_line`
| Column | Type | Notes |
|---|---|---|
| id | INTEGER PK | |
| sale_id | INTEGER FK | |
| line_no | INTEGER | |
| product_id | INTEGER FK | |
| product_name_snapshot | TEXT | Name **as printed**. Products get renamed; receipts must not change retroactively. |
| qty_milli | INTEGER | |
| unit_price | INTEGER | Copied at time of sale |
| unit_cost_milli | INTEGER | Copied at time of sale, for margin reporting |
| discount_amount | INTEGER | Line-level |
| tax_amount | INTEGER | |
| line_total | INTEGER | |

Copying name, price and cost onto the line is deliberate. A report on last month
must reflect last month's prices, not today's.

#### `sale_tender`
A sale has **many** tender rows, not one tender type.

| Column | Type | Notes |
|---|---|---|
| id | INTEGER PK | |
| sale_id | INTEGER FK | |
| method | TEXT | `CASH`, `KPAY`, `MMQR`, `OTHER_DIGITAL` |
| amount | INTEGER | |
| tendered_amount | INTEGER NULL | Cash handed over, for change calculation |
| change_amount | INTEGER NULL | |
| reference | TEXT NULL | Transaction ref the cashier reads off the KPay notification |
| confirmed_by_user_id | INTEGER NULL | Who tapped "paid" on a digital tender |

> **Why many-to-one when there is no credit.** A customer paying part cash, part
> KPay for one basket is plausible. v1's UI will offer a single tender per sale,
> but the schema already permits splitting, so adding it later is a UI change
> only, with no migration and no report rewrites.

Digital tenders are confirmed manually against a static merchant QR. `reference`
and `confirmed_by_user_id` exist so that end-of-day KPay totals can be checked
against KBZ's own notification history, and so an unconfirmed or mistaken tap is
attributable to a person.

---

### 3.4 Stock

**`stock_movement` is the single source of truth for inventory.** It is
append-only. `product.stock_qty_milli` is a cache maintained in the same
transaction as the movement insert, because the sale screen cannot afford to sum
a movement history on every tile render.

A `RecalculateStockUseCase` re-derives every product's cached quantity from the
movement ledger. Run it after restore, expose it in admin as "Recheck stock", and
assert it in tests. If cache and ledger ever disagree, the ledger wins.

#### `stock_movement`
| Column | Type | Notes |
|---|---|---|
| id | INTEGER PK | |
| uid | TEXT | |
| product_id | INTEGER FK | |
| type | TEXT | See list below |
| qty_milli | INTEGER | **Signed.** Negative reduces stock. |
| unit_cost_milli | INTEGER NULL | Set on inbound movements |
| balance_after_milli | INTEGER | Running balance snapshot — makes audit trivial |
| ref_table | TEXT NULL | `sale`, `purchase`, `stock_count`, `stock_adjustment` |
| ref_id | INTEGER NULL | |
| user_id | INTEGER FK | |
| created_at | INTEGER | |
| business_date | INTEGER | |
| note | TEXT NULL | |

Movement types: `OPENING`, `PURCHASE`, `PURCHASE_RETURN`, `SALE`, `SALE_VOID`,
`SALE_RETURN`, `COUNT_CORRECTION`, `SPOILAGE`, `DAMAGE`, `STAFF_USE`, `THEFT`,
`ADJUSTMENT_IN`, `ADJUSTMENT_OUT`.

The reason codes are not decoration. "Where did 40,000 kyat of stock go" is
answerable only if losses are categorised at the moment they are recorded.

#### Costing method: moving weighted average

On an inbound movement:

```
new_total_value = (old_qty × old_avg_cost) + (in_qty × in_unit_cost)
new_qty         = old_qty + in_qty
new_avg_cost    = new_total_value / new_qty        // in milli-kyat
```

Outbound movements consume at the current average and do not change it. FIFO and
batch/expiry tracking are deliberately excluded — they require lot tracking on
every movement and a mini mart rarely needs the precision.

Negative stock is **permitted** (it happens whenever receiving paperwork lags a
sale) but is flagged in the low-stock report as a data-quality problem.

#### `stock_batch`
Expiry tracking. Each delivery of a product with `tracks_expiry = 1` creates a
batch. Stock for that product is the sum of its batches' remaining quantities.

| Column | Type | Notes |
|---|---|---|
| id | INTEGER PK | |
| uid | TEXT | |
| product_id | INTEGER FK | |
| expiry_date | INTEGER | `yyyyMMdd` |
| qty_received_milli | INTEGER | |
| qty_remaining_milli | INTEGER | |
| unit_cost_milli | INTEGER | |
| received_at | INTEGER | |
| business_date | INTEGER | |
| purchase_id | INTEGER NULL FK | The delivery it arrived on |

Index on `product_id`, `expiry_date`.

**A barcode does not contain an expiry date.** A standard EAN-13 identifies the
product only — the same number is on every carton of that brand and size. This
is why the date is captured at **goods receiving**, typed once, and never at the
till. Supermarkets work the same way; the only difference is that case-level
GS1-128 codes let them scan the date instead of typing it. Suppliers here
deliver informally with no such labelling, so typing is the only option.

**FEFO deduction.** A sale draws from the batch expiring soonest, automatically.
The cashier never chooses. A single line may span two batches when the first
does not cover the quantity, so `sale_line` carries a nullable `batch_id` and
one cart line can produce more than one stock movement.

**Accuracy caveat, worth stating plainly.** The cashier physically hands over
whatever is at the front of the shelf, not necessarily the soonest-expiring
unit. FEFO is therefore a model of what *should* happen, not a record of what
did. Batch quantities drift from reality over time and a stock count corrects
them. The same is true in any supermarket.

**Purpose is decision support, not compliance.** The point is for the owner to
see stock at risk early enough to discount it. So the expiry report ranks by
**value at risk**, not by date alone — 40,000 kyat of facial cleanser expiring
in 30 days matters more than 800 kyat of noodles expiring in 3, and a
date-sorted list would bury it. The report shows product, units, days
remaining, cost value and retail value. **The app reports; it does not suggest
a discount.**

#### `supplier`
`id, uid, name, phone, address, note, archived`

#### `purchase` / `purchase_line`
Goods receiving.

`purchase`: `id, uid, supplier_id, reference_no, received_at, business_date,
user_id, subtotal, discount_amount, total, status (DRAFT|POSTED), note`

`purchase_line`: `id, purchase_id, product_id, qty_milli, unit_cost_milli,
line_total`

Posting a purchase writes `PURCHASE` movements and updates average cost. A
`DRAFT` writes nothing — this lets the owner enter a delivery over several
interruptions without corrupting stock halfway through.

#### `stock_count` / `stock_count_line`
Physical stocktake.

`stock_count`: `id, uid, started_at, completed_at, business_date, user_id,
status (OPEN|POSTED|ABANDONED), scope (ALL|CATEGORY), category_id, note`

`stock_count_line`: `id, stock_count_id, product_id, system_qty_milli
(snapshotted at start), counted_qty_milli, variance_milli, counted_at`

Posting writes one `COUNT_CORRECTION` movement per non-zero variance. The count
must snapshot `system_qty_milli` at *start*, not at post, or sales made during
the count get double-counted as shrinkage.

#### `stock_adjustment`
Standalone write-offs: `id, uid, product_id, type, qty_milli, reason_code,
note, user_id, created_at, business_date`

---

### 3.5 Cash rounding

Small denominations are scarce in practice, so shops round the payable total.
This must be modelled explicitly, not hidden inside the total, or the drawer will
never reconcile.

Settings: `rounding_mode` (`NONE` | `NEAREST_50` | `NEAREST_100` | `UP_50` |
`UP_100`) and `rounding_applies_to` (`CASH_ONLY` | `ALL_TENDERS`).

`CASH_ONLY` is the sensible default — a digital payment can be any exact amount,
so rounding it away loses money for no reason.

```
rounded_total       = applyRounding(subtotal - discount + tax)
rounding_adjustment = rounded_total - (subtotal - discount + tax)
total               = rounded_total
```

`rounding_adjustment` is stored, reported daily, and printed on the receipt as
its own line. It belongs in `:core-money` with exhaustive unit tests covering
every mode against boundary values (`…25`, `…50`, `…75`, `…00`) and negative
totals from returns.

---

### 3.6 Corrections — the append-only rule

A completed sale is **never** edited or deleted. This is the core anti-fraud
property of the system and it is worth defending strictly.

| Situation | Handling |
|---|---|
| Mistake before payment | Cart is in memory; remove the line, nothing persisted |
| Whole sale wrong, just completed | New `sale` row, `status = VOID_OF`, negated lines, `voids_sale_id` set. Original flips to `VOIDED`. |
| Customer returns goods later | New `sale` row, `status = RETURN`, negated lines, `SALE_RETURN` stock movements |

Both cases require permission and are written to the audit log. A cashier who can
silently delete sales can steal, so voiding is a manager-level permission by
default.

---

### 3.7 Tax

> ⚠ **This section needs your confirmation before it is built.** Whether a small
> single-store mini mart in Myanmar must charge and show commercial tax, and what
> a receipt is legally required to display, is a local question I should not
> guess at. Verify it directly.

The model below is deliberately generic and **defaults to disabled**, so the app
is correct for a shop with no tax obligation and can be switched on without a
migration.

`tax_group`: `id, name, rate_basis_points (e.g. 500 = 5.00%), inclusive (0/1),
archived`

Setting `tax_enabled` (default `0`) hides all tax UI and forces `tax_amount = 0`
throughout. Inclusive vs exclusive is per group because it affects both price
entry and receipt display.

---

### 3.8 Staff, shifts, and audit

#### `user`
| Column | Type | Notes |
|---|---|---|
| id | INTEGER PK | |
| uid | TEXT | |
| name | TEXT | |
| role | TEXT | `OWNER`, `MANAGER`, `CASHIER` |
| pin_hash | TEXT | See §5.2 |
| pin_salt | TEXT | |
| active | INTEGER | |
| created_at | INTEGER | |

Permissions are derived from role, with per-user overrides in a
`user_permission` table (`user_id, permission, granted`).

Permission keys: `SELL`, `APPLY_LINE_DISCOUNT`, `APPLY_SALE_DISCOUNT`,
`VOID_SALE`, `PROCESS_RETURN`, `OPEN_DRAWER_NO_SALE`, `MANAGE_PRODUCTS`,
`MANAGE_PRICES`, `RECEIVE_STOCK`, `ADJUST_STOCK`, `RUN_STOCK_COUNT`,
`VIEW_COST_AND_MARGIN`, `VIEW_REPORTS`, `MANAGE_USERS`, `MANAGE_SETTINGS`,
`RUN_BACKUP`, `RESTORE_BACKUP`.

`VIEW_COST_AND_MARGIN` is separate on purpose. Owners routinely want staff to
sell without seeing purchase costs.

#### `shift`
| Column | Type | Notes |
|---|---|---|
| id | INTEGER PK | |
| uid | TEXT | |
| opened_by_user_id, closed_by_user_id | INTEGER | |
| opened_at, closed_at | INTEGER | |
| business_date | INTEGER | |
| opening_float | INTEGER | Cash in drawer at start |
| counted_cash | INTEGER NULL | Physical count at close |
| expected_cash | INTEGER NULL | Computed |
| variance | INTEGER NULL | counted − expected |
| status | TEXT | `OPEN`, `CLOSED` |
| note | TEXT NULL | |

Because there is no credit, reconciliation is clean and exact:

```
expected_cash = opening_float
              + cash_tenders
              - change_given
              + cash_paid_in
              - cash_paid_out
              - cash_refunds
```

Any variance is an error or a loss, never a timing difference. That is a
genuinely strong position and the close-shift screen should present it plainly.

#### `cash_movement`
Non-sale drawer activity: `id, uid, shift_id, type (PAID_IN|PAID_OUT|DROP),
amount, reason, user_id, created_at`

Paying a delivery driver from the till is common and untracked cash out is the
most common source of an unexplained variance.

#### `audit_log`
`id, uid, user_id, action, entity_table, entity_id, before_json, after_json,
created_at, business_date`

Logged: price changes, product create/archive, voids, returns, stock
adjustments, count posting, shift open/close with variance, user and permission
changes, settings changes, backup and restore, failed PIN attempts.

Retained 24 months, then purged by a maintenance job.

#### `setting`
`key TEXT PK, value TEXT, updated_at, updated_by_user_id`

---

## 4. Screens

### 4.1 Responsive strategy

One codebase, two layouts, chosen by smallest-width qualifier.

- `layout/` — phone, < 600dp
- `layout-sw600dp/` — tablet

**Tablet (primary register).** Split view: quick-key grid and search occupy the
left two-thirds, live cart the right third, tender buttons pinned bottom-right.
No navigation needed to complete a sale.

**Phone (secondary / stock work / owner checking reports).** Cart is the main
screen. A bottom sheet holds the quick-key grid and search, dismissed on add.
Fewer tiles per page, larger touch targets.

The sale flow must be completable on both. Goods receiving and stock counts are
often *easier* on a phone, because the person is standing in an aisle.

### 4.2 Screen inventory

**Sale**
- Sale screen — grid, search, scan, cart
- Line editor — quantity, discount, remove
- Tender — cash with quick-denomination buttons (500/1000/5000/10000), change
  display, digital tender with reference entry
- Post-sale — reprint, new sale
- Recent sales — reprint, void, start return
- Return — select original sale, choose lines and quantities

**Catalog**
- Product list — category filter, search, low-stock filter
- Product editor — including barcode list management
- Category manager — drag to reorder
- Quick-key editor — drag tiles onto the grid
- Price change — with audit log entry

**Stock**
- Stock on hand — value, filter by low/negative
- Goods receiving — supplier, scan-to-add, draft and post
- Purchase history
- Suppliers
- Stock adjustment — reason code required
- Stock count — open, count by category or all, variance review, post

**Reports** (all filter by business date range)
- Daily summary — sales, tender breakdown, rounding total, voids, returns
- Shift report — X (mid-shift, non-resetting) and Z (close)
- Product sales ranking — by revenue and by quantity
- Category performance
- Margin report — permission-gated
- Stock valuation
- Low stock / reorder list
- Stock movement audit for a single product
- Cash movement log

**Admin**
- Users and permissions
- Shift open / close
- Settings — store details, receipt header and footer, rounding, tenders,
  tax toggle, language, printer
- Printer setup — discover, pair, test print
- Backup and restore
- Audit log viewer
- Recheck stock (rebuild cache from ledger)

### 4.3 Sale screen performance

The single hardest UI requirement: **adding an item must feel instant.**

- Load the full catalog into memory at app start. 2,500 rows is trivial.
- Barcode lookup hits an in-memory `HashMap<String, Product>`, not the DB.
- Persist the in-progress cart to the DB on every line change, so a crash, a
  battery death, or Android killing the process loses nothing. Restore on launch.
- Never block the UI thread on a print or a DB write.

---

## 5. Security

The repository is public, so the code contains no secrets. What matters is that
the data on the device is protected and that actions are attributable.

### 5.1 Database encryption

SQLCipher via `net.zetetic:android-database-sqlcipher`, wired into Room through
a `SupportFactory`.

**The key is never hardcoded.** This is the classic vulnerability in open-source
POS projects and publishing the source makes it fatal.

1. On first launch, generate 32 random bytes from `SecureRandom`.
2. Generate an AES key in the **Android Keystore** (`AndroidKeyStore` provider,
   hardware-backed where available, `setUserAuthenticationRequired(false)` — the
   app must open after a reboot without a user present).
3. Encrypt the DB passphrase with the Keystore key; store the ciphertext in
   `EncryptedSharedPreferences`.
4. On launch, unwrap and pass to SQLCipher.

An attacker with the raw device storage gets an encrypted file and no key.

### 5.2 PIN handling

Never plaintext, never MD5, never SHA-1.

- **PBKDF2WithHmacSHA256**, ≥ 120,000 iterations, 16-byte random per-user salt.
  (Argon2id via a bundled library is better if you accept the dependency;
  PBKDF2 is in the platform and adequate for a 6-digit PIN behind a lockout.)
- Minimum 6 digits. Reject trivial PINs (`123456`, `000000`, repeated digits).
- Lockout after 5 failures, escalating: 30s, 2m, 10m. Failures go to the audit
  log with the user and timestamp.
- Constant-time comparison via `MessageDigest.isEqual`.
- PIN entry pad must not echo digits or leak length via visible dots — use a
  fixed-length indicator.

### 5.3 Backup encryption

**This is where an encrypted database leaks.** A backup written in plaintext to
an SD card defeats §5.1 entirely.

- **Encryption is optional, defaulting ON — not mandatory.** An earlier
  version of this section required a passphrase on every backup. That's
  wrong for this owner: they are a non-technical shopkeeper, and a forgotten
  passphrase fourteen months from now destroys the backup as completely as a
  lost tablet does, with no recovery path either way. It's their shop and
  their risk to weigh, so the app defaults to encrypted and makes turning it
  off a deliberate, explained choice rather than a silent one — see the
  backup screen requirements below. The choice must be informed, not a
  checkbox clicked past.
- When encryption is on: AES-256-GCM, key derived (PBKDF2, ≥ 200,000
  iterations, random salt) from a passphrase the owner sets at backup time.
  The passphrase is **not** stored anywhere in the app — restore requires it,
  and losing it means losing the backup with no recovery.
- Turning encryption off requires an explicit confirmation stating the file
  can be read by anyone who gets hold of it. Turning it on requires the
  passphrase twice and states plainly that losing it means losing the backup.
- The database itself is **not** copied as a raw file. `PotentialDatabase`'s
  SQLCipher passphrase is wrapped by a non-exportable AndroidKeyStore key
  (§5.1) — a raw copy of the `.db` file would carry that device-bound
  wrapping with it and be unrestorable on any other device, the exact
  failure a backup exists to prevent. Instead, every table is serialised to
  JSON, which is itself portable, and *that* payload is what gets encrypted
  (or left plain) under the backup's own passphrase — a layer entirely
  separate from, and independent of, the on-device SQLCipher encryption.
- File format: a header (magic, format version, encrypted flag, app version,
  schema version, creation timestamp) always written in the clear, so restore
  can identify a file and show what it's about to do before asking for a
  passphrase — followed by the payload, either plain (flagged, not hidden)
  or `salt ‖ IV ‖ ciphertext ‖ GCM tag`.

### 5.4 Device hardening

- `android:allowBackup="false"` and `android:fullBackupContent="false"` — stops
  `adb backup` extracting app data.
- `FLAG_SECURE` on tender and admin screens — blocks screenshots and screen
  recording.
- Lock task mode (screen pinning) so a cashier cannot leave the app. Full Device
  Owner provisioning documented as optional for shops that want it enforced.
- No logging of PINs, keys, passphrases, or tender references. Strip all debug
  logging in release via ProGuard rules.
- No `android:debuggable`, no cleartext traffic permission (there is no network
  use at all — declare no `INTERNET` permission if the optional Drive upload is
  omitted).

### 5.5 Threat model — be honest in the README

Ship a `SECURITY.md` stating plainly:

**Protects against:** casual data theft from a lost or stolen device; a cashier
altering or deleting sales to conceal theft; unattributed price changes and stock
write-offs; accidental data loss.

**Does not protect against:** a rooted device with the app running; an owner with
full access acting maliciously; physical coercion; a compromised backup
passphrase. It is not certified fiscal or accounting software, and shops remain
responsible for their own legal compliance.

---

## 6. Printing

The target printer is a **Unicode-capable ESC/POS thermal printer**, so Burmese
prints natively as text. No bitmap rasterisation is needed.

Even so, put printing behind an interface:

```java
public interface ReceiptRenderer {
    byte[] render(Receipt receipt, PrinterProfile profile);
}
```

with `EscPosTextRenderer` as the only implementation for now. If that printer
model becomes unavailable, or a second register uses a different unit, you swap
one class instead of touching the sale flow. It costs nothing today.

### Layout and width

Character-per-line counts on the spec sheet (typically 32 for 58mm, 48 for 80mm)
are quoted for Latin. Burmese glyphs with stacked consonants often occupy more
visual width per logical character, so column alignment computed from
`String.length()` will drift.

**Print a test receipt using your longest real product names before designing
the receipt layout.** Set column widths from that, not from the datasheet. Store
the result in a `PrinterProfile` (`paper_width_mm`, `chars_per_line`,
`supports_unicode`, `codepage`) so the layout adapts rather than being hardcoded.

### Reliability

The tablet has a battery; the printer does not. Power interruptions are expected.

- **Print failure never fails a sale.** The sale is committed to the database
  before any print attempt.
- Failed receipts go to a print queue with retry and a visible "reprint" action.
- The tender screen shows print status but does not block on it.
- Cash drawer opens via the printer's DK port pulse (`ESC p m t1 t2`), so a dead
  printer means a manually-opened drawer — acceptable, but the UI should say so
  rather than silently doing nothing.

### Receipt contents

Store name, address, phone; date, time, receipt number, cashier name; line items
with quantity, unit price, and total; subtotal; discount if any; tax if enabled;
**rounding adjustment as its own line**; total; tender method with amount,
tendered and change for cash, reference for digital; footer message; and a
`VOID` / `RETURN` banner where applicable.

---

## 7. Build order

Each phase leaves the app in a state a real shop could use. Even building
straight through, get Phase 1 into the shop early — a week of real cashiering
will tell you more about the quick-key grid than any amount of planning.

### Phase 0 — Foundations
1. Project skeleton, module layout, dependency wiring
2. `:core-money` — kyat formatting, all rounding modes, **unit tests first**
3. Room + SQLCipher + Keystore key management, proven with a throwaway entity
4. **Printer spike:** connect to the real printer, print Burmese product names
   and a full-width alignment test. *Do this before anything else is built.*

### Phase 1 — Sell
5. Product, category, barcode entities, DAOs, repositories — **done**
6. Product editor and list — **done**
7. Quick-key grid and editor — **partial**: grid renders and feeds the sale screen; drag-to-reorder editor not built
8. Sale screen — grid, search, cart, cart persistence — **partial**: screen works; cart lives in `SaleViewModel` (survives rotation, not process death) rather than the database
9. Barcode scanning — camera and keyboard-wedge — **partial**: camera scan auto-adds to cart; a wedge scan into the search box only filters the grid, it does not auto-add
10. Tender — cash with rounding, digital with reference — **done**
11. Receipt rendering and printing, drawer pulse — **not started**: no `ReceiptRenderer`/`EscPosTextRenderer`/`PrinterProfile` exist yet
12. Recent sales, reprint, void, return — **partial**: sales history and refund-with-note are done; void (a same-day full reversal, distinct from a refund) isn't implemented — `SaleEntity` has no `VOIDED`/`VOID_OF` status; reprint is blocked on printing
13. Daily summary report — **done**
14. Backup and restore — **not started** — **test by wiping a device and restoring**

### Phase 2 — Staff accountability
15. Users, PIN auth, roles, permission gating
16. Shift open/close, cash movements, expected-vs-counted reconciliation
17. X and Z reports
18. Audit log and viewer
19. Lock task mode, `FLAG_SECURE`

### Phase 3 — Inventory
20. `stock_movement` ledger, cache maintenance, recalculation use case — **done** (`RecalculateStockUseCase` exists)
21. Suppliers — **not started**: no supplier entity or screen
22. Goods receiving, draft and post, moving-average costing — **done**
23. Stock adjustments with reason codes — **done**
24. Stock count, snapshot and variance posting — **done**
25. Stock valuation, low stock, margin reports — **partial**: stock valuation (with a margin figure in its totals) and low stock are done; there is no separate, dedicated margin report screen
26. Per-product movement audit — **done**

### Phase 4 — Depth
27. Promotions
28. Weighed items (the milli-unit quantity model already supports this)
29. CSV import/export
30. Label printing for non-barcoded goods
31. Second-register LAN sync

---

## 8. Testing priorities

Generated code arrives faster than one person can carefully review, so
concentrate review and test effort where a bug costs money.

**Must have thorough unit tests:**
- Every rounding mode, at every boundary, including negative totals
- Cart totalling with line and sale discounts combined
- Moving-average cost across long sequences of in/out movements
- Stock cache vs. ledger agreement — property test with random movement
  sequences, assert cache == sum(ledger) always
- Shift `expected_cash` against constructed scenarios
- Void and return producing exactly negating movements

**Must have instrumented tests:**
- Complete a cash sale end to end
- Cart survives process death mid-sale

**Manual test checklist before any release:**
- Print with the longest Burmese product name in the catalog
- Kill the app mid-sale, reopen, confirm cart restored
- Restore a backup onto a wiped device and verify stock matches
- Complete a sale with the printer powered off
- Complete a sale in airplane mode

---

## 9. Decisions made

Resolved during design. Recorded so they are not relitigated.

| Question | Decision |
|---|---|
| Customer credit / tab | **Not supported.** Every sale is paid in full at checkout. |
| Pack breaking | **No.** Stock is counted in the selling unit only. |
| Barcodes per product | **One.** Single nullable column, unique index. |
| Receipt numbering | `yyyyMMdd-NNN`, sequence resets daily. |
| Expiry tracking | **Batch-level**, captured at receiving. FEFO deduction. |
| Expiry reporting | Ranked by value at risk. App reports only; suggests no discount. |
| Rounding | Nearest 50, **cash only**. Digital payments are never rounded. |
| Login credential | **Username and password**, once at open of day, out at close. |
| First run | **Setup screen** creates the owner account. No seeded default password — this repo is public. |
| Users | One owner, two staff. |
| Staff permissions | Sale module only. Cannot add products, edit prices, or see cost. |
| Refunds | Cashier refunds immediately with a note. Owner reviews at close. Not an approval queue. |
| Sale editing | Free before payment. Impossible after. Refund only. |
| Unknown barcode at till | Falls back to search by name. Cashier cannot add the product. |
| Receiving workflow | **Persistent basket.** Each line is written to a draft table the moment it's added; stock is untouched until the receipt is posted. |
| Receiving required fields | **Cost, always.** Expiry only when the product has `tracks_expiry` set — non-perishables skip that step entirely. |
| Adjustments and stock counts | **Owner only.** Writing off or recounting stock is how theft gets hidden from an owner who isn't watching. |
| Negative stock | **Permitted, never blocks a sale.** Receiving paperwork lags reality; a negative balance is flagged in the low-stock report as a data-quality problem instead of stopping checkout. |

## 9a. Still open

1. **Commercial tax.** Is a small single-store mini mart required to charge it,
   and what must a receipt legally display? Blocks §3.7 and the receipt layout.
2. **Receipt requirements.** Any mandatory fields — registration number,
   itemised tax, retention period?
3. **Printer model.** Which unit, 58mm or 80mm, and what is its actual
   characters-per-line with Burmese? Blocks §6.
4. **Device model.** Which tablet? Screen size and Android version set the
   quick-key grid dimensions.
5. **Quick-key contents.** The 30–40 most-sold items with no barcode. This list
   determines whether the sale screen is fast or frustrating, and only the shop
   knows it.
6. **Language default.** Burmese or English UI on first launch? Burmese or
   Arabic numerals on receipts?

---

## 9b. Known technical debt

Recorded honestly. None of it blocks Phase 1, but it is real.

- **`notifyDataSetChanged`** in all seven `RecyclerView` adapters instead of
  `DiffUtil` — still true.
- **No tablet layouts.** `layout-sw600dp` does not exist despite §4.1 — still
  true.
- **Session does not survive process death.** `Session` is in-memory only,
  by design (see its own class doc). 14 of 23 activities call
  `Session.current()` and redirect to Login if it's null; the rest are leaf
  screens (Tender, Scan, QrDisplay, QrSetup, Inventory, ProductList,
  ProductEdit) reached only through an already-gated parent, and none of
  them touch `Session`, so there is no crash path — but they also do not
  independently verify authorization. `SaleActivity`'s cart lives in a
  `ViewModel`, which survives rotation but not process death; the receiving
  basket and stock count, by contrast, are written to the database as
  drafts on every change and survive both.
- **MVVM is only partially real.** §2 states Activity → ViewModel →
  Repository → DAO, but `SaleViewModel` is the only ViewModel in the app —
  every other screen calls its repository directly from the Activity. The
  repository/DAO layering itself is solid (seven repositories, all Room
  access off the main thread via async callbacks), so this is a naming/
  consistency gap against §2, not the main-thread-Room-crash risk the
  original wording implied.

Fixed since this section was last written, verified against the code:
- ~~No window inset handling~~ — done. Zero `setStatusBarColor` calls remain;
  `WindowInsetsCompat` handling is centralized in `ui/Insets.java` and every
  activity calls `Insets.enableEdgeToEdge()`.
- ~~Six deprecated `setStatusBarColor` calls~~ — zero remain.
- ~~Plaintext passwords in `UserStore`~~ — `UserStore` no longer exists.
- ~~No architecture layer / activities call static stores directly~~ —
  `CatalogStore` is gone; see the MVVM note above for what's still
  incomplete.
- ~~QR activities missing from the manifest~~ — both `QrSetupActivity` and
  `QrDisplayActivity` are registered.

---

## 10. Revision log

| Version | Date | Change |
|---|---|---|
| 0.1 | 2026-08-01 | Initial draft |
| 0.2 | 2026-08-02 | Pack breaking removed; single barcode per product; batch-level expiry tracking with FEFO added; receipt numbering changed to `yyyyMMdd-NNN`; open questions split into decided/open; technical debt recorded |
| 0.3 | 2026-08-12 | Min SDK corrected to 26 (matches CLAUDE.md and code; `java.time` needs it); §9 decisions table gained rows for receiving-as-draft, required fields at receiving, owner-only stock corrections, and negative stock; §7 build order annotated against actual code (Phase 1 partially done — printing, backup/restore, void, and the quick-key/keyboard-wedge second halves are outstanding; Phase 3 done except suppliers); §9b technical debt rewritten from a code audit — inset handling, `setStatusBarColor`, `UserStore`, `CatalogStore`, and the QR manifest entries are fixed and removed; session/process-death behavior and the partial-MVVM gap restated accurately |
