package com.example.billing;

import com.example.billing.launch.DataFolder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;

import static org.junit.jupiter.api.Assertions.*;

class DataFolderTest {

    @TempDir
    Path temp;

    /** Answers the folder questions from a list, and fails if asked more. */
    private static final class Answers implements DataFolder.Questions {
        private final Deque<Path> folders;
        private final boolean empty;
        private int asked;

        Answers(boolean empty, Path... folders) {
            this.empty = empty;
            this.folders = new ArrayDeque<>(Arrays.asList(folders));
        }

        @Override
        public Path choose(Path suggested, String why) {
            asked++;
            return folders.poll();
        }

        @Override
        public boolean startEmpty(Path folder) {
            return empty;
        }
    }

    private DataFolder dataFolder() {
        return new DataFolder(temp.resolve("memory/folder.txt"), temp.resolve("suggested"));
    }

    private Path withData(String name) throws IOException {
        Path folder = Files.createDirectories(temp.resolve(name));
        Files.writeString(folder.resolve("mydb.mv.db"), "bills");
        return folder;
    }

    @Test
    void existingDataInTheSuggestedFolderIsUsedWithoutAsking() throws IOException {
        Path suggested = withData("suggested");
        Answers answers = new Answers(false);
        assertEquals(suggested, dataFolder().resolve(answers));
        assertEquals(0, answers.asked);
    }

    @Test
    void theEarlierFolderIsUsedOnlyWhenTheDataIsThere() throws IOException {
        Path usual = temp.resolve("usual");
        Path earlier = temp.resolve("earlier");
        assertEquals(usual, DataFolder.suggest(usual, earlier));
        assertEquals(usual, DataFolder.suggest(usual, null));
        withData("earlier");
        assertEquals(earlier, DataFolder.suggest(usual, earlier));
        withData("usual");
        assertEquals(usual, DataFolder.suggest(usual, earlier));
    }

    @Test
    void theFolderIsAskedOnceAndRemembered() throws IOException {
        Path chosen = temp.resolve("chosen");
        assertEquals(chosen, dataFolder().resolve(new Answers(false, chosen)));
        Files.writeString(chosen.resolve("mydb.mv.db"), "bills");
        Answers answers = new Answers(false);
        assertEquals(chosen, dataFolder().resolve(answers));
        assertEquals(0, answers.asked);
    }

    @Test
    void lostDataIsNeverReplacedByAnEmptyDatabaseWithoutAYes() throws IOException {
        Path first = temp.resolve("first");
        dataFolder().resolve(new Answers(false, first));
        Path other = temp.resolve("other");
        // no to an empty database, then give up
        assertNull(dataFolder().resolve(new Answers(false, other)));
        assertFalse(Files.exists(other));
        Path moved = withData("moved");
        assertEquals(moved, dataFolder().resolve(new Answers(false, moved)));
    }

    @Test
    void theDatabaseIsCopiedOnceADayAndOldCopiesGo() throws IOException {
        Path folder = withData("data");
        Path backups = Files.createDirectories(folder.resolve("backups"));
        Files.writeString(backups.resolve("clean-up-copy.mv.db"), "kept");
        LocalDate day = LocalDate.of(2026, 1, 1);
        for (int i = 0; i < 16; i++) {
            DataFolder.backUp(folder, day.plusDays(i));
        }
        try (var files = Files.list(backups)) {
            assertEquals(15, files.count());
        }
        assertFalse(Files.exists(backups.resolve("before-start-2026-01-01.mv.db")));
        assertTrue(Files.exists(backups.resolve("clean-up-copy.mv.db")));
    }
}
