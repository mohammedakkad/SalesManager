# ADR-0002: Desktop Firebase strategy

- Status: **Accepted**: option (c) with the three conditions under "Recommendation"
- Date: 2026-12-22
- Task: K1.3
- Owner approval: given on 2026-12-22 (hard rule 7 of the master prompt). Inputs 2 to 5 at the end are still pending.

Labels used below: **[observed]** = run in the spike; **[docs]** = stated by a linked source; **[code]** = read in this
repository; **not verified** = neither. Everything ran on Linux with Java 21 against the local Firebase Emulator Suite
(project id `demo-spike`). The owner's Firebase project was never contacted. **Windows: not verified.**

## Context

- Google publishes the Firebase client SDKs for Android only as AARs (`dependency-matrix.md`). The desktop seller app needs the
  same Realtime Database (RTDB) and Firestore data, without changing its shape and without a new backend.
- The seller app uses **no Firebase Auth** [code]. A merchant is identified only by the activation code in the path, so every
  request is anonymous (`request.auth == null`). See `coupling-inventory.md`, "Firebase access model".
- The security rules are not in the repository. The spike used its own small rule set, so it proves that rules are *enforced*
  for each client, **not** that the owner's deployed rules accept a desktop client.

### Operations the seller path really uses [code]

| Backend | Operation | Where |
|---|---|---|
| RTDB | `get()` | activation check, full import, cash box, outbox pre-read |
| RTDB | `addValueEventListener` | activation status, expiry, sessions, subscription status, customers, transactions, payment methods, invoice items, returns, cash boxes and movements, employees |
| RTDB | `setValue`, `removeValue` | `FirebaseSyncService`, session revoke |
| RTDB | `orderByChild().equalTo().get()` | `transactionId`, `cashBoxId` (seller), `requestedAt` (admin) |
| RTDB | `runTransaction` on the **merchant root** | `FirebaseOutboxTransport` |
| RTDB | `setPersistenceEnabled(true)` | `SalesManagerApp.kt:32` |
| Firestore | `get`, `set`, `set(merge)`, `update`, `delete`, `batch` | products, units, stock movements, invoice items, chat |
| Firestore | `addSnapshotListener` (collection, `orderBy`, `whereEqualTo`) | products, chat messages, unread count |
| Firestore | `runTransaction` (reads, then conditional writes) | `FirebaseOutboxTransport` |
| Firestore | `collection("merchants").whereEqualTo("activationCode", ...)` | FCM token registration only; **not needed on desktop** (no FCM) |

**Not used anywhere:** `updateChildren`, `onDisconnect`, `keepSynced`, `ServerValue`, `.info/connected`, `push()`,
`FieldValue`, server timestamps, collection group queries, aggregations. Times are client millis or `Timestamp.now()`.

One behaviour matters for this decision [code]: `pushCustomer`, `deleteCustomer`, `pushPaymentMethod` and `deletePaymentMethod`
do not await the write, and `CustomerRepositoryImpl` marks the row SYNCED right after. Offline, only the RTDB SDK's own
queue still holds that write. A client without a queue that survives a restart would lose it silently.

## Options

**(a) GitLive `firebase-kotlin-sdk` in common code.** A KMP API over the official SDK on Android and over
`dev.gitlive:firebase-java-sdk` on the JVM. Adopting it means rewriting the Android implementations against a new API.

**(b) Firebase REST with OkHttp 5.4.0.** Our own client: RTDB REST with SSE streaming and ETag writes, Firestore REST,
Identity Toolkit if auth is ever needed. Firestore `Listen` is
[only available through gRPC or WebChannel, not REST](https://firebase.google.com/docs/firestore/reference/rpc/google.firestore.v1), so snapshot listeners
need polling or a separate gRPC client.

**(c) `dev.gitlive:firebase-java-sdk` directly, desktop only.** This is the library underneath (a). It repackages Google's
published Android Firebase code with a small emulation of the Android classes it needs, under the **same
`com.google.firebase.*` names** [[docs](https://github.com/GitLiveApp/firebase-java-sdk)]. Android keeps Google's SDK untouched.

**Rejected without a spike:**
- Firebase Admin SDK or `google-cloud-firestore`: need a service account key, which bypasses the rules. On a client PC that is a leaked secret.
- A backend proxy: a new backend (hard rule 7).

## Spike evidence

Kotlin 2.4.21, Gradle 9.9.2, Java 21, firebase-tools 15.0.0 (RTDB emulator 4.11.2, Firestore emulator 1.20.2). A TCP relay between
client and emulator simulated losing the network. Merchant `CODE-A` was allowed by the test rules and `CODE-B` was denied.

### Versions and packaging

| Fact | Evidence |
|---|---|
| GitLive 2.8.0 and 3.0.0 both publish a `jvm` variant for database, firestore and auth | `.module` files on Maven Central [observed] |
| 2.8.0 uses java-sdk 0.6.3 and kotlin-stdlib 2.2.21; 3.0.0 uses java-sdk 0.8.6 and kotlin-stdlib 2.4.21 | POMs [observed] |
| Both compile and run with Kotlin 2.4.21 | spike build [observed] |
| java-sdk 0.8.6 ports RTDB 22.0.1 and Firestore 26.6.0 (BoM 34.18.0); the app pins BoM 35.2.0 (RTDB 23.0.0, Firestore 27.2.0) | [README](https://github.com/GitLiveApp/firebase-java-sdk) [docs], one major version behind |
| Release gap: 0.6.3 on 2025-10-19, 0.7.0 on 2026-10-27, then 0.8.0 to 0.8.6 by 2026-12-07 | Maven Central dates [observed] |
| The java-sdk README calls the project **alpha**; the Kotlin SDK README says maintainers are unpaid volunteers | [docs] |
| Works with OkHttp forced to 5.4.0; needs `kotlinx-coroutines-swing` (a Main dispatcher), otherwise Firestore start-up throws | [observed] |
| All runtime jars of the (c) spike: about 36 MB | [observed] |

### Results per option

| Check | (a) GitLive 3.0.0 / 2.8.0 | (b) REST | (c) java-sdk 0.8.6 |
|---|---|---|---|
| RTDB read, write, multi-path update | pass / pass | pass | pass |
| RTDB listener, remote change pushed | pass / pass | pass, SSE, 19 ms | pass, 43 ms |
| RTDB transaction | pass / pass (counter) | pass, ETag; forced race gave 412, retry, both writes kept | pass, through the app's own outbox class |
| Firestore query, batch, transaction | pass / pass | pass; `updateTime` preconditions reject stale data (400) and a duplicate receipt (409) | pass |
| Firestore snapshot pushed | pass / pass | REST: impossible. Own gRPC `Listen` client: pass, 33 ms | pass, 137 ms |
| Merchant B denied (both databases) | pass / pass, see note | pass (401, 403, `PERMISSION_DENIED`) | pass |
| Network cut, writes queued, sent on reconnect | pass / pass | **no queue**: write fails at once | pass (listeners resumed in 1.6 to 1.7 s) |
| Listener resumes with changes missed while offline | not tested | pass, SSE 0.7 s, gRPC 4.7 s | pass |
| Emulator process stopped and restarted, queued writes sent | not tested | not tested | pass |
| Process killed offline, then restarted: Firestore cache and queued write kept | not tested | nothing to keep | pass |
| Same, RTDB, persistence **on** | not tested | nothing to keep | pass, 3 of 3 runs |
| Same, RTDB, persistence **off** | not tested | nothing to keep | **write lost** |
| Anonymous auth token accepted by both databases | sign-in only | pass | pass, but one early run was denied when writing straight after sign-in |

Latencies are single measurements on localhost. They show push, not performance.

### Key findings

1. **The existing Android sources ran unmodified under (c)** [observed]. Copied from this repository and run on the desktop
   JVM: `FirebaseSyncService`, `ChatService`, `ProductFirestoreService`, `SellerRealtimeRecovery`,
   `MerchantStatusRepositoryImpl`, `FirebaseOutboxTransport`, `ConditionalProtocol` and the domain models. Applied, duplicate
   and conflicting outbox deliveries all gave the expected result. Caveats: `FirebaseSyncService` has an **unused**
   `import androidx.work.await` that must be deleted (first runs used a stub, the final run removed the line: 18 of 18 checks
   passed). `AppNumberFormat` and the outbox payload/transport declarations (taken from files that also use Room) were
   replaced by small stand-ins.
2. **One source for both platforms compiles** [observed]. A KMP module (AGP 9.5.2 KMP library plugin) with these files in
   `jvmShared` compiled for Android against BoM 35.2.0 and for desktop against java-sdk 0.8.6. Compiled only; the Android
   output was not run.
3. **RTDB disk persistence is officially unsupported on the JVM** (the README says to call `setPersistenceEnabled(false)`),
   although it worked in all three runs. Treat it as a bonus, not a guarantee.
4. **GitLive 3.0.0 reports a denied RTDB listener as `CancellationException`** (cause: `DatabaseException`) [observed]; 2.8.0
   passes the `DatabaseException`. `recoverSellerRealtime` rethrows cancellation, so with (a) 3.0.0 a revoked merchant's listener
   would stop with no log and no error. The GitLive API would need our own unwrapping.
5. **After `useEmulator`, a later `FirebaseDatabase.getInstance()` returned a second instance that ignored the emulator**
   [observed]. In the first runs that instance tried the non-existent `demo-spike` database host on `firebaseio.com` and was
   refused; no project data was involved. Contract tests must put the emulator address in `setDatabaseUrl(...)`.
6. RTDB queries fail without `.indexOn`, the same way for the SDK `get()` and REST [observed]. The deployed rules must
   already index `transactionId` and `cashBoxId`, or those calls fail on Android today too.

## Comparison

| Criterion | (a) GitLive KMP API | (b) REST + own gRPC Listen | (c) java-sdk, desktop only |
|---|---|---|---|
| Auth flow | none needed; SDK auth available | none needed; Identity Toolkit by hand | none needed; SDK auth available (REST-based port, partial) |
| Realtime listeners | built in | SSE is simple; Firestore Listen is ours to write and maintain | built in |
| Offline behaviour | SDK queue and Firestore cache | none; everything must go through Room and an outbox | SDK queue and Firestore cache; RTDB disk queue unofficial |
| Security rules | enforced | enforced | enforced |
| Merchant isolation | path-based, as today | path-based, but every path is rewritten by hand | path-based, **same code as Android** |
| Effect on Android | all remote code rewritten on a new API; the wrapper is built against BoM 34.18.0, the app pins 35.2.0 | none | none, apart from moving files |
| Maintenance | community wrapper **and** port | about 100 dense spike lines before error handling, resume edge cases, encoding and tests | community port only, desktop only |
| If the library dies | rewrite on both platforms | not applicable | swap the desktop side for (b) |

## Recommendation

**Choose (c): `dev.gitlive:firebase-java-sdk` in `desktopMain` only, with the current Firebase implementations shared through
`jvmShared`.** It keeps the outbox protocol, paths and field maps identical on both platforms, and leaves the Android SDK
unchanged. Keep (b) as the documented fallback: the remote interfaces in `commonMain` (K4.1) must not expose
`com.google.firebase.*` types, so the desktop side can be replaced alone.

Conditions to attach to an approval:

1. Pin 0.8.6 exactly, and upgrade only when the contract tests pass.
2. Do not rely on the RTDB disk queue on desktop for money or customer data. Un-awaited writes must become awaited, with
   the SYNCED mark set only after the server confirms, and pending rows retried. This changes shared code, so it is its own task with tests.
3. A Windows run of the spike checks (including the killed-while-offline test) passes before K4.3 starts.

**Condition 3 met (2026-12-22):** the checks are now contract tests of the app's own classes
(`:shared:core-remote:firebaseContractTest`, 7 tests) and passed on Linux and in the Windows CI job `Firebase contract (Windows)`
(commit `3108c8e`), against the emulators with test rules. Not covered: a physical shop PC, a real project, App Check, a proxy.

## Risks

| Risk | Mitigation |
|---|---|
| Alpha library, volunteer maintained | exact pin, contract tests, (b) as fallback, desktop only |
| The port is one major version behind Android's SDK, so behaviour can drift | the same contract tests run on both targets |
| Windows: file locking, `%APPDATA%` paths, packaging with `jpackage`, native SQLite | **not verified**; the sqlite-jdbc jar does contain a Windows x86_64 DLL [observed]. Check in K1.5/K4.3 |
| The jar also contains `android.*` and `androidx.*` classes | never put it on an Android classpath; check for clashes with Compose Desktop and Room KMP: **not verified** |
| [App Check](https://firebase.google.com/docs/app-check) enforcement rejects clients without a valid attestation | affects **every** option; the owner must confirm the setting |
| An API key restricted to the Android package would refuse a desktop client | affects every option for Firestore; may need a separately registered app and key |
| The anonymous model means anyone who learns an activation code can read and write that merchant's data | exists today and is unchanged by this decision; a desktop build makes the paths easier to inspect. Needs rules or auth work, outside K1.3 |
| Proxy or firewall on shop PCs blocking WebSocket or gRPC | not verified |

## Consequences for K4

- **K4.1**: interfaces in `commonMain` without Firebase types (today `fetchMerchantActivationData` returns a `DataSnapshot`).
- **K4.2**: move the implementations to **`jvmShared`** instead of `androidMain`; Google's SDK stays in `androidMain`, java-sdk in
  `desktopMain`. Remove the unused `androidx.work.await` import. This changes the plan's wording and needs this ADR accepted.
- **K4.3**: mostly start-up work: `FirebasePlatform` with persistent folders under `%APPDATA%\SalesManager` (the default is the temp
  folder), `FirebaseOptions` from build configuration, not a committed `google-services.json`. Then contract tests per service.
- **K4.3.5 (outbox)**: the RTDB phase reads and rewrites the whole merchant node, as on Android. Not a desktop problem, but the cost grows with the data.
- **K4.4**: `MerchantIsolationTest` can cover one shared implementation. Add emulator tests with the **real** rules.
- **CI**: the emulator needs a JDK: firebase-tools 15.0.0 ran on Java 21, 16.0.1 refused anything below Java 25 [observed].
- **`:admin`**: unaffected. Its email and password sign-in is listed as supported by java-sdk [docs]; not tested.

## Inputs required from the owner

1. ~~**Decision:** approve (c) with the three conditions, or choose (a) or (b).~~ Done: (c) approved.
2. The **rules text** of the Realtime Database and of Firestore (Rules tab of each), including the `.indexOn` entries.
3. **How are `merchants/{id}` documents keyed in Firestore?** The seller writes to `merchants/{activationCode}/...`, but the admin app
   creates merchants with `add()` (an automatic id, `MerchantAdminService.kt`), and `FirestoreMigrationHelper` lists ids of both
   20 and 8 characters. Is a document id always the activation code, never, or mixed?
4. Is **App Check** enforced on the Realtime Database or Firestore?
5. Is the Firebase **API key restricted** to the Android app, and may a separate app and key be registered for the desktop?

### Owner inputs received (2026-12-22)

Inputs 2 to 5 were answered in the working session. Console settings are deliberately not recorded in this public repository.

**Merchant keying, as the current code does it** [code], which desktop follows unchanged:

- Merchant data (RTDB `merchants/`, `activation_codes/`, `subscription_requests/`; Firestore products, units, stock movements,
  invoice items) is keyed by the **activation code**.
- The merchant profile document in Firestore has an **automatic id** and an `activationCode` field (`MerchantAdminService.addMerchant`).
  The owner reports that no profile document id equals its code.

## Appendix: essential spike code

The spike was a separate, uncommitted Gradle build.

**(c) start-up on the desktop JVM**

```kotlin
FirebasePlatform.initializeFirebasePlatform(object : FirebasePlatform() {
    private val values = ConcurrentHashMap<String, String>()          // production: a persistent store
    override fun store(key: String, value: String) { values[key] = value }
    override fun retrieve(key: String) = values[key]
    override fun clear(key: String) { values.remove(key) }
    override fun log(msg: String) = Unit
    override fun getDatabasePath(name: String) = File(dataDir, name)  // default is the temp folder
    override fun getFilesDir() = File(dataDir, "files")
})
Firebase.initialize(Application(), FirebaseOptions.Builder()
    .setProjectId("demo-spike").setApplicationId("1:1:android:1").setApiKey("fake-key")
    .setDatabaseUrl("http://127.0.0.1:19100?ns=demo-spike-default-rtdb")  // finding 5
    .build())
FirebaseFirestore.getInstance().useEmulator("127.0.0.1", 18180)

// then the unmodified app classes
FirebaseSyncService().validateCodeDetailed("CODE-A")
FirebaseOutboxTransport().deliver(event)
```

**(c) one source, two SDKs**

```kotlin
val jvmShared by creating { dependsOn(commonMain.get()) }
androidMain { dependsOn(jvmShared); dependencies {
    implementation(project.dependencies.platform("com.google.firebase:firebase-bom:35.2.0"))
    implementation("com.google.firebase:firebase-database")
    implementation("com.google.firebase:firebase-firestore")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0") } }
val desktopMain by getting { dependsOn(jvmShared); dependencies {
    implementation("dev.gitlive:firebase-java-sdk:0.8.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0") { isTransitive = false } } }
```

**(b) RTDB conditional write**

```kotlin
val (body, etag) = http.send(Request.Builder().url(url(path)).header("X-Firebase-ETag", "true").build())
val next = decide(JsonParser.parseString(body)) ?: return false       // abort
try {
    http.send(Request.Builder().url(url(path)).header("if-match", etag!!).put(next.toString().toRequestBody(JSON)).build())
} catch (e: HttpError) { if (e.code != 412) throw e /* else read again and retry */ }
```

**(b) Firestore commit preconditions**

```json
{"writes":[
  {"update":{"name":".../units/u1","fields":{"quantityInStock":{"doubleValue":9.0}}},
   "updateMask":{"fieldPaths":["quantityInStock"]}, "currentDocument":{"updateTime":"<read value>"}},
  {"update":{"name":".../_sale_events/e1","fields":{"revision":{"integerValue":"1"}}}, "currentDocument":{"exists":false}}
]}
```

**Isolation rule used in the spike (test only, not a proposal for the owner's rules)**

```json
"merchants": { "$code": {
  ".read":  "root.child('activation_codes').child($code).child('status').val() === 'ACTIVE'",
  ".write": "root.child('activation_codes').child($code).child('status').val() === 'ACTIVE'" } }
```

### Sources

- firebase-java-sdk README (status, versions, limitations): <https://github.com/GitLiveApp/firebase-java-sdk>
- firebase-kotlin-sdk README: <https://github.com/GitLiveApp/firebase-kotlin-sdk>
- RTDB REST streaming: <https://firebase.google.com/docs/database/rest/retrieve-data>
- RTDB REST conditional requests (ETag, 412): <https://firebase.google.com/docs/database/rest/save-data>
- Firestore REST (service account tokens bypass rules): <https://firebase.google.com/docs/firestore/use-rest-api>
- Firestore RPC reference (`Listen`): <https://firebase.google.com/docs/firestore/reference/rpc/google.firestore.v1>
- App Check: <https://firebase.google.com/docs/app-check>; API keys: <https://firebase.google.com/docs/projects/api-keys>
