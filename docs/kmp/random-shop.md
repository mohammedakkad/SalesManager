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
| `:shared:core-remote:firebaseContractTest` `ManyDevicesContractTest` | 2 seeds × 60 steps on three devices at the same time, with connections that break and applications that are closed and started again. In the end all show the same shop, the boxes and the stock follow from the sales in it, and every sale is one that a device wrote |
| `:salesmanager:connectedDebugAndroidTest` `RandomShopDeviceTest` | the same shop on an Android device, with Android's own SQLite |
| `:desktopApp:test` `LargeShopTest` | 20,000 sales, 2,000 products and 3,000 customers: how long a sale, a backup and every page take, with a limit for each |

## The whole application, used at random

The shop above calls the data layer. These use the pages, and afterwards the books of the shop still have to add up.

| Test | What it does |
|---|---|
| `:desktopApp:test` `RandomClicksTest` | clicks, texts, shortcuts and scans on all pages in a window, on a phone and on a phone held sideways; 250 for each (`RANDOM_CLICKS`, `RANDOM_CLICKS_SEED`) |
| `scripts/device-random-taps.sh` | 4 × 2,500 events of Android's own `monkey` on the release build, on the emulators of "Seller R8 smoke" |
| `scripts/desktop-random-clicks.ps1` | 3 × 700 mouse and keyboard actions in the program that the MSI installed, on Windows |

The last two have no connection to the server: the script switches the network of the emulator off, and a firewall rule
blocks the program on Windows. They open `testing/random-shop/shop.db.gz`, a shop that `RandomShopTest` made:

```bash
RANDOM_SHOP_SAVE=/tmp/shop.db RANDOM_SHOP_STEPS=200 RANDOM_SHOP_SEEDS=33 ./gradlew :desktopApp:test --tests '*RandomShopTest*' --no-configuration-cache --rerun
```

`scripts/random-shop-app-data.py make DIR` turns it into the files of a signed-in application, and `check DB` adds the
books up again. When the database gets a new version, the file may stay: the application migrates it like a merchant's.

More of it on the computer:

```bash
RANDOM_SHOP_STEPS=5000 RANDOM_SHOP_SEEDS=11,12 ./gradlew :desktopApp:test --tests '*RandomShopTest*' --no-configuration-cache --rerun
```

`--no-configuration-cache` is needed because Gradle otherwise keeps the values of the first run. A failure names the seed
and the step, and the same seed gives the same shop again.

Three devices for longer, against the emulators. Here the same seed makes the same decisions, but which device comes first is
different every time, so a failure may need several runs to appear again:

```bash
MANY_DEVICES_SEEDS=3,4,5 MANY_DEVICES_STEPS=80 firebase emulators:exec --project demo-contract --config shared/core-remote/emulator/firebase.json "./gradlew :shared:core-remote:firebaseContractTest --tests '*ManyDevicesContractTest*' --no-configuration-cache"
```

## What it does not cover

- A connection that breaks while a sale is being sent from several devices. The test avoids it because a box can then count a sale
  twice, see "Two devices" in `progress.md`. `MANY_DEVICES_BREAK=anywhere` breaks it there as well.
- The list of old stock movements, which stays on the device that made them.
