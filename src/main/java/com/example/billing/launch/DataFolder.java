package com.example.billing.launch;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Where the database is kept on this computer. It is chosen once and remembered. A remembered folder
 * that has lost its data is never replaced by an empty database without asking.
 */
public final class DataFolder {

    /** The questions put to the user, apart from the windows that ask them. */
    public interface Questions {
        /** The folder for a new database, or null to give up. */
        Path choose(Path suggested, String why);

        /** Whether to start with no data in a folder, when data was expected. */
        boolean startEmpty(Path folder);
    }

    static final String DATABASE = "mydb.mv.db";
    private static final int COPIES_KEPT = 14;

    private final Path memory;
    private final Path suggested;

    /** @param memory the file that remembers the choice
     *  @param suggested the folder offered, and used without asking when it already has the data */
    public DataFolder(Path memory, Path suggested) {
        this.memory = memory;
        this.suggested = suggested;
    }

    /** The folder to offer: the usual one, unless the data is only in the folder used earlier (may be null). */
    public static Path suggest(Path usual, Path earlier) {
        return earlier != null && !hasData(usual) && hasData(earlier) ? earlier : usual;
    }

    /** The folder to use, or null if the user gave up. */
    public Path resolve(Questions questions) throws IOException {
        Path saved = remembered();
        if (saved != null && hasData(saved)) {
            return saved;
        }
        if (saved == null && hasData(suggested)) {
            return remember(suggested);
        }
        String why = saved == null ? "Choose where to keep the bills and all other data."
                : "The data was not found in " + saved + ".\nIf it is on a drive that is not plugged in, "
                + "plug it in and press Cancel, then start again.\nOtherwise choose the folder that has it.";
        while (true) {
            Path chosen = questions.choose(saved != null ? saved : suggested, why);
            if (chosen == null) {
                return null;
            }
            chosen = chosen.toAbsolutePath();
            // a semicolon would be read as a database setting
            if (chosen.toString().contains(";")) {
                why = "A folder name with ; in it cannot be used. Choose another.";
            } else if (hasData(chosen) || saved == null || questions.startEmpty(chosen)) {
                Files.createDirectories(chosen);
                return remember(chosen);
            }
        }
    }

    /** A copy of the database as it was before today's first start. Call before it is opened. */
    public static void backUp(Path folder, LocalDate today) throws IOException {
        Path database = folder.resolve(DATABASE);
        if (!Files.exists(database)) {
            return;
        }
        Path backups = Files.createDirectories(folder.resolve("backups"));
        Path copy = backups.resolve("before-start-" + today + ".mv.db");
        if (!Files.exists(copy)) {
            Files.copy(database, copy);
        }
        // only the daily copies are thinned out, never those Clean Up made
        try (Stream<Path> files = Files.list(backups)) {
            List<Path> old = files.filter(file -> file.getFileName().toString().startsWith("before-start-"))
                    .sorted(Comparator.reverseOrder()).skip(COPIES_KEPT).toList();
            for (Path file : old) {
                Files.delete(file);
            }
        }
    }

    private static boolean hasData(Path folder) {
        return Files.isRegularFile(folder.resolve(DATABASE));
    }

    private Path remembered() throws IOException {
        if (!Files.isRegularFile(memory)) {
            return null;
        }
        String text = Files.readString(memory, StandardCharsets.UTF_8).trim();
        return text.isEmpty() ? null : Path.of(text);
    }

    private Path remember(Path folder) throws IOException {
        Files.createDirectories(memory.getParent());
        Files.writeString(memory, folder.toString(), StandardCharsets.UTF_8);
        return folder;
    }
}
