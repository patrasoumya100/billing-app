package com.example.billing.service;

import com.example.billing.model.Order;
import com.example.billing.model.OrderItem;
import com.example.billing.model.Particular;
import com.example.billing.repository.CustomerRepository;
import com.example.billing.repository.OrderRepository;
import com.example.billing.repository.ParticularRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private ParticularRepository particularRepository;
    @Mock
    private CustomerRepository customerRepository;
    @Mock
    private DailyOrderService dailyOrderService;
    @InjectMocks
    private OrderService orderService;

    private Order order;

    private static void assertMoney(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), () -> "was " + actual);
    }

    @BeforeEach
    void setUp() {
        order = new Order();
        order.setName("Asha");
    }

    private void addItem(String particular, int quantity) {
        OrderItem item = new OrderItem();
        item.setParticular(particular);
        item.setQuantity(quantity);
        order.getItems().add(item);
    }

    private void stubBread() {
        when(particularRepository.findFirstByName("Bread")).thenReturn(Optional.of(new Particular("Bread", new BigDecimal("50.00"))));
    }

    @Test
    void addsOldDueAndCarriesTheBalanceForward() {
        stubBread();
        when(orderRepository.findOldDueByCustomerName("Asha")).thenReturn(new BigDecimal("50.00"));
        when(orderRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        addItem("Bread", 2);
        order.setPaid(new BigDecimal("20"));

        Order saved = orderService.placeOrder(order);

        assertMoney("100", saved.getTotalAmount());
        assertMoney("150", saved.getTotalPayable());
        assertMoney("130", saved.getOldDue());
        assertEquals(2, saved.getTotalItems());
        assertEquals(LocalDate.now(), saved.getDate());
    }

    @Test
    void ignoresPricesAndDuesSentByTheBrowser() {
        stubBread();
        when(orderRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        addItem("Bread", 1);
        order.getItems().get(0).setActualAmount(BigDecimal.ONE);
        order.setOldDue(new BigDecimal("-500"));
        order.setId(99L);

        Order saved = orderService.placeOrder(order);

        assertMoney("50", saved.getTotalPayable());
        assertNull(saved.getId());
    }

    @Test
    void rejectsAnOrderWithNoItems() {
        addItem("Bread", 0);

        assertThrows(InvalidOrderException.class, () -> orderService.placeOrder(order));
        verify(orderRepository, never()).save(any());
    }

    @Test
    void rejectsAMissingCustomerAndANegativePayment() {
        order.setName(" ");
        assertThrows(InvalidOrderException.class, () -> orderService.placeOrder(order));

        order.setName("Asha");
        order.setPaid(new BigDecimal("-1"));
        assertThrows(InvalidOrderException.class, () -> orderService.placeOrder(order));
        verify(orderRepository, never()).save(any());
    }

    @Test
    void rejectsAnUnknownItem() {
        addItem("Cake", 1);

        assertThrows(InvalidOrderException.class, () -> orderService.placeOrder(order));
        verify(orderRepository, never()).save(any());
    }
}
