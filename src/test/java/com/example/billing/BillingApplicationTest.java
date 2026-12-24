package com.example.billing;

import com.example.billing.model.AppUser;
import com.example.billing.model.Screen;
import com.example.billing.service.AccessService;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import com.example.billing.dto.ProductionRow;
import com.example.billing.service.StockService;
import com.example.billing.model.Customer;
import com.example.billing.model.Particular;
import com.example.billing.repository.CustomerRepository;
import com.example.billing.repository.OrderRepository;
import com.example.billing.repository.ParticularRepository;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;

/** Starts the whole application to check login rules, pages and queries. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BillingApplicationTest {

    @Autowired
    private AccessService accessService;

    @Autowired
    private StockService stockService;

    @Autowired
    private MockMvc mvc;
    // the in-memory test database cannot be backed up
    @MockBean
    private com.example.billing.service.BackupService backupService;
    @Autowired
    private CustomerRepository customerRepository;
    @Autowired
    private ParticularRepository particularRepository;
    @Autowired
    private OrderRepository orderRepository;

    @Test
    void onlyHomeAndLoginArePublic() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk());
        mvc.perform(get("/login")).andExpect(status().isOk());
        for (String url : new String[]{"/order-form", "/view-order", "/customer-sales", "/get-old-due?name=x"}) {
            mvc.perform(get(url)).andExpect(status().is3xxRedirection());
        }
        mvc.perform(post("/submit")).andExpect(status().is3xxRedirection());
        assertEquals(0, orderRepository.count());
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void everyPageRenders() throws Exception {
        for (String url : new String[]{"/order-form", "/view-order", "/success", "/customers", "/opening-balance", "/daily-orders", "/daily-totals", "/clean", "/clean?startDate=2026-01-01&endDate=2026-12-31",
                "/particulars", "/customer-sales", "/particular-sales", "/trends", "/trends?month=2026-01",
                "/trends?view=customers", "/trends?view=items",
                "/trends?view=items&month=2026-01"}) {
            mvc.perform(get(url)).andExpect(status().isOk());
        }
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void savesAnOrderAndShowsItInTheReports() throws Exception {
        Customer customer = new Customer();
        customer.setName("Asha");
        customerRepository.save(customer);
        particularRepository.save(new Particular("Bread", new BigDecimal("50.00")));
        String today = LocalDate.now().toString();

        mvc.perform(post("/submit").param("name", "Asha").param("date", today).param("paid", "20")
                        .param("items[0].particular", "Bread").param("items[0].quantity", "2"))
                .andExpect(redirectedUrlPattern("/view-order-details/*?print=true"));

        mvc.perform(get("/fetch-orders").param("name", "Asha"))
                .andExpect(content().string(containsString("<td>80.00</td>")));
        mvc.perform(get("/view-order").param("view", "date"))
                .andExpect(content().string(containsString("<td>Asha</td>")))
                .andExpect(content().string(containsString("Total (1 bills)")));
        String earlier = LocalDate.now().minusDays(9).toString();
        mvc.perform(get("/view-order").param("view", "date").param("from", earlier).param("to", earlier))
                .andExpect(content().string(containsString("No Records")));
        mvc.perform(get("/customer-sales").param("startDate", today).param("endDate", today))
                .andExpect(content().string(containsString("100.00")));
        mvc.perform(get("/particular-sales"))
                .andExpect(content().string(containsString("Bread")));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void removesEditsAndAddsItemsInOneSave() throws Exception {
        Long bread = particularRepository.save(new Particular("Bread", new BigDecimal("50"))).getId();
        Long rusk = particularRepository.save(new Particular("Rusk", new BigDecimal("20"))).getId();

        // Bread was removed, so its row number 0 is missing from the form
        mvc.perform(post("/particulars/update").param("confirmed", "true").param("removedIds", bread.toString())
                        .param("particulars[1].id", rusk.toString()).param("particulars[1].name", "Rusk")
                        .param("particulars[1].amount", "25")
                        .param("particulars[2].name", "Cake").param("particulars[2].amount", "100"))
                .andExpect(redirectedUrl("/particulars"));

        assertEquals(2, particularRepository.count());
        assertEquals(0, new BigDecimal("25").compareTo(particularRepository.findById(rusk).orElseThrow().getAmount()));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void renamingACustomerKeepsTheirOrdersAndDues() throws Exception {
        Customer customer = new Customer();
        customer.setName("Asha");
        Long id = customerRepository.save(customer).getId();
        particularRepository.save(new Particular("Bread", new BigDecimal("50")));
        mvc.perform(post("/submit").param("name", "Asha")
                .param("items[0].particular", "Bread").param("items[0].quantity", "2"));

        mvc.perform(post("/customers/update").param("confirmed", "true").param("customers[0].id", id.toString())
                        .param("customers[0].name", "Asha Devi").param("customers[0].phone", "12345")
                        .param("customers[1].name", "Ravi"))
                .andExpect(redirectedUrl("/customers"));

        assertEquals(2, customerRepository.count());
        assertEquals("12345", customerRepository.findById(id).orElseThrow().getPhone());
        assertEquals(0, new BigDecimal("100").compareTo(orderRepository.findOldDueByCustomerName("Asha Devi")));
        mvc.perform(get("/customers")).andExpect(content().string(containsString("100.00")));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void refusesDuplicateCustomerNamesAndRemovesCustomers() throws Exception {
        Customer customer = new Customer();
        customer.setName("Asha");
        Long id = customerRepository.save(customer).getId();

        mvc.perform(post("/customers/update").param("confirmed", "true").param("customers[0].id", id.toString())
                        .param("customers[0].name", "Asha").param("customers[1].name", "asha"))
                .andExpect(content().string(containsString("used more than once")));
        assertEquals(1, customerRepository.count());

        mvc.perform(post("/customers/update").param("confirmed", "true").param("removedIds", id.toString()))
                .andExpect(redirectedUrl("/customers"));
        assertEquals(0, customerRepository.count());
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void openingBalanceBecomesTheOldDueWithoutCountingAsASale() throws Exception {
        Customer customer = new Customer();
        customer.setName("Asha");
        String id = customerRepository.save(customer).getId().toString();

        mvc.perform(post("/opening-balance/update").param("rows[0].customerId", id).param("rows[0].amount", "250"))
                .andExpect(redirectedUrl("/opening-balance"));
        // unchanged and blank amounts add no entry
        mvc.perform(post("/opening-balance/update").param("rows[0].customerId", id).param("rows[0].amount", "250"));
        mvc.perform(post("/opening-balance/update").param("rows[0].customerId", id).param("rows[0].amount", ""));

        assertEquals(1, orderRepository.count());
        assertEquals(0, new BigDecimal("250").compareTo(orderRepository.findOldDueByCustomerName("Asha")));
        assertEquals(0, orderRepository.findCustomerSalesBetweenDates(LocalDate.now(), LocalDate.now()).size());
        mvc.perform(get("/opening-balance")).andExpect(content().string(containsString("250.00")));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void aTypedAmountIsChargedInsteadOfPriceTimesQuantity() throws Exception {
        Customer customer = new Customer();
        customer.setName("Asha");
        customerRepository.save(customer);
        particularRepository.save(new Particular("Bread", new BigDecimal("50")));

        mvc.perform(post("/submit").param("name", "Asha").param("items[0].particular", "Bread")
                .param("items[0].quantity", "2").param("items[0].customAmount", "90"));
        Long bill = orderRepository.findAll().get(0).getId();
        assertEquals(0, new BigDecimal("90").compareTo(orderRepository.findOldDueByCustomerName("Asha")));
        // the edit page keeps it
        mvc.perform(get("/edit-order/" + bill)).andExpect(content().string(containsString("data-typed=\"yes\"")));

        mvc.perform(post("/edit-order/" + bill).param("q|Bread", "3").param("a|Bread", "120").param("paid", "0"));
        assertEquals(0, new BigDecimal("120").compareTo(orderRepository.findOldDueByCustomerName("Asha")));
        // a negative amount changes nothing; none sent means price x quantity
        mvc.perform(post("/edit-order/" + bill).param("q|Bread", "3").param("a|Bread", "-1").param("paid", "0"));
        assertEquals(0, new BigDecimal("120").compareTo(orderRepository.findOldDueByCustomerName("Asha")));
        mvc.perform(post("/edit-order/" + bill).param("q|Bread", "3").param("paid", "0"));
        assertEquals(0, new BigDecimal("150").compareTo(orderRepository.findOldDueByCustomerName("Asha")));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void orderFormKeepsSharedStylesAwayFromThePrinter() throws Exception {
        mvc.perform(get("/order-form"))
                .andExpect(content().string(containsString("href=\"/css/app.css\" media=\"screen\"")));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void customerSalesKeepsThePickedDatesAndListsItems() throws Exception {
        Customer customer = new Customer();
        customer.setName("Asha");
        customerRepository.save(customer);
        particularRepository.save(new Particular("Bread", new BigDecimal("50")));
        order("Asha", "2026-05-01", "2");
        order("Asha", "2026-05-02", "3");
        order("Asha", "2026-06-01", "7"); // outside the range
        MockHttpSession session = new MockHttpSession();

        mvc.perform(get("/customer-sales").session(session).param("startDate", "2026-05-01").param("endDate", "2026-05-31"))
                .andExpect(content().string(containsString("<span>Bread</span><strong>5</strong>")));
        // coming back from the menu, without dates
        mvc.perform(get("/customer-sales").session(session))
                .andExpect(content().string(containsString("value=\"2026-05-01\"")))
                .andExpect(content().string(containsString("value=\"2026-05-31\"")));
        // Item Sales remembers its own dates and lists who took each item
        mvc.perform(get("/particular-sales").session(session).param("startDate", "2026-05-02").param("endDate", "2026-05-02"))
                .andExpect(content().string(containsString("<span>Asha</span><strong>3</strong>")));
        mvc.perform(get("/particular-sales").session(session))
                .andExpect(content().string(containsString("value=\"2026-05-02\"")));
        mvc.perform(get("/customer-sales").session(session))
                .andExpect(content().string(containsString("value=\"2026-05-01\"")));
        mvc.perform(get("/customer-sales").session(session).param("clear", "true"))
                .andExpect(content().string(not(containsString("value=\"2026-05-01\""))))
                // with nothing picked, the boxes show the last year
                .andExpect(content().string(containsString("value=\"" + LocalDate.now().minusYears(1) + "\"")))
                .andExpect(content().string(containsString("value=\"" + LocalDate.now() + "\"")))
                .andExpect(content().string(not(containsString("Clear dates"))));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void leftoverIsCarriedForwardAndTakenOffWhatIsToBeMade() throws Exception {
        Customer customer = new Customer();
        customer.setName("Asha");
        String c = customerRepository.save(customer).getId().toString();
        String i = particularRepository.save(new Particular("Bread", new BigDecimal("50"))).getId().toString();
        LocalDate first = LocalDate.of(2026, 5, 20);
        int[][] days = {{10, 7}, {8, 6}, {5, 0}, {5, 0}}; // ordered, billed
        for (int d = 0; d < days.length; d++) {
            String day = first.plusDays(d).toString();
            mvc.perform(post("/daily-orders/save").param("date", day).param("q|" + c + "|" + i, "" + days[d][0]));
            if (days[d][1] > 0) {
                order("Asha", day, "" + days[d][1]);
            }
        }

        assertRow(first, 0, 10, 10);
        assertRow(first.plusDays(1), 3, 8, 5);
        assertRow(first.plusDays(2), 2, 5, 3);
        assertRow(first.plusDays(3), 5, 5, 0);

        // billing during the day does not change the day's order, and a sale without an order only uses stock
        LocalDate last = first.plusDays(3);
        order("Asha", last.toString(), "5");
        order("Walk-in", last.toString(), "2");
        assertRow(last, 5, 5, 0);
        assertRow(last.plusDays(1), 0, 0, 0);

        // deleting old days keeps the leftover
        mvc.perform(post("/clean").param("confirmed", "true").param("startDate", first.toString()).param("endDate", first.plusDays(2).toString())
                .param("areas", "BILLS", "DAILY").param("keepBalances", "true"));
        assertRow(last, 5, 5, 0);

        // the user's own figure wins
        mvc.perform(post("/daily-totals/save").param("date", last.toString())
                .param("l|Bread", "1").param("ol|Bread", "5"));
        assertRow(last, 1, 5, 4);
        mvc.perform(get("/daily-totals").param("date", last.toString()))
                .andExpect(content().string(containsString("name=\"l|Bread\"")))
                .andExpect(content().string(containsString("<tfoot class=\"no-print\">")));
        mvc.perform(get("/daily-orders")).andExpect(content().string(containsString("class=\"column-total\"")));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void aCustomerMayTakeMoreThanOrderedWithoutReducingWhatOthersAreDue() throws Exception {
        Customer asha = new Customer();
        asha.setName("Asha");
        Customer ravi = new Customer();
        ravi.setName("Ravi");
        String a = customerRepository.save(asha).getId().toString();
        String r = customerRepository.save(ravi).getId().toString();
        String i = particularRepository.save(new Particular("Bread", new BigDecimal("50"))).getId().toString();
        LocalDate day = LocalDate.of(2026, 5, 1);
        mvc.perform(post("/daily-orders/save").param("date", day.toString())
                .param("q|" + a + "|" + i, "2").param("q|" + r + "|" + i, "4"));

        order("Asha", day.toString(), "3");

        assertEquals(1, orderRepository.count());
        assertEquals(0, dailyOrderService.pending("Asha", day).get("Bread"));
        assertEquals(4, dailyOrderService.totals(day).get("Bread"));
        assertRow(day, 0, 6, 6);
        assertRow(day.plusDays(1), 3, 0, 0);
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void editingAndCancellingABillCorrectsDuesPendingAndStock() throws Exception {
        Customer customer = new Customer();
        customer.setName("Asha");
        String c = customerRepository.save(customer).getId().toString();
        String i = particularRepository.save(new Particular("Bread", new BigDecimal("50"))).getId().toString();
        LocalDate day = LocalDate.of(2026, 5, 1);
        mvc.perform(post("/daily-orders/save").param("date", day.toString()).param("q|" + c + "|" + i, "10"));
        order("Asha", day.toString(), "8");                     // wrong: should have been 6
        order("Asha", day.plusDays(1).toString(), "1");         // a later bill carries the balance
        Long wrong = orderRepository.findByDateBetween(day, day).get(0).getId();
        assertDue("450");

        mvc.perform(post("/edit-order/" + wrong).param("q|Bread", "6").param("paid", "100"));
        assertDue("250");                                       // 6 + 1 breads, less 100 paid
        assertEquals(4, dailyOrderService.pending("Asha", day).get("Bread"));
        assertRow(day, 0, 10, 10);
        assertRow(day.plusDays(1), 4, 0, 0);
        mvc.perform(get("/edit-order/" + wrong)).andExpect(content().string(containsString("value=\"6\"")));
        mvc.perform(get("/view-order-details/" + wrong)).andExpect(content().string(containsString("/cancel-order/" + wrong)));

        mvc.perform(post("/cancel-order/" + wrong).param("confirmed", "true"));
        assertDue("50");
        assertEquals(1, orderRepository.count());
        assertEquals(10, dailyOrderService.pending("Asha", day).get("Bread"));
        assertEquals(10, dailyOrderService.totals(day).get("Bread"));
    }

    private void assertDue(String expected) {
        assertEquals(0, new BigDecimal(expected).compareTo(orderRepository.findOldDueByCustomerName("Asha")),
                () -> "due was " + orderRepository.findOldDueByCustomerName("Asha"));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void orderingSavesTheBillAndOpensItForPrinting() throws Exception {
        particularRepository.save(new Particular("Bread", new BigDecimal("50")));

        String next = mvc.perform(post("/submit").param("name", "Asha")
                        .param("items[0].particular", "Bread").param("items[0].quantity", "2"))
                .andReturn().getResponse().getRedirectedUrl();

        Long id = orderRepository.findByDateBetween(LocalDate.now(), LocalDate.now()).get(0).getId();
        assertEquals("/view-order-details/" + id + "?print=true", next);
        mvc.perform(get("/order-form")).andExpect(content().string(not(containsString("Print First"))));
    }

    private void assertRow(LocalDate date, int left, int order, int toMake) {
        ProductionRow row = stockService.plan(date).get(0);
        assertEquals(List.of(left, order, toMake), List.of(row.left(), row.order(), row.toMake()), date.toString());
    }

    @Test
    void theOwnerLoginIsCreatedAndOpensEverything() throws Exception {
        mvc.perform(formLogin().user("owner").password("Dubai@123")).andExpect(authenticated().withRoles("OWNER"));
        mvc.perform(formLogin().user("owner").password("wrong")).andExpect(unauthenticated());
    }

    @Test
    void aRoleOpensOnlyItsTickedScreens() throws Exception {
        accessService.saveRole(null, "Factory", List.of(Screen.DAILY_ORDERS, Screen.DAILY_TOTALS));
        accessService.addUser("ravi", "pass1", accessService.roles().get(0).getId());
        UserDetails ravi = accessService.loadUserByUsername("ravi");

        // the home page offers the same screens as the menu
        mvc.perform(get("/").with(user(ravi)))
                .andExpect(content().string(containsString("<strong>Production Demand</strong>")))
                .andExpect(content().string(not(containsString("<strong>Billing</strong>"))));
        mvc.perform(get("/").with(user("boss").roles("OWNER")))
                .andExpect(content().string(containsString("<strong>Billing</strong>")))
                .andExpect(content().string(containsString("<strong>Setup</strong>")));
        mvc.perform(get("/daily-orders").with(user(ravi))).andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/daily-totals\"")))
                .andExpect(content().string(not(containsString("href=\"/particulars\""))));
        for (String closed : List.of("/particulars", "/order-form", "/view-order", "/users", "/h2-console/")) {
            mvc.perform(get(closed).with(user(ravi))).andExpect(status().isForbidden());
        }
        mvc.perform(post("/users/add").with(user(ravi)).param("username", "x").param("password", "y"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void aRoleIsGivenWholeMenus() throws Exception {
        mvc.perform(post("/users/roles/save").param("name", "Counter").param("screen", "FACTORY_SETUP"));
        assertEquals(java.util.Set.of(Screen.FACTORY_SETUP, Screen.CUSTOMERS, Screen.OPENING_BALANCE, Screen.PRICE_LIST),
                java.util.Set.copyOf(accessService.roles().get(0).getScreens()));
        mvc.perform(get("/users"))
                .andExpect(content().string(containsString("company details, customers, balance due, items")));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void theOwnerManagesUsersButCannotBeRemoved() throws Exception {
        mvc.perform(post("/users/roles/save").param("name", "Retail").param("screen", "PRICE_LIST"));
        Long role = accessService.roles().get(0).getId();
        mvc.perform(post("/users/add").param("username", "shop").param("password", "s1").param("roleId", "" + role));
        mvc.perform(get("/users")).andExpect(content().string(containsString("Retail")))
                .andExpect(content().string(containsString("shop")));
        // a role in use stays
        mvc.perform(post("/users/roles/delete").param("confirmed", "true").param("id", "" + role));
        assertEquals(1, accessService.roles().size());

        Long owner = accessService.users().stream().filter(AppUser::isOwner).findFirst().orElseThrow().getId();
        mvc.perform(post("/users/delete").param("confirmed", "true").param("id", "" + owner));
        assertEquals(2, accessService.users().size());
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void nothingIsDeletedUntilItIsConfirmed() throws Exception {
        Long item = particularRepository.save(new Particular("Bread", new BigDecimal("50"))).getId();
        order("Asha", "2026-05-01", "2");
        Long bill = orderRepository.findByDateBetween(LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 1)).get(0).getId();

        mvc.perform(post("/cancel-order/" + bill))
                .andExpect(content().string(containsString("Cancel this bill?")))
                .andExpect(content().string(containsString("name=\"confirmed\" value=\"true\"")));
        mvc.perform(post("/particulars/update").param("removedIds", "" + item))
                .andExpect(content().string(containsString("Bread (₹50")));
        mvc.perform(post("/clean").param("startDate", "2026-05-01").param("endDate", "2026-05-01").param("areas", "BILLS"))
                .andExpect(content().string(containsString("(1 records)")));

        assertEquals(1, orderRepository.count());
        assertEquals(1, particularRepository.count());
    }

    @Test
    void homeAndLoginHaveTheBakeryBackground() throws Exception {
        for (String page : List.of("/", "/login")) {
            mvc.perform(get(page)).andExpect(content().string(containsString("class=\"drift\"")));
        }
    }

    @Test
    void adminHoldsUsersAndCleanUpForThoseAllowed() throws Exception {
        mvc.perform(get("/admin").with(user("boss").roles("OWNER")))
                .andExpect(content().string(containsString("<strong>Users &amp; Access</strong>")))
                .andExpect(content().string(containsString("<strong>Clean Up</strong>")));
        var cleaner = user("c").authorities(new SimpleGrantedAuthority(Screen.CLEAN_UP.authority()));
        mvc.perform(get("/admin").with(cleaner))
                .andExpect(content().string(containsString("<strong>Clean Up</strong>")))
                .andExpect(content().string(not(containsString("<strong>Users &amp; Access</strong>"))));
        var biller = user("b").authorities(new SimpleGrantedAuthority(Screen.NEW_ORDER.authority()));
        mvc.perform(get("/admin").with(biller)).andExpect(status().isForbidden());
    }

    private void order(String name, String date, String quantity) throws Exception {
        mvc.perform(post("/submit").param("name", name).param("date", date)
                .param("items[0].particular", "Bread").param("items[0].quantity", quantity));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void cleanUpDeletesTheRangeAndKeepsBalances() throws Exception {
        particularRepository.save(new Particular("Bread", new BigDecimal("50")));
        order("Asha", "2026-01-10", "2");
        order("Ravi", "2026-03-10", "1");
        org.mockito.Mockito.when(backupService.backup()).thenReturn(Path.of("backup.zip"));

        mvc.perform(get("/clean").param("startDate", "2026-01-01").param("endDate", "2026-01-31"))
                .andExpect(content().string(containsString("Delete ticked areas")))
                .andExpect(content().string(containsString("Will owe after delete")))
                .andExpect(content().string(containsString("no change")));
        mvc.perform(post("/clean").param("startDate", "2026-01-01").param("endDate", "2026-01-31")
                .param("areas", "BILLS").param("keepBalances", "false"))
                .andExpect(content().string(containsString("will NOT be kept")));
        assertEquals(2, orderRepository.count());

        mvc.perform(post("/clean").param("confirmed", "true").param("startDate", "2026-01-01").param("endDate", "2026-01-31")
                .param("areas", "BILLS", "DAILY", "STOCK").param("keepBalances", "true")).andExpect(redirectedUrl("/clean"));

        assertEquals(0, orderRepository.findByDateBetween(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31)).size());
        assertEquals(0, new BigDecimal("100").compareTo(orderRepository.findOldDueByCustomerName("Asha")));
        assertEquals(0, new BigDecimal("50").compareTo(orderRepository.findOldDueByCustomerName("Ravi")));
        org.mockito.Mockito.verify(backupService).backup();
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void cleanUpKeepsTheAreasThatAreNotTicked() throws Exception {
        particularRepository.save(new Particular("Bread", new BigDecimal("50")));
        order("Asha", "2026-01-10", "2");
        org.mockito.Mockito.when(backupService.backup()).thenReturn(Path.of("backup.zip"));

        mvc.perform(post("/clean").param("confirmed", "true").param("startDate", "2026-01-01")
                .param("endDate", "2026-01-31").param("areas", "DAILY"));
        assertEquals(1, orderRepository.count());

        // nothing ticked: nothing happens, and no backup is taken
        org.mockito.Mockito.clearInvocations(backupService);
        mvc.perform(post("/clean").param("confirmed", "true").param("startDate", "2026-01-01")
                .param("endDate", "2026-01-31"));
        assertEquals(1, orderRepository.count());
        org.mockito.Mockito.verifyNoInteractions(backupService);
    }

    @Autowired
    private com.example.billing.service.DailyOrderService dailyOrderService;

    @Test
    @WithMockUser(roles = "OWNER")
    void dailyOrdersShowAsPendingAndReduceWhenBilled() throws Exception {
        Customer customer = new Customer();
        customer.setName("Asha");
        String c = customerRepository.save(customer).getId().toString();
        String i = particularRepository.save(new Particular("Bread", new BigDecimal("50"))).getId().toString();
        LocalDate day = LocalDate.of(2026, 5, 1);
        String cell = "q|" + c + "|" + i;

        mvc.perform(post("/daily-orders/save").param("date", day.toString()).param(cell, "10"));
        // saving again replaces the quantity instead of adding to it
        mvc.perform(post("/daily-orders/save").param("date", day.toString()).param(cell, "12")
                .param("o|" + c + "|" + i, "10"));
        assertEquals(12, dailyOrderService.totals(day).get("Bread"));
        mvc.perform(get("/daily-orders").param("date", day.toString()))
                .andExpect(content().string(containsString("name=\"" + cell + "\"")));

        order("Asha", day.toString(), "8");

        assertEquals(4, dailyOrderService.pending("Asha", day).get("Bread"));
        assertEquals(4, dailyOrderService.totals(day).get("Bread"));
        mvc.perform(get("/order-form").param("name", "Asha").param("date", day.toString()))
                .andExpect(content().string(containsString(">4</td>")))
                .andExpect(content().string(containsString("value=\"2026-05-01\"")));
        // the page shows the whole day's order (12, of which 8 delivered); raising it to 15 leaves 7 due
        mvc.perform(post("/daily-totals/save").param("date", day.toString())
                .param("t|Bread", "15").param("ot|Bread", "12"));
        assertEquals(7, dailyOrderService.totals(day).get("Bread"));
        assertEquals(4, dailyOrderService.pending("Asha", day).get("Bread"));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void showsAPastBillWithItsItemsAndDownloadsExcel() throws Exception {
        Customer customer = new Customer();
        customer.setName("Asha");
        customerRepository.save(customer);
        particularRepository.save(new Particular("Bread", new BigDecimal("11.33")));
        order("Asha", LocalDate.now().toString(), "2");
        order("Asha", LocalDate.now().toString(), "5");
        Long second = orderRepository.findAll().stream().mapToLong(o -> o.getId()).max().orElseThrow();

        mvc.perform(get("/view-order-details/" + second))
                .andExpect(content().string(containsString("Bread")))
                .andExpect(content().string(containsString("<strong>Previous balance: <span>23.00</span></strong>")))
                .andExpect(content().string(containsString("Customer: Asha<")))
                .andExpect(content().string(containsString("G.TOTAL")));
        mvc.perform(get("/view-order-details/999999")).andExpect(status().isNotFound());

        byte[] items = mvc.perform(get("/download-particular-sales").param("startDate", "").param("endDate", ""))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(items))) {
            assertEquals("Bread", book.getSheetAt(0).getRow(1).getCell(0).getStringCellValue());
            assertEquals(7.0, book.getSheetAt(0).getRow(1).getCell(1).getNumericCellValue());
            assertEquals("Customers (Quantity)", book.getSheetAt(0).getRow(0).getCell(2).getStringCellValue());
            assertEquals("Asha: 7", book.getSheetAt(0).getRow(1).getCell(2).getStringCellValue());
        }
        byte[] customers = mvc.perform(get("/download-customer-sales")).andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("customer_sales.xlsx")))
                .andReturn().getResponse().getContentAsByteArray();
        try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(customers))) {
            assertEquals("Items Taken (Quantity)", book.getSheetAt(0).getRow(0).getCell(3).getStringCellValue());
            assertEquals("Bread: 7", book.getSheetAt(0).getRow(1).getCell(3).getStringCellValue());
        }

        for (String view : new String[]{"overall", "customers", "items"}) {
            byte[] trends = mvc.perform(get("/download-trends").param("view", view).param("month", ""))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
            try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(trends))) {
                assertEquals(view.equals("overall") ? 4 : 1, book.getNumberOfSheets());
                if (!view.equals("overall")) {
                    var row = book.getSheetAt(0).getRow(1);
                    assertEquals(view.equals("items") ? "Bread" : "Asha", row.getCell(0).getStringCellValue());
                    assertEquals(view.equals("items") ? 7.0 : 79.31, row.getCell(13).getNumericCellValue(), 0.001);
                }
            }
        }
    }

    @Test
    void theSalesReportsShareOneLinkWithoutWideningAccess() throws Exception {
        var reports = org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user("r")
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("SCREEN_ITEM_SALES"),
                        new org.springframework.security.core.authority.SimpleGrantedAuthority("SCREEN_TRENDS"));
        mvc.perform(get("/trends").with(reports))
                .andExpect(content().string(containsString("href=\"/particular-sales\">Sales</a>")))
                .andExpect(content().string(containsString(">Items</a>")))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("href=\"/customer-sales\""))));
        mvc.perform(get("/customer-sales").with(reports)).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void aBalanceEditedOnTheCustomerListIsConfirmedFirst() throws Exception {
        Customer customer = new Customer();
        customer.setName("Asha");
        String id = customerRepository.save(customer).getId().toString();
        var edit = post("/customers/update").param("customers[0].id", id).param("customers[0].name", "Asha")
                .param("shown|0", "0").param("balance|0", "100");
        mvc.perform(edit).andExpect(content().string(containsString("Asha: balance ₹0 → ₹100")));
        assertEquals(0, orderRepository.count()); // nothing saved until confirmed
        mvc.perform(edit.param("confirmed", "true")).andExpect(redirectedUrl("/customers"));
        mvc.perform(get("/customers")).andExpect(content().string(containsString("value=\"100.00\"")));

        // the page still shows 0, but 100 is owed now
        mvc.perform(post("/customers/update").param("customers[0].id", id).param("customers[0].name", "Asha")
                        .param("shown|0", "0").param("balance|0", "50").param("confirmed", "true"))
                .andExpect(content().string(containsString("changed while this page was open")));

        var clerk = org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user("c")
                .authorities(new org.springframework.security.core.authority.SimpleGrantedAuthority("SCREEN_CUSTOMERS"));
        mvc.perform(get("/customers").with(clerk))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("name=\"balance|"))));
        long before = orderRepository.count();
        mvc.perform(post("/customers/update").with(clerk).param("customers[0].id", id).param("customers[0].name", "Asha")
                .param("shown|0", "100").param("balance|0", "1").param("confirmed", "true"));
        assertEquals(before, orderRepository.count());
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void customerOrdersShowsAllTheirBills() throws Exception {
        Customer customer = new Customer();
        customer.setName("Asha");
        customerRepository.save(customer);
        particularRepository.save(new Particular("Bread", new BigDecimal("11.33")));
        String old = LocalDate.now().minusDays(40).toString();
        order("Asha", old, "2");
        order("Asha", LocalDate.now().toString(), "2");

        mvc.perform(get("/view-order"))
                .andExpect(content().string(containsString("<td>" + old + "</td>")))
                .andExpect(content().string(containsString("<td>" + LocalDate.now() + "</td>")))
                .andExpect(content().string(not(containsString("id=\"orderDate\""))));
    }

    @Test
    @WithMockUser(roles = "OWNER")
    void factorySetupDetailsAreKeptAndCheckedAlongsideTheLists() throws Exception {
        mvc.perform(post("/setup").param("companyName", "Tribeni Foods").param("gstin", "21abcde1234f1z5")
                .param("address", "Main Road").param("phone", "12345"));
        mvc.perform(get("/setup"))
                .andExpect(content().string(containsString("21ABCDE1234F1Z5")))
                .andExpect(content().string(containsString("href=\"/customers\"")))
                .andExpect(content().string(containsString("href=\"/particulars\"")));
        mvc.perform(post("/setup").param("companyName", "Tribeni Foods").param("gstin", "")
                .param("address", "").param("phone", "").param("billOfSupply", "true"));
        mvc.perform(get("/setup")).andExpect(content().string(containsString("value=\"true\" style=\"width: auto;\" checked")));
        mvc.perform(post("/setup").param("companyName", "Other").param("gstin", "123")
                .param("address", "").param("phone", ""))
                .andExpect(flash().attributeExists("error"));
        mvc.perform(get("/setup")).andExpect(content().string(containsString("Tribeni Foods")));
    }
}
