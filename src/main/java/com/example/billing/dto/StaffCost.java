package com.example.billing.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Money spent on employees: a row for each month, or for each employee of one month. extra is the part of
 * salary that was an extra payment, so it is not added again. The other columns make up the total.
 */
public record StaffCost(String label, String key, BigDecimal salary, BigDecimal extra, BigDecimal advance,
                        BigDecimal taken, BigDecimal pf, BigDecimal esi, BigDecimal insurance, BigDecimal other) {

    public BigDecimal total() {
        return salary.add(advance).add(taken).add(pf).add(esi).add(insurance).add(other);
    }

    public static StaffCost total(List<StaffCost> rows) {
        BigDecimal[] sum = new BigDecimal[8];
        java.util.Arrays.fill(sum, BigDecimal.ZERO);
        for (StaffCost row : rows) {
            BigDecimal[] one = {row.salary, row.extra, row.advance, row.taken, row.pf, row.esi, row.insurance,
                    row.other};
            for (int i = 0; i < sum.length; i++) {
                sum[i] = sum[i].add(one[i]);
            }
        }
        return new StaffCost("Total", "", sum[0], sum[1], sum[2], sum[3], sum[4], sum[5], sum[6], sum[7]);
    }
}
