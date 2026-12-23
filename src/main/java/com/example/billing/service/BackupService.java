package com.example.billing.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Service
public class BackupService {

    private final JdbcTemplate jdbcTemplate;
    private final Path directory;

    public BackupService(JdbcTemplate jdbcTemplate, @Value("${app.backup-dir:./backups}") String directory) {
        this.jdbcTemplate = jdbcTemplate;
        this.directory = Path.of(directory);
    }

    /** Writes a zip of the whole H2 database and returns its path. */
    public Path backup() {
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String name = "billing-" + DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS").format(LocalDateTime.now()) + ".zip";
        Path file = directory.resolve(name).toAbsolutePath();
        jdbcTemplate.execute("BACKUP TO '" + file.toString().replace("'", "''") + "'");
        return file;
    }
}
