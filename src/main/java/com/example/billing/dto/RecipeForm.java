package com.example.billing.dto;

import java.util.List;

/** The recipe form as typed. */
public record RecipeForm(String product, String pieces, List<Line> lines) {

    public record Line(String materialId, String quantity) {
    }
}
