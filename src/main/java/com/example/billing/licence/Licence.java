package com.example.billing.licence;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.LocalDate;
import java.util.*;

/**
 * What a shop has bought: its name and features, signed with the software company's private key so that
 * changing the text makes it invalid. It is a short text file:
 *
 * <pre>
 * shop=Sample Sweets
 * features=NEW_ORDER,CUSTOMERS,PRICE_LIST
 * issued=2026-01-31
 * cafe=Sweet Counter    (optional, also factory= and snacks=)
 * signature=...
 * </pre>
 */
public record Licence(String shop, Set<String> features, LocalDate issued, Map<String, String> names) {

    /**
     * The optional lines: a shop's own section names, the name shown on its café and snacks pages
     * (counter), and the data folder of a shop that already has one.
     */
    static final List<String> NAMES = List.of("factory", "cafe", "snacks", "counter", "cafecounter",
            "snackscounter", "folder");

    private static final String ALGORITHM = "Ed25519";

    public Licence(String shop, Set<String> features, LocalDate issued) {
        this(shop, features, issued, Map.of());
    }

    /** The licence in the text, if it is complete and the signature is right. */
    public static Licence read(String text, String publicKey) {
        Map<String, String> fields = new HashMap<>();
        text.lines().forEach(line -> {
            int equals = line.indexOf('=');
            if (equals > 0) {
                fields.put(line.substring(0, equals).trim(), line.substring(equals + 1).trim());
            }
        });
        String shop = fields.get("shop");
        String features = fields.get("features");
        String issued = fields.get("issued");
        String signature = fields.get("signature");
        if (shop == null || features == null || issued == null || signature == null) {
            throw new IllegalArgumentException("The licence is incomplete.");
        }
        Map<String, String> names = new LinkedHashMap<>();
        NAMES.forEach(key -> {
            if (fields.containsKey(key)) {
                names.put(key, fields.get(key));
            }
        });
        try {
            Signature check = Signature.getInstance(ALGORITHM);
            check.initVerify(KeyFactory.getInstance(ALGORITHM)
                    .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(publicKey.trim()))));
            check.update(signed(shop, features, issued, names));
            if (!check.verify(Base64.getDecoder().decode(signature))) {
                throw new IllegalArgumentException("The licence has been changed, or was not made by the software company.");
            }
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("The licence cannot be checked: " + e.getMessage(), e);
        }
        Set<String> bought = new LinkedHashSet<>(Arrays.asList(features.split(",")));
        return new Licence(shop, bought, LocalDate.parse(issued), names);
    }

    /** The text of a signed licence. */
    public static String write(String shop, Collection<String> features, LocalDate issued, String privateKey)
            throws GeneralSecurityException {
        return write(shop, features, issued, Map.of(), privateKey);
    }

    public static String write(String shop, Collection<String> features, LocalDate issued,
                               Map<String, String> sectionNames, String privateKey) throws GeneralSecurityException {
        String name = shop.strip();
        if (name.isEmpty() || name.contains("\n")) {
            throw new IllegalArgumentException("Give the shop's name on one line.");
        }
        String list = String.join(",", features);
        Map<String, String> names = new LinkedHashMap<>();
        for (String key : NAMES) {
            String own = sectionNames.getOrDefault(key, "").strip();
            if (!own.isEmpty()) {
                names.put(key, own);
            }
        }
        if (names.size() != sectionNames.size() || names.values().stream().anyMatch(v -> v.contains("\n"))) {
            throw new IllegalArgumentException("Extra lines are " + String.join("=, ", NAMES) + "=, each on one line.");
        }
        if (names.containsKey("folder") && !names.get("folder").matches("[\\p{L}\\p{N}_-]+")) {
            throw new IllegalArgumentException("A data folder name has only letters, numbers, - and _.");
        }
        Signature sign = Signature.getInstance(ALGORITHM);
        sign.initSign(KeyFactory.getInstance(ALGORITHM)
                .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(privateKey.trim()))));
        sign.update(signed(name, list, issued.toString(), names));
        StringBuilder text = new StringBuilder("shop=" + name + "\nfeatures=" + list + "\nissued=" + issued + "\n");
        names.forEach((key, own) -> text.append(key).append('=').append(own).append('\n'));
        return text + "signature=" + Base64.getEncoder().encodeToString(sign.sign()) + "\n";
    }

    /** A new pair of keys: the private one, then the public one. */
    public static String[] newKeys() throws GeneralSecurityException {
        KeyPair pair = KeyPairGenerator.getInstance(ALGORITHM).generateKeyPair();
        return new String[]{Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded()),
                Base64.getEncoder().encodeToString(pair.getPublic().getEncoded())};
    }

    private static byte[] signed(String shop, String features, String issued, Map<String, String> names) {
        StringBuilder text = new StringBuilder(shop + "\n" + features + "\n" + issued);
        names.forEach((key, own) -> text.append('\n').append(key).append('=').append(own));
        return text.toString().getBytes(StandardCharsets.UTF_8);
    }
}
