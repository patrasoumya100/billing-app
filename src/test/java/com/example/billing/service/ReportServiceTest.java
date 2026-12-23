package com.example.billing.service;

import com.example.billing.dto.CustomerSales;
import com.example.billing.dto.ParticularSales;
import com.example.billing.dto.Trends;
import com.example.billing.repository.OrderItemRepository;
import com.example.billing.model.Particular;
import com.example.billing.repository.CustomerRepository;
import com.example.billing.repository.OrderRepository;
import com.example.billing.repository.ParticularRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderItemRepository orderItemRepository;
    @Mock
    private ParticularRepository particularRepository;
    @Mock
    private CustomerRepository customerRepository;
    @InjectMocks
    private ReportService reportService;

    private BigDecimal averageFor(LocalDate start, LocalDate end) {
        when(orderRepository.findCustomerSalesBetweenDates(start, end))
                .thenReturn(List.of(new CustomerSales("Asha", new BigDecimal("100.00"))));
        return reportService.customerSales(start, end).get(0).averageSales();
    }

    @Test
    void ranksTheSelectedMonthAndTracksItemsAcrossTheYear() {
        YearMonth current = YearMonth.of(2026, 3);
        lenient().when(orderRepository.findCustomerSalesBetweenDates(current.atDay(1), current.atEndOfMonth()))
                .thenReturn(List.of(new CustomerSales("Asha", new BigDecimal("200")),
                        new CustomerSales("Ravi", new BigDecimal("50"))));
        lenient().when(orderItemRepository.findParticularSalesBetweenDates(current.atDay(1), current.atEndOfMonth()))
                .thenReturn(List.of(new ParticularSales("Bread", 8L), new ParticularSales("Rusk", 2L)));

        lenient().when(particularRepository.findAll())
                .thenReturn(List.of(new Particular("Bread", BigDecimal.TEN), new Particular("Unsold", BigDecimal.ONE)));

        Trends trends = reportService.trends(null, current);

        assertEquals(12, trends.months().size());
        assertEquals(YearMonth.of(2025, 4), trends.months().get(0));
        assertEquals(new BigDecimal("250"), trends.monthlySales().get(11).value());
        assertEquals("Bread", trends.topItems().get(0).label());
        assertEquals(25, trends.topItems().get(1).percent());
        assertEquals("Asha", trends.topCustomers().get(0).label());
        assertEquals(new BigDecimal("8"), trends.itemTrends().get(0).total());
        assertEquals("Asha", trends.customerTrends().get(0).name());
        assertEquals(new BigDecimal("200"), trends.customerTrends().get(0).months().get(11).value());
        assertEquals(25, reportService.compare(trends.customerTrends(), -1).get(1).percent());
        assertEquals("Bread", reportService.compare(trends.itemTrends(), 11).get(0).label());
        assertEquals(List.of("Bread", "Rusk", "Unsold"),
                trends.itemTrends().stream().map(item -> item.name()).toList());
    }

    @Test
    void averagesASingleDayWithoutDividingByZero() {
        LocalDate day = LocalDate.of(2026, 1, 1);

        assertEquals(new BigDecimal("100.00"), averageFor(day, day));
    }

    @Test
    void countsBothEndsOfTheRange() {
        LocalDate start = LocalDate.of(2026, 1, 1);

        assertEquals(new BigDecimal("25.00"), averageFor(start, start.plusDays(3)));
    }
}
