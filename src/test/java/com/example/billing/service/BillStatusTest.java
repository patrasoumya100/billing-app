package com.example.billing.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BillStatusTest {

    @Test
    void picksBillsByStatusOrWayOfPaying() {
        assertTrue(BillStatus.matches("", false, true, null));
        assertTrue(BillStatus.matches("paid", true, false, "Cash"));
        assertTrue(BillStatus.matches("UPI", true, false, "UPI"));
        assertFalse(BillStatus.matches("UPI", true, false, "Cash"));
        assertFalse(BillStatus.matches("Cash", false, true, "Cash"));
        assertTrue(BillStatus.matches("cancelled", false, true, "Cash"));
        assertTrue(BillStatus.matches("open", false, false, null));
        assertFalse(BillStatus.matches("open", false, true, null));
    }
}
