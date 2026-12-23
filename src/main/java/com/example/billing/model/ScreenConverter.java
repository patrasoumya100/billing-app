package com.example.billing.model;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** Stores a screen as plain text, so the database does not limit it to the screens that existed at first. */
@Converter
public class ScreenConverter implements AttributeConverter<Screen, String> {

    @Override
    public String convertToDatabaseColumn(Screen screen) {
        return screen.name();
    }

    @Override
    public Screen convertToEntityAttribute(String name) {
        return Screen.valueOf(name);
    }
}
