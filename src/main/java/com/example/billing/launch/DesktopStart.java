package com.example.billing.launch;

import javax.swing.*;
import java.io.File;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Path;
import java.time.LocalDate;

/**
 * What the Start files of the downloaded app need: ask where to keep the data, back it up and open the
 * browser. Runs only when they pass {@value #OPTION}, so other ways of running the app are unchanged.
 */
public final class DesktopStart {

    public static final String OPTION = "--app.desktop=true";
    private static final String ADDRESS = "http://localhost:" + System.getProperty("server.port", "8080") + "/login";
    private static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");

    private DesktopStart() {
    }

    /** Sets the database and backup folders. False when there is nothing more to start. */
    public static boolean prepare() {
        if (alreadyRunning()) {
            openBrowser();
            return false;
        }
        try {
            String home = System.getProperty("user.home");
            Path suggested = WINDOWS ? Path.of("C:\\TRIBENI") : Path.of(home, "TRIBENI");
            Path folder = new DataFolder(Path.of(home, ".tribeni", "data-folder.txt"), suggested).resolve(new Windows());
            if (folder == null) {
                return false;
            }
            DataFolder.backUp(folder, LocalDate.now());
            String path = folder.toString().replace('\\', '/');
            System.setProperty("spring.datasource.url", "jdbc:h2:file:" + path + "/mydb");
            System.setProperty("app.backup-dir", path + "/backups");
            System.out.println("Data folder: " + folder);
            return true;
        } catch (IOException e) {
            JOptionPane.showMessageDialog(front(), "The data folder cannot be used:\n" + e,
                    "Tribeni Bakery", JOptionPane.ERROR_MESSAGE);
            return false;
        }
    }

    public static void openBrowser() {
        try {
            new ProcessBuilder(WINDOWS
                    ? new String[]{"rundll32", "url.dll,FileProtocolHandler", ADDRESS}
                    : new String[]{"open", ADDRESS}).start();
        } catch (IOException e) {
            System.out.println("Open " + ADDRESS + " in your browser.");
        }
    }

    private static boolean alreadyRunning() {
        try {
            HttpURLConnection connection = (HttpURLConnection) URI.create(ADDRESS).toURL().openConnection();
            connection.setConnectTimeout(1000);
            connection.setReadTimeout(5000);
            return connection.getResponseCode() == 200;
        } catch (IOException e) {
            return false;
        }
    }

    /** A hidden window that keeps the questions in front of the Start window. */
    private static JFrame front() {
        JFrame frame = new JFrame();
        frame.setAlwaysOnTop(true);
        frame.setLocationRelativeTo(null);
        return frame;
    }

    private static final class Windows implements DataFolder.Questions {
        @Override
        public Path choose(Path suggested, String why) {
            String[] answers = {"Use this folder", "Choose another...", "Cancel"};
            while (true) {
                int answer = JOptionPane.showOptionDialog(front(), why + "\n\nSuggested folder:\n" + suggested,
                        "Tribeni Bakery", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null,
                        answers, answers[0]);
                if (answer == 0) {
                    return suggested;
                }
                if (answer != 1) {
                    return null;
                }
                JFileChooser chooser = new JFileChooser(System.getProperty("user.home"));
                chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
                chooser.setDialogTitle("Folder for the data");
                if (chooser.showDialog(front(), "Use this folder") == JFileChooser.APPROVE_OPTION) {
                    File folder = chooser.getSelectedFile();
                    return folder.toPath();
                }
            }
        }

        @Override
        public boolean startEmpty(Path folder) {
            return JOptionPane.showConfirmDialog(front(), "There is no data in\n" + folder
                            + "\n\nStart with an empty database there? Earlier bills will not appear.",
                    "Tribeni Bakery", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION;
        }
    }
}
