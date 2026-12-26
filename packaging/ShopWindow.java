import com.example.billing.licence.Licence;
import com.example.billing.licence.LicenceTool;
import com.example.billing.model.Extra;
import com.example.billing.model.Screen;

import javax.swing.*;
import java.awt.*;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.stream.Stream;

/**
 * The software company's window for making a shop's copy. It runs on the developer's Mac only and is
 * never part of the app. Open it with "packaging/Shop Window.command".
 */
public class ShopWindow {

    static final String NEW_SHOP = "New shop";
    private static final Path LICENCES = Path.of("licences");

    final JFrame frame = new JFrame("Make a shop's copy");
    final JComboBox<String> shops = new JComboBox<>();
    final JTextField name = new JTextField(28);
    final JTextField factory = new JTextField(12);
    final JTextField cafe = new JTextField(12);
    final JTextField snacks = new JTextField(12);
    final JTextField cafePage = new JTextField(16);
    final JTextField snacksPage = new JTextField(16);
    final JTextField folder = new JTextField(14);
    final JLabel logo = new JLabel("No logo chosen");
    final Map<Screen, JCheckBox> features = new EnumMap<>(Screen.class);
    final Map<Extra, JCheckBox> extras = new EnumMap<>(Extra.class);
    final JTextArea log = new JTextArea(9, 60);
    final JButton zips = new JButton("Create zips");
    final JButton upgrade = new JButton("Upgrade file only");
    private Path chosenLogo;

    ShopWindow() {
        JPanel page = new JPanel();
        page.setLayout(new BoxLayout(page, BoxLayout.Y_AXIS));
        page.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));

        page.add(row(new JLabel("Shop:"), shops));
        page.add(row(new JLabel("1. Shop name:"), name));
        JButton pick = new JButton("Choose logo...");
        pick.addActionListener(e -> pickLogo());
        page.add(row(new JLabel("2. Logo (optional):"), pick, logo));

        page.add(row(new JLabel("3. Features they bought:"), tickAll("Tick all", true), tickAll("Clear", false)));
        JPanel columns = new JPanel(new GridLayout(1, 4, 12, 0));
        for (String section : new String[]{"Factory", "Café", "Snacks", "Business"}) {
            columns.add(column(section));
        }
        columns.setAlignmentX(Component.LEFT_ALIGNMENT);
        page.add(columns);

        page.add(row(new JLabel("Their own section names (optional):")));
        page.add(row(new JLabel("Factory"), factory, new JLabel("Café"), cafe, new JLabel("Snacks"), snacks));
        page.add(row(new JLabel("Name at the top of café pages (optional):"), cafePage));
        page.add(row(new JLabel("Name at the top of snacks pages (optional):"), snacksPage));
        page.add(row(new JLabel("Data folder, only if they already have one:"), folder));
        page.add(row(zips, upgrade));
        log.setEditable(false);
        log.setLineWrap(true);
        JScrollPane scroll = new JScrollPane(log);
        scroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        page.add(scroll);

        shops.addItem(NEW_SHOP);
        savedShops().forEach(shops::addItem);
        shops.addActionListener(e -> load((String) shops.getSelectedItem()));
        zips.addActionListener(e -> create(true));
        upgrade.addActionListener(e -> create(false));

        JScrollPane whole = new JScrollPane(page);
        whole.getVerticalScrollBar().setUnitIncrement(16);
        frame.setContentPane(whole);
        frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        frame.pack();
        // the list of features is long: on a small screen the window scrolls
        if (!GraphicsEnvironment.isHeadless()) {
            Rectangle room = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
            frame.setSize(Math.min(frame.getWidth() + 20, room.width), Math.min(frame.getHeight(), room.height));
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            ShopWindow window = new ShopWindow();
            window.frame.setLocationRelativeTo(null);
            window.frame.setVisible(true);
        });
    }

    private static JPanel row(Component... parts) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        for (Component part : parts) {
            row.add(part);
        }
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        return row;
    }

    /** A section's menus, the screens in each, and the options sold inside a screen. */
    private JPanel column(String section) {
        JPanel column = new JPanel();
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        column.setBorder(BorderFactory.createTitledBorder(section));
        Map<String, List<Screen>> menus = new LinkedHashMap<>();
        Arrays.stream(Screen.values()).filter(screen -> screen.getSection().equals(section) && screen.soldWith() == screen)
                .forEach(screen -> menus.computeIfAbsent(screen.getMenuLabel(), menu -> new ArrayList<>()).add(screen));
        menus.forEach((menu, screens) -> {
            boolean several = screens.size() > 1;
            JCheckBox heading = several ? new JCheckBox(menu) : null;
            if (several) {
                heading.setFont(heading.getFont().deriveFont(Font.BOLD));
                column.add(heading);
                heading.addActionListener(e -> screens.forEach(screen -> features.get(screen).setSelected(heading.isSelected())));
            }
            for (Screen screen : screens) {
                JCheckBox box = new JCheckBox(several ? partName(screen)
                        : screen == Screen.PRODUCTION ? menu + " & Inventory" : menu);
                indent(box, several ? 1 : 0);
                features.put(screen, box);
                column.add(box);
                List<JCheckBox> options = new ArrayList<>();
                for (Extra extra : Extra.values()) {
                    if (extra.getScreen() == screen) {
                        JCheckBox option = new JCheckBox(extra.getLabel());
                        indent(option, several ? 2 : 1);
                        option.setEnabled(false);
                        extras.put(extra, option);
                        options.add(option);
                        column.add(option);
                    }
                }
                // ticking a screen ticks its options; each can then be left out
                box.addItemListener(e -> {
                    options.forEach(option -> {
                        option.setEnabled(box.isSelected());
                        option.setSelected(box.isSelected());
                    });
                    if (heading != null) {
                        heading.setSelected(screens.stream().anyMatch(one -> features.containsKey(one)
                                && features.get(one).isSelected()));
                    }
                });
            }
        });
        // the raw material stock is sold with the calculator
        if (features.containsKey(Screen.PRODUCTION)) {
            features.put(Screen.INVENTORY, features.get(Screen.PRODUCTION));
        }
        return column;
    }

    private static void indent(JCheckBox box, int level) {
        box.setBorder(BorderFactory.createEmptyBorder(1, 4 + 20 * level, 1, 4));
    }

    private static String partName(Screen screen) {
        String name = screen == Screen.CAFE_SALES ? "summary" : screen.getContent();
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private JButton tickAll(String label, boolean on) {
        JButton button = new JButton(label);
        button.addActionListener(e -> {
            features.values().forEach(box -> box.setSelected(on));
            extras.forEach((extra, box) -> box.setSelected(on));
        });
        return button;
    }

    private void pickLogo() {
        JFileChooser chooser = new JFileChooser(System.getProperty("user.home"));
        chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Picture (png, jpg)", "png", "jpg", "jpeg"));
        if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
            chosenLogo = chooser.getSelectedFile().toPath();
            logo.setText(chosenLogo.getFileName().toString());
        }
    }

    private static List<String> savedShops() {
        try (Stream<Path> files = Files.list(Files.createDirectories(LICENCES))) {
            return files.map(file -> file.getFileName().toString()).filter(file -> file.endsWith(".licence"))
                    .map(file -> file.substring(0, file.length() - ".licence".length())).sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    /** Fills the form from a shop made before. */
    private void load(String shop) {
        chosenLogo = null;
        logo.setText("No logo chosen");
        name.setText("");
        Stream.of(factory, cafe, snacks, cafePage, snacksPage, folder).forEach(field -> field.setText(""));
        features.values().forEach(box -> box.setSelected(false));
        if (NEW_SHOP.equals(shop)) {
            return;
        }
        try {
            Licence licence = Licence.read(Files.readString(LICENCES.resolve(shop + ".licence")),
                    Files.readString(Path.of("src/main/resources/licence/public.key")));
            name.setText(licence.shop());
            features.forEach((screen, box) -> {
                if (licence.features().contains(screen.name())) {
                    box.setSelected(true);
                }
            });
            extras.forEach((extra, box) -> {
                if (licence.features().contains(Extra.WITHOUT + extra.name())) {
                    box.setSelected(false);
                }
            });
            factory.setText(licence.names().getOrDefault("factory", ""));
            cafe.setText(licence.names().getOrDefault("cafe", ""));
            snacks.setText(licence.names().getOrDefault("snacks", ""));
            String both = licence.names().getOrDefault("counter", ""); // one name for both, in an older licence
            cafePage.setText(licence.names().getOrDefault("cafecounter", both));
            snacksPage.setText(licence.names().getOrDefault("snackscounter", both));
            folder.setText(licence.names().getOrDefault("folder", ""));
            if (savedLogo(shop) != null) {
                logo.setText("Saved logo");
            }
        } catch (IOException | RuntimeException e) {
            log.setText("Could not open " + shop + ": " + e.getMessage());
        }
    }

    private static Path savedLogo(String shop) {
        return Stream.of(".png", ".jpg").map(ext -> LICENCES.resolve(shop + ext)).filter(Files::exists)
                .findFirst().orElse(null);
    }

    /** The short name a shop's files go by: letters and digits of its name. */
    static String shortName(String shop) {
        return shop.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private void create(boolean withZips) {
        String shop = name.getText().strip();
        String picked = (String) shops.getSelectedItem();
        String file = NEW_SHOP.equals(picked) ? shortName(shop) : picked;
        List<Screen> ticked = features.entrySet().stream().filter(e -> e.getValue().isSelected())
                .map(Map.Entry::getKey).filter(screen -> screen.soldWith() == screen).toList();
        if (shortName(shop).isEmpty() || ticked.isEmpty()) {
            log.setText("Give the shop's name and tick at least one feature.");
            return;
        }
        List<Screen> all = LicenceTool.withNeeded(ticked);
        log.setText("");
        if (all.size() > ticked.size()) {
            log.append("Also ticked, because the others need them: " + all.stream().filter(s -> !ticked.contains(s))
                    .map(s -> s.getSection() + " " + s.getLabel()).distinct().toList() + "\n");
            all.forEach(screen -> features.get(screen).setSelected(true));
        }

        // what is not ticked inside a screen they have is named as left out
        Stream<String> without = extras.entrySet().stream()
                .filter(e -> all.contains(e.getKey().getScreen()) && !e.getValue().isSelected())
                .map(e -> Extra.WITHOUT + e.getKey().name());
        List<String> make = new ArrayList<>(List.of("packaging/licence.sh", "make", file, shop,
                String.join(",", Stream.concat(all.stream().map(Screen::name), without).toList())));
        Map.of("factory", factory, "cafe", cafe, "snacks", snacks, "cafecounter", cafePage,
                "snackscounter", snacksPage, "folder", folder).forEach((key, field) -> {
            if (!field.getText().isBlank()) {
                make.add(key + "=" + field.getText().strip());
            }
        });
        Path licence = LICENCES.resolve(file + ".licence");

        busy(true);
        log.append(withZips ? "Working. This takes a minute or two...\n" : "Working...\n");
        new Thread(() -> {
            String result;
            try {
                if (chosenLogo != null) {
                    saveLogo(file, chosenLogo);
                }
                run(make);
                if (withZips) {
                    run(List.of("packaging/build-zips.sh", licence.toString()));
                    result = "Done. Send dist/" + file + "-windows.zip or dist/" + file + "-mac.zip";
                } else {
                    Path out = Files.createDirectories(Path.of("dist", file + "-upgrade")).resolve("licence.lic");
                    Files.copy(licence, out, StandardCopyOption.REPLACE_EXISTING);
                    result = "Done. Send " + out + ". They put it in their data folder and restart."
                            + "\nA new name or logo needs new zips instead.";
                }
                open(Path.of("dist"));
            } catch (Exception e) {
                result = "It did not work: " + e.getMessage();
            }
            String message = result;
            SwingUtilities.invokeLater(() -> {
                log.append(message + "\n");
                log.setCaretPosition(log.getDocument().getLength());
                if (NEW_SHOP.equals(picked) && message.startsWith("Done")) {
                    shops.addItem(file);
                }
                busy(false);
            });
        }).start();
    }

    private void busy(boolean working) {
        zips.setEnabled(!working);
        upgrade.setEnabled(!working);
        shops.setEnabled(!working);
    }

    private static void saveLogo(String shop, Path picture) throws IOException {
        String ext = picture.toString().toLowerCase(Locale.ROOT).endsWith(".png") ? ".png" : ".jpg";
        Files.createDirectories(LICENCES);
        Path target = LICENCES.resolve(shop + ext);
        if (!Files.exists(target) || !Files.isSameFile(target, picture)) {
            Files.copy(picture, target, StandardCopyOption.REPLACE_EXISTING);
        }
        Files.deleteIfExists(LICENCES.resolve(shop + (ext.equals(".png") ? ".jpg" : ".png")));
    }

    private static void run(List<String> command) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        Deque<String> last = new ArrayDeque<>();
        try (BufferedReader out = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            for (String line = out.readLine(); line != null; line = out.readLine()) {
                last.add(line);
                if (last.size() > 8) {
                    last.remove();
                }
            }
        }
        if (process.waitFor() != 0) {
            throw new IOException(command.get(0) + " failed:\n" + String.join("\n", last));
        }
    }

    private static void open(Path folder) {
        try {
            new ProcessBuilder("open", folder.toString()).start();
        } catch (IOException ignored) {
            // the message already says where the files are
        }
    }
}
