package com.example.billing.dto;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

public class OpeningBalanceForm {
    private List<Row> rows = new ArrayList<>();

    public List<Row> getRows() {
        return rows;
    }

    public void setRows(List<Row> rows) {
        this.rows = rows;
    }

    /** A blank amount leaves the customer's balance unchanged. */
    public static class Row {
        private Long customerId;
        private BigDecimal amount;

        public Long getCustomerId() {
            return customerId;
        }

        public void setCustomerId(Long customerId) {
            this.customerId = customerId;
        }

        public BigDecimal getAmount() {
            return amount;
        }

        public void setAmount(BigDecimal amount) {
            this.amount = amount;
        }
    }
}
