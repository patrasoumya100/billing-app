package com.example.billing.licence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Reads the licence built into a shop's copy, and a newer one the shop may have been sent, placed as
 * licence.lic in its data folder. A copy with no licence built in has every feature.
 */
@Configuration
public class LicenceConfig {

    private static final Logger LOG = LoggerFactory.getLogger(LicenceConfig.class);

    @Bean
    public Features features(@Value("${app.licence-file:licence.lic}") String file) throws IOException {
        String key = resource("licence/public.key");
        Licence chosen = newest(builtIn(), Path.of(file), key);
        if (chosen != null) {
            LOG.info("Licensed to {}: {} features", chosen.shop(), chosen.features().size());
        }
        return new Features(chosen);
    }

    /** The licence inside this copy, or null. A damaged one stops the start: it must never open everything. */
    public static Licence builtIn() throws IOException {
        String text = resource("licence/shop.licence");
        return text == null ? null : Licence.read(text, resource("licence/public.key"));
    }

    @Bean
    public Brand brand(Features features) {
        return new Brand(features.licence());
    }

    /** The sent licence replaces the built-in one if it is valid, for the same shop and not older. */
    static Licence newest(Licence builtIn, Path sent, String publicKey) {
        if (publicKey == null || !Files.isRegularFile(sent)) {
            return builtIn;
        }
        try {
            Licence licence = Licence.read(Files.readString(sent, StandardCharsets.UTF_8), publicKey);
            if (builtIn == null || (licence.shop().equals(builtIn.shop()) && !licence.issued().isBefore(builtIn.issued()))) {
                return licence;
            }
            LOG.warn("{} is for another shop or older than this copy's licence, so it is not used", sent);
        } catch (IOException | RuntimeException e) {
            LOG.warn("{} is not used: {}", sent, e.getMessage());
        }
        return builtIn;
    }

    private static String resource(String name) throws IOException {
        ClassPathResource resource = new ClassPathResource(name);
        return resource.exists() ? resource.getContentAsString(StandardCharsets.UTF_8) : null;
    }
}
