package com.example.billing.model;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** Stored as plain text, so the database does not limit it to the statuses that exist today. */
@Converter
public class AttendanceStatusConverter implements AttributeConverter<AttendanceStatus, String> {

    @Override
    public String convertToDatabaseColumn(AttendanceStatus status) {
        return status.name();
    }

    @Override
    public AttendanceStatus convertToEntityAttribute(String name) {
        return AttendanceStatus.valueOf(name);
    }
}
