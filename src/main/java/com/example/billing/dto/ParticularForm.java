package com.example.billing.dto;

import com.example.billing.model.Particular;

import java.util.ArrayList;
import java.util.List;

public class ParticularForm {
    private List<Particular> particulars = new ArrayList<>();

    public List<Particular> getParticulars() {
        return particulars;
    }

    public void setParticulars(List<Particular> particulars) {
        this.particulars = particulars;
    }
}
