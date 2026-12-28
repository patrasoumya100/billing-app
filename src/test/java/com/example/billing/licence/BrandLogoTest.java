package com.example.billing.licence;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When the menu leaves out the name because the logo already says it. */
class BrandLogoTest {

    @Test
    void onlyAWideLogoStandsForTheName() {
        assertTrue(Brand.spelledByLogo(1190, 178, "ATMARAM SWEETS", "atmaramsweets"));
        assertFalse(Brand.spelledByLogo(400, 400, "ATMARAM SWEETS", "Atmaram Sweets"));
        assertFalse(Brand.spelledByLogo(1190, 178, "THE DELICE CAFE", "Tribeni Bakery"));
    }
}
