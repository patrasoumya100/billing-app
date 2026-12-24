package com.example.billing.dto;

import java.util.List;

/** The production form as typed, so it can be shown again when something is wrong with it. */
public record BatchForm(Long id, String date, List<Line> lines) {

    public record Line(String product, String pieces) {
    }
}
