# The random shop

`testing/random-shop/RandomShop.kt` plays a shop: thousands of random sales, changes, returns, collected debts,
corrections and refused requests, made with the application's own data layer (`sellerDataModule`). Next to it the test
keeps a book that knows only the rules below and nothing of the application's code. Both have to come to the same money,
stock and debts. One file is compiled for Windows and for Android, so both are measured with the same rule.

## The rules of the book

| Action | Money | Stock | Debt |
|---|---|---|---|
| Sale, paid | + amount in the box of the payment method | − quantity of every line | — |
| Sale, not paid | — | − quantity of every line | + amount |
| Change of a sale | the old sale is taken back, the new one is entered | the same | the same |
| Return | − refund, when the sale is paid | + quantity | − refund, when the sale is not paid |
| Debt collected | + what is left of the sale | — | − what is left |
| Sale removed | − what is left, when it is paid | + what was not given back | − what is left, when it is not paid |
| Stock counted, money counted | the box is what was counted | the counted difference | — |
| Product removed | — | its units are gone; later returns do not bring them back | — |
| Customer removed | — | — | their sales stay, as sales of a visitor |
| The same request again | nothing | nothing | nothing |
| A wrong request | refused, and nothing is left behind | the same | the same |

After every step the boxes and the stock are compared. After every 200 steps and at the end also: every sale with its
status, its lines, both ledgers (each stock movement adds up, one box movement ends at the balance), the debt on the home
page, the debt by age and the value of the stock in the reports. Money may differ by less than half an agora.

## Where it runs

| Test | What it adds |
|---|---|
| `:desktopApp:test` `RandomShopTest` | 4 seeds × 1500 steps without a server |
| `:shared:core-remote:firebaseContractTest` `TwoDevicesContractTest` | 2 seeds × 125 steps against the Firebase emulators with a connection that breaks. Everything has to reach the server, and a second device that signs in has to show the same shop |
| `:salesmanager:connectedDebugAndroidTest` `RandomShopDeviceTest` | the same shop on an Android device, with Android's own SQLite |

More of it on the computer:

```bash
RANDOM_SHOP_STEPS=5000 RANDOM_SHOP_SEEDS=11,12 ./gradlew :desktopApp:test --tests '*RandomShopTest*' --no-configuration-cache --rerun
```

`--no-configuration-cache` is needed because Gradle otherwise keeps the values of the first run. A failure names the seed
and the step, and the same seed gives the same shop again.

## What it does not cover

- Two devices that change the same account at the same time. See "Two devices" in `progress.md`.
- The list of old stock movements, which stays on the device that made them.
