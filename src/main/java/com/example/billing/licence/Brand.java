package com.example.billing.licence;

import org.springframework.core.io.ClassPathResource;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * The shop's name, logo, section names and data folder, from its licence. A copy without a licence has
 * a neutral name and no logo. Screens use it as {@code ${@brand...}}.
 */
public class Brand {

    private final Licence licence;

    public Brand(Licence licence) {
        this.licence = licence;
    }

    public String getName() {
        return licence == null ? "Shop Billing" : licence.shop();
    }

    /** The name in capitals, for headings and bills. */
    public String getHeading() {
        return getName().toUpperCase(Locale.ROOT);
    }

    /** The name beside the logo at the top of every page. */
    public String header(String section) {
        String key = "Café".equals(section) ? "cafecounter" : "Snacks".equals(section) ? "snackscounter" : null;
        // "counter" is the one name an older licence gave both
        String own = key == null ? null : own(key) != null ? own(key) : own("counter");
        return own != null ? own.toUpperCase(Locale.ROOT) : getHeading();
    }

    /** Whether the name is printed by the logo in the menu: not when a wide logo already spells it. */
    public boolean headerShown(String section) {
        String logo = getLogo();
        if (logo == null) {
            return true;
        }
        try (var in = new ClassPathResource("static" + logo).getInputStream()) {
            var image = javax.imageio.ImageIO.read(in);
            return image == null || !spelledByLogo(image.getWidth(), image.getHeight(), header(section), getName());
        } catch (java.io.IOException e) {
            return true;
        }
    }

    /** A wide logo is taken to hold the shop's name; a section with a name of its own is still written. */
    static boolean spelledByLogo(int width, int height, String header, String shop) {
        return width >= 3 * height && header.replace(" ", "").equalsIgnoreCase(shop.replace(" ", ""));
    }

    /** The logo's address, or null for a shop that gave none. */
    public String getLogo() {
        for (String name : new String[]{"shop-logo.png", "shop-logo.jpg"}) {
            if (new ClassPathResource("static/images/" + name).exists()) {
                return "/images/" + name;
            }
        }
        return null;
    }

    /** What the shop calls Factory, Café or Snacks. */
    public String section(String section) {
        if (licence == null) {
            return section;
        }
        String key = switch (section) {
            case "Factory" -> "factory";
            case "Café" -> "cafe";
            case "Snacks" -> "snacks";
            default -> "";
        };
        return licence.names().getOrDefault(key, section);
    }

    private String own(String key) {
        return licence == null ? null : licence.names().get(key);
    }

    /** A sentence about a section, with the shop's name for it. */
    public String rename(String text) {
        String renamed = text;
        for (String section : new String[]{"Factory", "Café", "Snacks"}) {
            String own = section(section);
            if (!own.equals(section)) {
                renamed = renamed.replace(section, own).replace(section.toLowerCase(Locale.ROOT), own);
            }
        }
        return renamed;
    }

    /** The folder offered for the data, named after the shop, such as C:\SampleSweets. */
    public String getFolder() {
        String letters = getName().replaceAll("[^\\p{L}\\p{N}]", "");
        return letters.isEmpty() ? "ShopBilling" : letters;
    }

    /** The folder where this shop already had its data before, or null. It is used only if the data is there. */
    public String getEarlierFolder() {
        return own("folder");
    }

    /** Where this computer remembers the chosen folder; each shop's app has its own. */
    public String getMemoryFolder() {
        // an earlier folder keeps its name here, so that a choice already made is not forgotten
        String name = getEarlierFolder() != null ? getEarlierFolder() : getFolder();
        return "." + name.toLowerCase(Locale.ROOT) + "-billing";
    }

    public String getMailSubject() {
        return URLEncoder.encode(getName() + " software", StandardCharsets.UTF_8).replace("+", "%20");
    }
}
