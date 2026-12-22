# Billing app

Spring Boot 3.2 (Maven, Thymeleaf, Spring Data JPA, H2, Java 21).

## Project map
Java root: `src/main/java/com/example/billing/`
- `controller/OrderController.java`: all routes and business logic
- `config/SecurityConfig.java`: protected routes and the in-memory user
- `model/`: `Order` (table `customer_order`), `OrderItem`, `Customer`, `Particular` (product and price), `ParticularListWrapper`
- `repository/`: `OrderRepository`, `CustomerOrderRepository` (customer sales, also on `Order`), `OrderItemRepository` (item sales), `CustomerRepository`, `ParticularRepository`
- `sql/insert.sql`: sample data

Templates in `src/main/resources/templates/`:
| Route | Template |
|---|---|
| `/` | `home.html` |
| `/order-form`, POST `/submit`, `/get-old-due` | `order-form.html` |
| `/view-order`, `/fetch-orders` | `view-order.html` |
| `/customers/new`, POST `/customers/save` | `add-customer.html` |
| `/items/new`, POST `/items` | `add-item.html` |
| `/particulars`, POST `/particulars/update` | `particulars-list.html` |
| `/customer-sales` | `customer-sales.html` |
| `/particular-sales` | `particular-sales.html` |
| `/login` | `login.html` |

Config: `src/main/resources/application.properties`.

## Working rules
- Go straight to the files in the map and read only what you need.
- A new protected route must also be added to `SecurityConfig`.
- Never edit `data/`, `target/` or `.idea/`.
- Compile check (`mvn` is not on PATH):
  `"/Applications/IntelliJ IDEA CE.app/Contents/plugins/maven/lib/maven3/bin/mvn" -q compile`
