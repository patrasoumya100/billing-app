package com.example.billing.licence;

import com.example.billing.dto.CleanUpArea;
import com.example.billing.model.Extra;
import com.example.billing.model.Screen;

import java.util.Arrays;
import java.util.List;

/** Which screens this installation has. Without a licence it has them all. */
public class Features {

    private final Licence licence;

    public Features(Licence licence) {
        this.licence = licence;
    }

    /** The licence in force, or null. */
    public Licence licence() {
        return licence;
    }

    public boolean has(Screen screen) {
        return licence == null || licence.features().contains(screen.soldWith().name());
    }

    /** An option comes with its screen, unless the licence leaves it out. */
    public boolean has(Extra extra) {
        return has(extra.getScreen())
                && (licence == null || !licence.features().contains(Extra.WITHOUT + extra.name()));
    }

    public List<Screen> screens() {
        return Arrays.stream(Screen.values()).filter(this::has).toList();
    }

    /** Clean up offers only the records of features the shop has. */
    public boolean has(CleanUpArea area) {
        return has(switch (area) {
            case BILLS -> Screen.NEW_ORDER;
            case DAILY -> Screen.DAILY_ORDERS;
            case STOCK -> Screen.DAILY_TOTALS;
            case RAW_MATERIAL -> Screen.PRODUCTION;
            case CAFE_BILLS -> Screen.CAFE_TABLES;
            case CAFE_STOCK -> Screen.CAFE_STOCK;
            case SNACK_BILLS -> Screen.SNACK_BILLING;
            case SNACK_STOCK -> Screen.SNACK_ITEMS;
        });
    }
}
