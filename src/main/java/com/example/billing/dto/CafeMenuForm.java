package com.example.billing.dto;

import com.example.billing.model.CafeMenuItem;

import java.util.ArrayList;
import java.util.List;

/** The rows of the café Menu screen. */
public class CafeMenuForm {
    private List<CafeMenuItem> items = new ArrayList<>();

    public List<CafeMenuItem> getItems() { return items; }
    public void setItems(List<CafeMenuItem> items) { this.items = items; }
}
