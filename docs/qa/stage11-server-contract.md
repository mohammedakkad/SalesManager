> Current client-only continuation: whole known nonfinite RTDB financial batches are rejected before local replacement. This does not change the versioned Outbox/server contract or establish server numeric validation, authorization, fencing, reconciliation or exactly-once behavior. Persistent quarantine and same-session user-visible listener retry remain unqualified. [Scope and evidence](archive/branch75-remote-numerics-progress.md).

> Current local continuation:16 real Room command-boundary cases preserve every financial/stock/receipt/Outbox row on rejection;17 legacy invoice-upload cases cover cancellation, retry, observed account switches, changed-row completion and late Outbox ownership. Legacy completion checks field equality and is not a revision/ABA fence or server protocol. Schema25, financial formulas and versioned Outbox protocol stay unchanged. Actual Android dialog execution is pending. [Scope and evidence](archive/branch75-transitions-progress.md).

# Stage 11 — Firebase protocol and deployment boundary

The implementation uses Firebase SDK transactions, not independent blind uploads, for outbox-managed sale effects. No production Firebase requests, rules changes or deployments were performed during this task. SDK callback tests are deterministic fakes; Firebase Emulator Suite and deployed-rule acceptance are NOT TESTED.

## Version 2: several devices in one shop (December 2026)

Everything below this section describes version 1 of the event. Events that an earlier application left in the queue are rewritten to version 2 at the first start. The paths and the fields on the server are the same in both, but for one that version 1.2.5 of the Android application ignores ("What a box remembers"), so it reads what version 2 writes. Code: `SharedShopDelivery.kt`, `Corrections.kt`, `SaleNumbers.kt`, `Waiting.kt`.

| | Version 1 | Version 2 |
| --- | --- | --- |
| Stock and boxes | the number after the sale, only if the server still has the number before it | the difference, added to whatever the server has |
| Counted stock, a corrected box, a quantity typed in the product form | written outside the queue, as a number | an event of its own (`ADJUST`, negative `aggregateId`), as a difference |
| Realtime Database | one transaction on `merchants/{merchantId}` | a small transaction for each box, then one update of the rows of this sale |
| A sale that another device changed first | `CONFLICTING`, and the queue stands still | the event is given up: its stock and money are taken back on this device, the sale of the other device arrives, the queue goes on, and the merchant is told in the synchronization sheet |
| Numbers | every device counts from 1 | a device leaves for a range of 100,000 numbers of its own as soon as another device counts in the same range; a number that is taken nevertheless is replaced before the sale is sent |

**What decides.** The Firestore transaction reads the receipt of the event and the head of the sale, changes the stock and writes both. Whoever stands in the head there is the winner and may finish in the Realtime Database; its head is written last, and everyone else is refused until it is there. Every step can be repeated.

**What is changed by whom.** `amount`, `originalAmount`, `isPaid`, `paymentMethodId`, `returnStatus` and the lines of a sale count as one thing: only one of two changes can win. Of any other field only what this device changed is sent. A sale, its lines and its returns arrive on a device one after the other; a change that was made before all of them were there is given up as well.

**What a box remembers.** `cash_boxes/{id}/_applied/{device}` holds the `eventId` of the last event of each device, written in the same transaction as the money (approved by the owner on 2026-12-27; the only new field of version 2). When the answer to that transaction is lost and the event is sent again, it is found there, whatever other devices have done to the box since. One entry for each device is enough because a device sends an event only after the answer to the one before. `{device}` is a random name that the application gives itself (`Installation.kt`, in its settings); it says nothing about the device. Version 1.2.5 ignores the field: it compares and reads only the fields it knows. The stock needs nothing like it, because its receipt is in the same transaction.

**What is left of that gap.** The field is lost when an application of version 1.2.5 writes the whole box (a counted or corrected box), and two devices share one name if the settings of one were restored on the other from a backup of the phone and both stay in use. Then a lost answer *and* a change by the other device before the next attempt can still count one event twice.

**Limits.** Old applications (1.2.5) keep writing whole numbers and do not take over stock, so all devices of a shop should be updated together. Two devices without a connection can sell the last piece twice; the stock is then negative, as it is in the shop. The removal of a product, a customer or a payment method does not reach the other devices. The list of old stock movements stays on the device that made them.

## Projection compatibility

Within `merchants/{merchantId}`:

| Backend | Existing projections | Added metadata |
| --- | --- | --- |
| Firestore | `products/{productId}/units/{unitId}` quantity; `stock_movements/{movementId}`; `invoice_items/{itemId}` | `_sale_events/{eventId}`, `_sale_heads/{aggregateId}` |
| Realtime Database | `transactions/{id}`, `invoice_items/{id}`, `cash_boxes/{id}`, `cash_box_movements/{id}`, `return_invoices/{id}` | `_sale_events/{eventId}`, `_sale_heads/{aggregateId}` |

Existing projection field names are retained. Upserts merge known fields; explicit deletion removes the entity while leaving its event receipt/head. Stock quantities and cash balances are absolute values with a verified before-image; they are not unconditionally replaced or incremented repeatedly on retries. Movement IDs and event IDs remain stable.

Each backend transaction reads its event receipt, aggregate revision and all changed resources before writing. An absent receipt requires `remoteRevision == eventRevision - 1` and every resource to match its immutable before-image. A matching existing receipt is reusable only at the exact expected remote revision. A remote-ahead receipt is a conflict, preventing an older restored local state being labeled synchronized. The transaction writes effects, head and receipt together. Native transaction retries must re-evaluate these conditions; no timestamp winner is selected.

## Two-backend completion

Firestore runs first; RTDB runs second. Full acknowledgment requires success in BOTH phases. If execution stops between them, the durable Firestore receipt allows a retry to skip the completed phase. If RTDB conflicts after Firestore committed, the event is retained as CONFLICTING with an `AFTER_FIRESTORE` reason. This is partial remote completion requiring reconciliation; there is no automatic compensating refund, stock adjustment, conflict erasure or claim of cross-database ACID.

A successful event proves those conditional phases completed under the cooperating protocol. It does not prove that a legacy or privileged writer cannot subsequently overwrite a resource. Exactly-once Firebase processing across all clients is NOT guaranteed.

## Required server/deployment work

- Authorize merchant membership using verified server identity. A locally stored merchant code is not itself an authorization proof.
- Protect receipts as immutable and enforce revision/effect consistency. Fence all legacy direct financial writes, restores and older clients that do not advance protocol metadata.
- Provide a trusted reconciliation/processing contract for conflicts and partial cross-backend completion, with per-resource fencing for shared stock/cash and server-enforced deduplication. Treat each financial effect independently of a successful unrelated document write.
- Verify RTDB merchant-root transaction permissions/size and Firestore transaction limits under the actual rules. Current payload validation permits at most450 Firestore resource changes plus metadata,2000 total changes and512KiB serialized payload. Oversized/unsupported events become visible conflicts; they are not silently split into a claimed atomic batch.
- Establish remote catalog/cash baseline provisioning before accepting before-images. A missing or different remote baseline is a conflict, not permission to invent an opening balance or quantity.
- Define a versioned pull/reconciliation protocol. Managed sale/return/invoice rows ignore unversioned echoes; an unversioned deletion is quarantined rather than guessing stock/cash reversals.
- Retain receipts/heads for the supported replay/backup horizon. New local numeric sale IDs are not globally unique across devices; same-ID creations conflict and need an identity/migration strategy rather than overwrite.

## Session, restore and legacy limits

The dispatcher uses the current merchant, captures the target in the event, cancels work on merchant change and checks authorization again before acknowledgment. Cancellation cannot recall a request already accepted by Firebase; such completion remains uncertain locally and is retried using the same event identity. It is never redirected to the next account.

Restored worker ownership is invalid. Restore cannot remove/rewrite known outbox history, cannot clear a permanent conflict, and revalidates the latest acknowledged revision per aggregate. Historical acknowledgments retain their audit meaning; unresolved chains can require reconciliation if the server is ahead.

Shared legacy tables/APIs outside sale commands and managed returns do not become universally tenant-partitioned or outbox-backed in this increment. Product/manual-cash/other legacy writers need adoption/fencing, and legacy cache ownership on account switching needs a separate tenant-storage migration. Client-side pending guards reduce bypasses but cannot replace deployed server rules or cancel old accepted requests. These remain release blockers/limitations, not verified distributed guarantees.

## Authoritative rule source still required

Repository inspection found no Firebase rules/functions deployment source. User-provided console links point to production data views, not rule definitions; those data pages were not opened. Required input is rule text from each database’s Rules tab plus the actual identity/membership or Custom Claims contract. Do not infer authorization from locally saved activation codes or invent/deploy permissive rules. Seller import fencing is a local integrity improvement and does not establish server enforcement.
