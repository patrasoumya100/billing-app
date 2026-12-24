package com.example.billing.dto;

import com.example.billing.model.Screen;

import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/** One tick box of a role: a menu, with the screens inside it that the shop has. */
public record MenuChoice(String section, String label, List<Screen> screens) {

    /** What the box sends; any screen of the menu stands for all of it. */
    public String value() {
        return screens.get(0).name();
    }

    /** What is inside, or nothing for a menu of one screen. */
    public String contents() {
        return screens.size() < 2 ? "" : names(screens);
    }

    public boolean tickedFor(Collection<Screen> given) {
        return screens.stream().anyMatch(given::contains);
    }

    /** What a role made earlier has of this menu, when it is only a part; otherwise nothing. */
    public String partOf(Collection<Screen> given) {
        List<Screen> has = screens.stream().filter(given::contains).toList();
        return has.isEmpty() || has.size() == screens.size() ? "" : names(has);
    }

    private static String names(List<Screen> list) {
        return list.stream().map(Screen::getContent).collect(Collectors.joining(", "));
    }
}
