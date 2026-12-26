package com.example.billing.licence;

import com.example.billing.model.Extra;
import com.example.billing.model.Screen;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Stream;

/** The software company's command for keys and licences. Run it through packaging/licence.sh. */
public final class LicenceTool {

    /** What a feature cannot work without. */
    private static final Map<Screen, List<Screen>> NEEDS = Map.ofEntries(
            Map.entry(Screen.NEW_ORDER, List.of(Screen.CUSTOMERS, Screen.PRICE_LIST, Screen.FACTORY_SETUP)),
            Map.entry(Screen.OPENING_BALANCE, List.of(Screen.CUSTOMERS)),
            Map.entry(Screen.CUSTOMER_ORDERS, List.of(Screen.NEW_ORDER)),
            Map.entry(Screen.CUSTOMER_SALES, List.of(Screen.NEW_ORDER)),
            Map.entry(Screen.ITEM_SALES, List.of(Screen.NEW_ORDER)),
            Map.entry(Screen.TRENDS, List.of(Screen.NEW_ORDER)),
            Map.entry(Screen.DAILY_ORDERS, List.of(Screen.CUSTOMERS, Screen.PRICE_LIST)),
            Map.entry(Screen.DAILY_TOTALS, List.of(Screen.DAILY_ORDERS)),
            Map.entry(Screen.PRODUCTION, List.of(Screen.PRICE_LIST)),
            Map.entry(Screen.INVENTORY, List.of(Screen.PRODUCTION)),
            Map.entry(Screen.CAFE_TABLES, List.of(Screen.CAFE_MENU, Screen.CAFE_SETUP)),
            Map.entry(Screen.CAFE_BILLS, List.of(Screen.CAFE_TABLES)),
            Map.entry(Screen.CAFE_SALES, List.of(Screen.CAFE_TABLES)),
            Map.entry(Screen.CAFE_STOCK, List.of(Screen.CAFE_MENU)),
            Map.entry(Screen.CAFE_DAY_CLOSE, List.of(Screen.CAFE_TABLES)),
            Map.entry(Screen.SNACK_DAY_CLOSE, List.of(Screen.SNACK_BILLING)),
            Map.entry(Screen.CAFE_CUSTOMERS, List.of(Screen.CAFE_TABLES)),
            Map.entry(Screen.SNACK_CUSTOMERS, List.of(Screen.SNACK_BILLING)),
            Map.entry(Screen.SNACK_BILLING, List.of(Screen.SNACK_ITEMS, Screen.SNACK_SETUP)),
            Map.entry(Screen.SNACK_SALES, List.of(Screen.SNACK_BILLING)));

    private LicenceTool() {
    }

    /** The named features and all they need, in the menu's order. */
    public static List<Screen> withNeeded(Collection<Screen> chosen) {
        Set<Screen> all = EnumSet.noneOf(Screen.class);
        Deque<Screen> next = new ArrayDeque<>(chosen);
        while (!next.isEmpty()) {
            Screen screen = next.pop();
            if (all.add(screen)) {
                next.addAll(NEEDS.getOrDefault(screen, List.of()));
            }
        }
        return List.copyOf(all);
    }

    public static void main(String[] args) throws Exception {
        String command = args.length > 0 ? args[0] : "";
        if (command.equals("keys") && args.length == 3) {
            keys(Path.of(args[1]), Path.of(args[2]));
        } else if (command.equals("make") && args.length >= 5) {
            Map<String, String> names = new LinkedHashMap<>();
            for (String extra : Arrays.copyOfRange(args, 5, args.length)) {
                String[] parts = extra.split("=", 2);
                if (parts.length != 2) {
                    throw new IllegalArgumentException("Expected factory=Name, cafe=Name or snacks=Name, not " + extra);
                }
                names.put(parts[0], parts[1]);
            }
            make(Path.of(args[1]), args[2], args[3], Path.of(args[4]), names);
        } else if (command.equals("check") && args.length == 3) {
            Licence licence = Licence.read(Files.readString(Path.of(args[2])), Files.readString(Path.of(args[1])));
            System.out.println(licence.shop() + ", issued " + licence.issued() + ": " + String.join(", ", licence.features()));
        } else {
            System.out.println("Features:");
            Arrays.stream(Screen.values()).forEach(s ->
                    System.out.printf("  %-18s %s: %s%n", s.name(), s.getSection(), s.getLabel()));
        }
    }

    private static void keys(Path privateFile, Path publicFile) throws Exception {
        if (Files.exists(privateFile)) {
            throw new IllegalStateException(privateFile + " already exists. A new key would cancel every licence made with it.");
        }
        String[] keys = Licence.newKeys();
        Files.createDirectories(privateFile.toAbsolutePath().getParent());
        // readable by its owner only, from the moment it exists
        Files.createFile(privateFile, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        Files.writeString(privateFile, keys[0], StandardCharsets.UTF_8);
        Files.createDirectories(publicFile.toAbsolutePath().getParent());
        Files.writeString(publicFile, keys[1] + "\n", StandardCharsets.UTF_8);
        System.out.println("Private key: " + privateFile + " (keep it safe and back it up)\nPublic key: " + publicFile);
    }

    private static void make(Path privateFile, String shop, String features, Path out,
                             Map<String, String> names) throws Exception {
        List<String> named = features.equals("ALL") ? List.of()
                : Arrays.stream(features.split(",")).map(String::strip).toList();
        // options left out, such as NO_SNACK_HOLD; valueOf refuses a name that is not one
        List<String> without = named.stream().filter(one -> one.startsWith(Extra.WITHOUT))
                .map(one -> Extra.WITHOUT + Extra.valueOf(one.substring(Extra.WITHOUT.length())).name()).toList();
        List<Screen> chosen = features.equals("ALL") ? List.of(Screen.values())
                : named.stream().filter(one -> !one.startsWith(Extra.WITHOUT)).map(Screen::valueOf).toList();
        List<Screen> all = withNeeded(chosen);
        List<Screen> added = all.stream().filter(screen -> !chosen.contains(screen)).toList();
        if (!added.isEmpty()) {
            System.out.println("Also included, because the chosen features need them: " + added);
        }
        List<String> list = Stream.concat(all.stream().map(Screen::name), without.stream()).toList();
        String text = Licence.write(shop, list,
                LocalDate.now(), names, Files.readString(privateFile));
        Files.createDirectories(out.toAbsolutePath().getParent());
        Files.writeString(out, text, StandardCharsets.UTF_8);
        System.out.println(all.size() + " features for " + shop + ": " + out);
    }
}
