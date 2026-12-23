package com.example.billing.dto;

import java.time.LocalDate;

/** One item on one day: everything billed, and the part of it that came off the D.O order. */
public record ItemMovement(LocalDate date, String item, Long billed, Long fromOrder) {
}
