# Billing app

Spring Boot 3.2 (Maven, Thymeleaf, Spring Data JPA, H2, Java 21).

## Project map
Java root: `src/main/java/com/example/billing/`
- `controller/`: `Home`, `Order`, `Customer`, `Particular`, `Report` controllers (routes only)
- `service/`: `OrderService` (billing rules), `ParticularService` (item rules), `CustomerService` (customer rules; orders match by name), `ReportService`, `DailyOrderService` (D.O), `StockService` (P.D leftover), `BillCorrectionService` (edit/cancel a bill), `InvalidOrderException`
- `repository/`: `OrderRepository`, `OrderItemRepository`, `CustomerRepository`, `ParticularRepository`
- `model/`: entities `Order` (table `customer_order`), `OrderItem`, `Customer`, `Particular` (product and price)
- `dto/`: `CustomerSales`, `ParticularSales`, `ParticularForm`
- Café (separate from the factory): `CafeController` (`/cafe/menu`, `/cafe/setup`, templates `cafe/`), `CafeService`, entities `CafeMenuItem`, `CafeTable`, `CafeSetting`; orders and billing: `CafeBillController` (`/cafe/tables`, `/cafe/bill/**`), `CafeBillService`, `CafeBill`, `CafeBillItem`; `CafeReportController` (`/cafe/bills`, `/cafe/sales`), `CafeReportService`. Café bills are cancelled, never deleted, except by Clean Up (`CafeCleanUpService`; stock history it removes is carried forward as `CARRIED`); counted stock: entered on `/cafe/menu` beside the items (with the Stock screen; `/cafe/stock` alone is for users without Menu), `CafeStockController`, `CafeStockService` (ordering takes stock; a counted item with none left cannot be ordered); screens under `/cafe` show under the Café heading
- Expenses and Day Closing (café and snacks each, `model/Counter`): `CashController` (`/cafe|snacks` + `/expenses`, `/day-close`, templates `cash/`), `ExpenseService`, `DayCloseService`, entities `Expense`, `DayClose`; a closed day keeps its saved figures and takes no expense changes; only the owner reopens it. Clean Up does not touch them
- Café menu items have an optional barcode (on `/cafe/menu`; "Scan or search" on the order screen). A variation can say what it takes from stock, `Box:200/6` (`CafeBillItem.getHolds()`; `stockTaken` is in stock units, not lines)
- Café items can be sold by weight, volume, piece, packet or bag like snacks (`CafeMenuItem.unit`/`ways`, `SaleUnit`, `SnackWay` in its own table; `fragments/sold-by.html`): price and stock per that unit, quantities in pieces, g or ml (`CafeBillItem.unit`; `getCount()` for item counts); such an item has no variations or add-ons, and a weighed line is removed or split only as a whole
- Café orders also: variations and add-ons (`dto/MenuOption`, typed on the menu as `Half:60, Full:100`), kitchen note per line, move, join and split orders (a split bill has no table), part cash payment (`CafeBill.getPaidBy()` is what sales by payment add up); low-stock level per café and snacks item (`lowAt`)
- Stock correction (café and snacks): "Actual count" in Inventory saves an `ADJUSTED` entry (difference, who, note), apart from received and wasted; listed in the stock report
- Customers of café and snacks (by phone, not the factory's `Customer`): `CustomerAccountController` (`/cafe|snacks/customers`), `CustomerAccountService` (pay later, reward points, WhatsApp link; café and snacks each keep their own customers, points, dues and settings, the owner's alone), `model/CustomerBill`; balances and points come from the bills, so Clean Up keeps pay-later bills and carries points (`CarriedPoints`)
- Factory production: `ProductionController` (`/production` material calculator, saves nothing, `/production/recipes`; menu Material Calculator), Inventory of raw material (`/production/materials`, `Screen.INVENTORY`, sold with `PRODUCTION`; templates `production/`), `ProductionService`, entities `Recipe`, `ProductionBatch` (a day's pieces and the material they took), `RawMaterial`, `RawMaterialEntry`; stock changes only by what is entered as received, issued (`USED`) or wastage; `ProductionBatch` rows are only old data; issued and left are valued at the average purchase price
- Factory sales and payments: `ReportController` (`/sales-summary`, `/customer-sales`, `/particular-sales`, `/trends`), `FactorySalesService`; `PaymentController` (`/receive-payment`, `OrderService.receivePayment`): a payment is an order with no items and `paid` above zero (`Order.isPayment()`); a customer owes the `oldDue` of their latest entry
- Summary cards and donut charts of all three sections: `SalesOverviews`, `dto/SalesOverview`, `fragments/overview.html`
- Café, snacks and factory are separate modules: each is sold on its own, so their data and figures are never mixed or added together
- Profit & Loss (one module at a time; `/profit-loss`, `Screen.PROFIT_LOSS`: sold on its own, owner only, not in menus or roles): `ProfitController`, `ProfitService`; factory expenses are `Counter.FACTORY` at `/expenses` (no day closing); an expense of type `Stock purchase` counts as cost of goods
- Attendance (each section its own, never mixed): `AttendanceController` (`/attendance`, `/cafe|snacks/attendance`, with `/report` (month, or April to March) and `/employees`; templates `attendance/`), `AttendanceService`, entities `Employee`, `Attendance`, `Holiday` (per section, owner only: `/attendance/holidays` or the tick on the day; unmarked shows HO); weekly off is a mark; no times or salary; staff mark today, only the owner a past day; an employee who leaves gets a leaving date, never deleted; Clean Up does not touch them
- Attendance has four tabs: Today, Salary, Report, Setup (Employees, Set rules for all, Holidays; `fragments/attendance-tabs.html`); one person's details and pay are on `/attendance/employees/{id}`
- Salary (owner only): `SalaryController` (`/attendance/pay-rules`, `/attendance/salary`, per section), `SalaryService`, entities `PayRule` (tick = that kind of day is paid), `StaffMoney` (money taken, all cut that month), `Advance` (cut by the amount chosen when paying, instalment proposed), `SalaryPayment` (a paid month, fixed; balance carried). Optional PF, ESI, insurance (typed amounts, no rates built in) and gratuity estimate: `BenefitService`, `BenefitRule`, `BenefitDeposit` (paying in is the expense). Report → Staff cost (`/attendance/report/staff-cost`, owner, `StaffCostService`) reads Expenses, so it agrees with Profit & Loss. Monthly pay is shared over the month's days. Money given is a `Wages` expense, removed or undone only from Salary
- Factory Setup: `FactorySetupController` (`/setup`, `admin/factory-setup.html`), `FactorySettingService` (company details, GSTIN and heading on factory bills; the bill is `order/order-details.html`, styled by `fragments/receipt.html`); its menu also holds the Customers and Items tabs
- Snacks (separate from factory and café): `SnackController` (`/snacks/billing`, `/snacks/items` = Inventory, its Edit all table `/snacks/items/edit`, `/snacks/sales`, `/snacks/setup`, templates `snacks/`), `SnackBillService` (cart in the session, bill and stock on payment), `SnackItemService` (barcodes, stock, bill details), online orders (Swiggy, Zomato and any the shop adds, with order number; `model/Partners`, added and switched in each Setup; a bill with a `partnerOrderNo` is an online one) for café and snacks; `model/SaleUnit` (piece, weight or volume: quantities are pieces, g or ml, price per piece, kg or L), entities `SnackItem`, `SnackBill`, `SnackBillItem`, `SnackStockEntry`, `SnackSetting`
- Snacks Setup "Keep stock count" (on by default; `SnackItemService.stockCounted()`): off, anything is billed, no stock shows and bills take none (`SnackBillItem.isFromStock()`, so cancel and correct leave stock alone)
- "Sold by: None" makes a snacks item with no fixed price (`SnackItem.isOpenPrice()`, e.g. Tiffin): the price is typed at billing, each price is its own cart line (`SnackBillService.openKey`), and it has no stock
- A snacks item can be sold in several ways (`model/SnackWay`: piece, packet or bag, each with how much it `holds`, its price and partner prices) beside one of kg/g/litre/ml; one stock, in `SnackItem.unit`. In a cart and in `quantity|`/`amount|` fields another way is a key below zero (`SnackBillService.wayKey`); a bill line keeps `holds`, so use `stockUsed()` for stock and `getReportName()` in totals
- Café and snacks items have an optional `model/FoodType` (veg by default, non-veg, egg, vegan, Jain; a new one is also a line in `.food-*` in app.css), shown as a mark with `fragments/food.html`
- UPI QR: `service/Upi` (ZXing, drawn offline; `upiId` in each section's Setup, `fragments/upi.html`), on billing and on bills still to be paid. Snacks billing can hold bills (`service/HeldBills`, kept in the session).
- Swiggy and Zomato orders: the popup takes the order number and the partner's amount (`orderAmount`; lines are made to add up to it, `service/OnlineAmounts`). Without items the order is saved as a pending bill (`isPending()`, counted in sales at once, stock not yet reduced) and filled later (or, in snacks, closed with "No items needed", which takes no stock: `SnackBill.isWithoutItems()` stays true, `isPending()` not) (`/snacks/billing/online/{id}`, `/cafe/tables/online/{id}`, `cafe/online-items.html`, `fragments/online.html`)\n- Partner rates (café and snacks): `model/PartnerRates` on each item (price, café variations and add-ons; empty = shop price), typed in Inventory or filled by percent; the channel (Counter or a partner) is picked before billing (snacks: session; café takeaway: `CafeBill.channel`), no discount or points there; `dto/ChannelSales` on the sales summaries
- Parcel charge: a fixed amount per bill set in each of café and snacks Setup, ticked on billing (on for café takeaway); discount and points do not apply to it, GST shares it as the food
- Café and snacks bills keep an optional customer name and phone (`dto/BillCustomer`, `fragments/customer.html`), and an optional discount in % or rupees (`dto/Discount`; `getTotal()` is after discount, `getSubtotal()` before)
- Shared by café and snacks: `StockLedger`, `SalesExportService` (Download on their Sales tabs), `SalesTrends`, `CafeTax.inside`, `TrendPeriod`, templates `cafe/trends.html`, `cafe/stock-report.html`, `fragments/payment.html`, `fragments/receipt.html` (the printed bill; Setup picks Tax Invoice or Bill of Supply, which prints no GST lines; paper size in `static/css/receipt.css`), `fragments/receipt-script.html`
- Download for users: `packaging/build-zips.sh` makes `dist/` zips (Windows, Mac) with Java and Start files; those pass `--app.desktop=true`, which runs `launch/DesktopStart` and `launch/DataFolder` (asks for the data folder once, daily backup)
- Selling to shops: `licence/` (`Features` hides and blocks unbought screens, for the owner too; no licence built in = all; `LicenceTool`; `Brand` = shop name, logo, section names, data folder: use `${@brand...}` in templates, never a shop name); Tribeni is a shop like any other: `licences/tribenibakery.licence` and `.jpg`, in Git. Without a licence the app is the neutral "Shop Billing", `packaging/licence.sh`, `packaging/build-zips.sh licences/<shop>.licence`; a new `Screen` needs adding to `LicenceTool.NEEDS` if it depends on another. Options inside a screen are sold too (`model/Extra`; a licence lists those left out as `NO_<name>`, so old licences keep all): hide them with `extras.contains(...)` and block their routes in `config/ExtraConfig`. Private key stays in `~/.billing-licence/`
- `packaging/Shop Window.command` (`ShopWindow.java`, not part of the app) makes a shop's licence and zips by clicking
- First run: no owner login until chosen at `/first-run` (this computer only); tests preset it with `app.owner-password`
- Java Flyway migrations are in `src/main/java/db/migration/`
- `config/SecurityConfig.java`: public routes and per-screen access; `model/Screen` lists screens and their routes; logins and roles in `service/AccessService` (`/users`, owner only); a role is given whole menus (`AccessService.menus`, `dto/MenuChoice`)

Templates in `src/main/resources/templates/`:
| Route | Template |
|---|---|
| `/`, `/login` | `home.html`, `login.html` |
| `/order-form`, POST `/submit`, `/get-old-due` | `order/order-form.html` |
| `/view-order`, `/fetch-orders` | `order/view-order.html` |
| `/daily-orders` (D.O), `/daily-totals` (P.D), tables `orders` and `daily_totals` | `daily/*.html` |
| `/customers`, POST `/customers/update` | `customer/customer-list.html` |
| `/opening-balance`, POST `/opening-balance/update` | `customer/opening-balance.html` |
| `/particulars`, POST `/particulars/update` | `particular/particulars-list.html` |
| `/customer-sales` | `report/customer-sales.html` |
| `/particular-sales` | `report/particular-sales.html` |
| `/trends` | `report/trends.html` |
| `/clean` | `admin/clean-up.html` |
| `/view-order-details/{id}` | `order/order-details.html` |
| `/download-customer-sales`, `/download-particular-sales` | Excel, `ExcelService` |

Config: `src/main/resources/application.properties` (client database at `C:/TRIBENI/mydb`). On a Mac run with `--spring.profiles.active=mac` to use `./data`. Sample data: `src/main/resources/db/sample-data.sql`.
Tests: `src/test/java/com/example/billing/` (in-memory H2).

## Working rules
- Go straight to the files in the map and read only what you need.
- A new route belongs to a `Screen`, or only the owner can open it; list public ones in `SecurityConfig`.
- Never edit `data/`, `target/` or `.idea/`.
- Business rules go in `service/`; add or update tests with every change.
- Run tests (`mvn` is not on PATH):
  `"/Applications/IntelliJ IDEA CE.app/Contents/plugins/maven/lib/maven3/bin/mvn" -q test`
