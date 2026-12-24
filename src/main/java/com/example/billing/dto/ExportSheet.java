package com.example.billing.dto;

import java.util.List;

/** One sheet of a download: its name, column headings and rows. */
public record ExportSheet(String name, String[] headings, List<Object[]> rows) {
}
