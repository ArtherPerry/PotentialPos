# Code Quality Audit

Read CLAUDE.md and the current `docs/DESIGN.md` first. No code changed — analysis only. Every finding below is traceable to a specific grep or file read; I've noted where I looked so you can re-run any of it.

---

## 1. Layering — entity imports in activities

Confirmed exactly as you described, and confirmed it's **only** these five (`grep -rl "import com.potential.pos.data.entity\." app/src/main/java/com/potential/pos --include="*Activity.java"`):

- `SaleActivity.java:21-23` — `SaleEntity`, `SaleLineEntity`, `SaleTenderEntity`
- `ReceivingActivity.java:26-28` — `GoodsReceiptEntity`, `ReceivingDraftLineEntity`, `StockBatchEntity`
- `StockCountActivity.java:18-19` — `StockCountEntity`, `StockCountLineEntity`
- `StockAdjustmentActivity.java:24-25` — `StockBatchEntity`, `StockMovementEntity`
- `SaleDetailActivity.java:19-21` — `SaleEntity`, `SaleLineEntity`, `SaleTenderEntity`

But these five aren't uniformly risky — I checked how each actually uses the entity:

- **`SaleActivity.java:261-276`**: constructs `new SaleEntity(0, uuid, "", 0, STATUS, null, currentUser.id, now, businessDate, subtotal, roundingAdjustment, paid, null)` — **13 positional constructor args**, three of them (`subtotal`, `roundingAdjustment`, `total`) consecutive `long`s of the same type. `new SaleLineEntity(...)` and `new SaleTenderEntity(...)` follow the same pattern.
- **`ReceivingActivity.java:384-391`**: same pattern — `new StockBatchEntity(...)` (10 positional args) and `new GoodsReceiptEntity(...)` (8 positional args).
- **`StockCountActivity.java`, `StockAdjustmentActivity.java`**: I checked (`grep -n "StockBatchEntity\|StockMovementEntity"` / `"StockCountEntity\|StockCountLineEntity"`) — neither file ever calls `new` on these. They only read fields off entities the repository already returned (`List<StockBatchEntity> selectedProductBatches`, iterating `batch.expiryDate` etc.) and reference named constants (`StockMovementEntity.TYPE_FOUND`). A field rename here is a **compile error**, not a silent bug.
- **`SaleDetailActivity.java:104-146`**: same — reads `detail.sale`, `detail.lines`, `detail.tenders` for rendering, never constructs.

So the real risk is concentrated in exactly two files: **`SaleActivity` and `ReceivingActivity`**, both of which build multi-field entities positionally on the money/stock write path.

**What breaks on a schema change**: if `SaleEntity`'s constructor ever gets a field inserted or reordered (e.g. adding `discount_amount`, which §3.3 of DESIGN.md already describes but the entity doesn't actually have — I checked `SaleEntity.java` in full and confirmed there's no `discount_amount` or `tax_amount` field, so the entity has already drifted from its own design doc once), the call site in `SaleActivity.java` still **compiles** — Java doesn't enforce named args — and silently writes the wrong value into the wrong column. Two consecutive `long` params is exactly the shape where this happens without a type error.

I checked test coverage for this specific risk: `find app/src/test app/src/androidTest -iname "*SaleActivity*"` returns nothing — no test exercises `SaleActivity`'s construction code. `SaleDaoTest.java` does test `recordSale`, but via its own `newSale()` test helper (`grep -n "new SaleEntity(" app/src/test/java/com/potential/pos/data/dao/SaleDaoTest.java` — 0 hits), so it validates the DAO logic, not this call site. **A reordering bug here has zero test coverage that would catch it.**

**Is the fix worth it before shifts/printing land?** Yes, and it's a known-cheap fix in this codebase specifically, because the pattern already exists: `UserRepository.create(String username, String displayName, User.Role role, String password, ...)` and `ProductRepository.save(Product product, ...)` (I read both) already take domain-typed arguments and build the entity **internally**, in one place, instead of asking the caller to. Applying that same shape to `SaleRepository.recordSale` and `StockRepository.postReceipt` isn't a new architecture — it's finishing one that's already half-adopted. Worth doing before shifts and printing specifically because both extend the sale-write path (shift reconciliation reads `sale`/`sale_tender`; a receipt needs the same `SaleEntity` fields to render) — every new caller added on top of the current positional-constructor call site is one more place that has to get 13 positional args right by hand.

---

## 2. Transaction correctness

I read `recordSale`, `refund`, `startCount`/`recordCount`/`postCount`, `postReceipt`, and `postAdjustment` in full (`SaleDao.java`, `StockDao.java`). Result: **this is solid, and I did not find the stale-read pattern you were worried about.**

- All six are `@Transaction`-annotated (`grep -n "@Transaction" SaleDao.java StockDao.java`).
- `refund` (`SaleDao.java:135-157`) re-reads `original = byId(originalSaleId)` inside the transaction and re-validates status — exactly the pattern you described.
- `recordSale` (`SaleDao.java:227-254`) computes `nextSequence` via `maxSequenceForBusinessDate` **inside** the transaction, not from a value the caller passed in. `deductStockForSale` (called from within it) reads `currentStock(line.productId)` fresh, inside the same transaction.
- `postCount` (`StockDao.java:184-241`) re-reads `count = countById(countId)`, re-validates `STATUS_OPEN`, and for every line reads `currentStock(line.productId)` fresh — explicitly **not** trusting `line.systemQtyMilli` (the count's own start-of-session snapshot) for the correction math. The doc comment at `StockDao.java:165-175` spells out exactly why: reconciling against the stale snapshot instead of live stock would double-count sales made while the count was open. That's the right call, made deliberately.
- `postReceipt` (`StockDao.java:256-294`) and `postAdjustment` (`StockDao.java:314-361`) both re-read `currentStock`/`batchById` inside the transaction before using them, and validate line-by-line before writing anything.

The design pattern that makes this safe: none of these methods accept a **stock level** from the caller. They accept **deltas** (`qtyMilliSigned`, `qtyReceivedMilli`) or **user-entered facts** (a note, a reason code) — the current balance is always re-derived inside the transaction. That's why there's no read-then-write race to find here.

---

## 3. Error handling

I checked every `FailureCallback`/`onError` site across the app (`grep -rn "FailureCallback\|onError"`). The **write** paths are handled correctly:

- `SaleActivity.completeSale` → shows `sale_write_failed` Snackbar, re-enables the button.
- `SaleDetailActivity.performRefund` → shows `refund_failed`, re-enables the button.
- `StockAdjustmentActivity` save, `StockCountActivity.startCount`/`.post()` → all show a specific error string and re-enable their button.

I found **5 places** where the failure is genuinely swallowed — a no-op `error -> { }` lambda (verified with a script that parses for exactly this, not just a text grep, so multi-line variants would have been caught too — none were):

| Location | What silently fails | Consequence |
|---|---|---|
| `ProductListActivity.java:83` | Product search | List just doesn't update; looks identical to "no results" |
| `SaleDetailActivity.java:92` | Shop name load for the receipt view | Shop name field stays blank |
| `SalesHistoryActivity.java:120` | `summaryForDate` (sales count, cash/digital/refund totals) | **The summary card silently keeps stale data from whatever was last loaded** — and the sibling call three lines above it, `historyForDate`, *does* show an error Snackbar on failure. Same screen, same kind of query, inconsistent handling. |
| `ReceivingActivity.java:167` | Loading an in-progress draft when the screen opens | User sees an empty basket and may not realize a draft already exists |
| `ReceivingActivity.java:399` | `draftRepository.clear()` **after a successful `postReceipt`** | Stock has already been posted and the success Snackbar already shown. If the clear silently fails, the same lines are still in `receiving_draft_line`, and the next time `ReceivingActivity` opens, line 167's load will show them again as if still pending — a real path to **double-posting the same receipt**. |

I also checked for the "logged but not surfaced" version of this: `grep -rn "Log\.\|printStackTrace"` across the whole app returns **zero hits**. So these 5 failures aren't even in logcat for someone debugging in the field — they're completely silent.

**Ranking within this list**: `ReceivingActivity.java:399` is the one that matters — it's adjacent to a stock-write path and has a concrete duplicate-data consequence, not just a stale UI. `SalesHistoryActivity.java:120` is next, because it's money data displayed with no error affordance. The other three are UX-only.

---

## 4. Main thread

Checked three ways, all clean:

1. **Programmatic check** of every public method body in all 7 repositories (`ProductRepository`, `ReceivingDraftRepository`, `ReportRepository`, `SaleRepository`, `SettingRepository`, `StockRepository`, `UserRepository`) — a script that parses each method and flags any that calls `dao()`/`PotentialDatabase` without `executor.execute` anywhere in its own body. **Zero hits.**
2. `grep -rln "PotentialDatabase" app/src/main/java --include="*.java" | grep -v "^app/src/main/java/com/potential/pos/data/"` — **zero** files outside the `data` package touch the database class directly.
3. The 5 "Dao" matches I found in Activity files (`ExpiryReportActivity`, `LowStockReportActivity`, etc.) are all `{@code ReportDao#...}` **Javadoc cross-references**, not code — confirmed by reading each line.

Also confirmed `allowMainThreadQueries()` is never called (`grep -rn "allowMainThreadQueries"` — zero hits), so Room itself would hard-crash on a violation rather than silently allow one — a real structural guardrail, not just discipline.

One adjacent thing worth knowing: `PotentialDatabase.getInstance()` does the SQLCipher passphrase unwrap (Keystore + `EncryptedSharedPreferences` I/O) synchronously on **first call**, inside a `synchronized` block (`PotentialDatabase.java:341-358`). Since every `dao()` call happens inside `executor.execute`, this first-time key material work also happens off the main thread — consistent, not a bug, just worth knowing it's there.

---

## 5. Concurrency

`Session.current` (`Session.java:13`) is a plain `private static User current`, **not `volatile`**. I traced every read and write site:

- Writes: `Session.login()` is called from `LoginActivity.java:82` and `SetupActivity.java:81`, both inside a repository success callback — which, per the `run()` helper pattern used by every repository, is delivered via `mainHandler.post(...)`, i.e. **always on the main thread**. `Session.logout()` is called from `AccountSheet.java:76`, a dialog button click handler — also main thread.
- Reads: I found every `Session.current()`/`isOwner()`/`isLoggedIn()` call site (`grep -rn "Session\.current()\|Session\.isOwner()\|Session\.isLoggedIn()"`) — 19 hits, every one of them in an Activity's `onCreate` or `ui/AccountSheet.java`. I also checked whether any repository reads `Session` internally: `grep -rln "Session" app/src/main/java/com/potential/pos/data` returns only `UserRepository.java`, and that hit is a Javadoc comment (`// Session and the rest of the app are untouched by this step`), not code.

**So: today, both the read and write side of `Session` are confined to the main thread.** There's no active race. But nothing enforces that invariant — the field isn't `volatile`, and there's no comment saying "main-thread only." It's one background-thread convenience read away from becoming a real visibility bug, and the class's own doc comment ("Static state is temporary... outlives process death... written by the login screen only") describes the intent without the compiler backing it up.

`PosSettings.java` — checked in full: every field is `public static final` (rounding mode, note denominations). No mutable state at all, so no concurrency risk. (Its own doc comment says "backed by a settings table once the database lands" — the `setting` table already exists per `SettingRepository`/`SettingDao`, so that comment is itself stale, though `PosSettings` isn't wired to it yet. Not a concurrency finding, just noting it since I was in the file.)

`PotentialDatabase.instance` (`PotentialDatabase.java:60`) — correctly `volatile`, correctly double-checked-locked in `getInstance()`. Not a finding, just confirming it's done right.

`DatabaseKey.java` — checked for static caching; everything is either a `static final` constant or a stateless static method. No mutable state.

---

## 6. Dead code

- **Layouts**: checked every file in `res/layout` against its generated ViewBinding class name (this app uses ViewBinding throughout, so a plain `R.layout.X` grep is the wrong signal — I converted each `snake_case` filename to its `PascalCaseBinding` class name first). **Zero unreferenced layouts.** The 7 that didn't match a Binding class (`dialog_add_receiving_line`, `dialog_refund`, `item_menu_row`, `item_receipt_line`, `item_receipt_tender`, `sheet_account`, `sheet_pick_product`) are all inflated via raw `LayoutInflater.inflate(R.layout.X, ...)` for dialogs/sheets/manual rows — I confirmed each has a real call site.
- **Strings**: checked all 336 entries in `strings.xml` against `@string/name` and `R.string.name` usage. **Zero unused.**
- **Drawables**: checked every file under `res/drawable*`. One unreferenced: **`app/src/main/res/drawable/bg_tile_price.xml`** — confirmed with a direct `grep -rn "bg_tile_price"` across the whole tree, zero hits anywhere including the file itself.
- **Template test files**: `app/src/test/java/com/potential/pos/ExampleUnitTest.java` and `app/src/androidTest/java/com/potential/pos/ExampleInstrumentedTest.java` are both the unmodified Android Studio default templates — I read both in full. `ExampleUnitTest` asserts `2 + 2 == 4`; `ExampleInstrumentedTest` asserts the package name. Neither tests anything about this app.

I attempted a broader unused-method sweep and it produced too many false positives to trust (it flagged `Session.login()` as unused, which I'd already directly verified is called) — a shell grep can't reliably resolve Java method usage in a codebase this size. I'm not reporting unused-method findings beyond what's above; that needs Android Lint or an IDE inspection, not a grep.

---

## 7. Duplication

**`businessDateFor(long epochMillis)` is implemented identically in 5 separate files** — `SaleActivity.java`, `ReceivingActivity.java`, `StockRepository.java`, `SaleRepository.java`, `ReportRepository.java`. I pulled the full body from each; they are byte-identical:

```java
private static int businessDateFor(long epochMillis) {
    LocalDate date = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
            .toLocalDate();
    return date.getYear() * 10000 + date.getMonthValue() * 100 + date.getDayOfMonth();
}
```

This is the same shape as the rounding duplication you mentioned, except the blast radius is larger: `business_date` is the partition key DESIGN.md's §3.1 says every reporting query depends on ("Reporting queries always use `business_date`, never the timestamp"), and §3.8's shift model implies a shift-based cutover eventually replacing pure local-midnight rollover. If that logic ever changes, it needs to change in exactly the same way in all 5 places, and a report that reads `business_date` from one file while a write path stamps it from another that didn't get updated produces a mismatch that's invisible until someone notices a sale attributed to the wrong day at a shift boundary. I'd treat this as higher-priority than the old rounding duplication, not lower — rounding was one pure function feeding money *display*; this is a temporal key feeding every join in the reporting layer.

Two smaller, lower-stakes duplications, both purely cosmetic (no data-correctness exposure since they're UI-only):
- `setButtonSelected(MaterialButton, boolean)` — identical 11-line body in `DailySummaryReportActivity`, `ExpiryReportActivity`, `SalesRankingReportActivity` (toggles the accent/card color state on the 7/30/60/90-day filter buttons).
- `text(CharSequence)` (`value == null ? "" : value.toString().trim()`) — identical 1-liner in `ProductEditActivity`, `StockAdjustmentActivity`, `SetupActivity`, `ReceivingActivity`. Trivial enough that duplication cost is close to zero.

Also noted, lower priority: `StockDao.java` itself repeats the "read snapshot → allocate via `FefoAllocation` → loop → insert movement → update cache" shape three times (`deductStockForSale`, `postCount`'s negative-variance branch, `postAdjustment`'s negative-qty branch). The allocation math itself is already factored into `FefoAllocation.allocate()`, so the risk is contained — and because all three live in one file, a future change is far more likely to be caught in review than the 5-file `businessDateFor` split. I'm flagging it for completeness, not urgency.

---

## Ranked list — fix before building anything new

1. **`ReceivingActivity.java:399`** — silent failure of `draftRepository.clear()` after a successful stock post. Concrete double-posting risk, smallest fix on this list (one Snackbar + a retry-or-warn path).
2. **`businessDateFor` duplicated 5×**. Move to one place (`PosSettings` or a small `BusinessDate` utility in `core-money`, matching how rounding got centralized) before shifts land — shifts will need this same calculation again, which is exactly how a 5-way duplication becomes 6.
3. **Positional entity construction in `SaleActivity`/`ReceivingActivity`**. Not urgent today because nothing's broken, but it's the largest single blast-radius item if left alone, has zero test coverage protecting it, and the codebase already proves out the fix pattern (`UserRepository.create`, `ProductRepository.save`). Do it before printing/shifts add more call sites that need the same 13 args right.
4. **`SalesHistoryActivity.java:120`** — silent summary-load failure showing stale money totals with no indication. Same one-line fix shape as #1.
5. **`Session` not `volatile`**. Not an active bug, cheap to fix, and removes a footgun for whoever adds the next background-thread read.
6. The remaining 3 silent-swallow reads (`ProductListActivity:83`, `SaleDetailActivity:92`, `ReceivingActivity:167`) — cosmetic, batch them with #1/#4 since they're the same fix pattern.
7. `bg_tile_price.xml`, `ExampleUnitTest`/`ExampleInstrumentedTest` — delete whenever, no urgency.
8. `setButtonSelected`/`text()` duplication — fine to leave; revisit only if you're touching those files anyway.

Everything in **Transaction Correctness** and **Main Thread** is clean — no action needed there; I'd treat those as verified-good, not just unaudited.
