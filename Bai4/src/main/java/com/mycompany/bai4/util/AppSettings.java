package com.mycompany.bai4.util;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

/**
 * Lưu trữ cấu hình người dùng cục bộ tại ~/.chatapp/settings.properties.
 */
public final class AppSettings {

    private static final Path CONFIG_DIR  = Paths.get(System.getProperty("user.home"), ".chatapp");
    private static final Path CONFIG_FILE = CONFIG_DIR.resolve("settings.properties");

    private static boolean darkTheme          = false;
    private static int     messageFontSize    = 14;
    private static boolean soundEnabled       = true;
    private static boolean showDeliveryStatus = true;
    private static boolean showRightInfoPanel = true;
    private static String  downloadDir        = getDefaultDownloadDir().getAbsolutePath();

    static {
        load();
    }

    private AppSettings() {}

    public static File getDefaultDownloadDir() {
        return new File(System.getProperty("user.home"), "Downloads" + File.separator + "ChatFiles");
    }

    public static synchronized void load() {
        if (!Files.exists(CONFIG_FILE)) return;
        Properties props = new Properties();
        try (Reader r = Files.newBufferedReader(CONFIG_FILE, StandardCharsets.UTF_8)) {
            props.load(r);
            darkTheme = Boolean.parseBoolean(props.getProperty("darkTheme", "false"));
            int fs = Integer.parseInt(props.getProperty("messageFontSize", "14"));
            messageFontSize = clampFontSize(fs);
            soundEnabled = Boolean.parseBoolean(props.getProperty("soundEnabled", "true"));
            showDeliveryStatus = Boolean.parseBoolean(props.getProperty("showDeliveryStatus", "true"));
            showRightInfoPanel = Boolean.parseBoolean(props.getProperty("showRightInfoPanel", "true"));
            String dd = props.getProperty("downloadDir", "").trim();
            if (!dd.isEmpty()) {
                downloadDir = dd;
            }
        } catch (Exception ignored) {
            messageFontSize = 14;
        }
    }

    public static synchronized void save() {
        Properties props = new Properties();
        props.setProperty("darkTheme", Boolean.toString(darkTheme));
        props.setProperty("messageFontSize", Integer.toString(messageFontSize));
        props.setProperty("soundEnabled", Boolean.toString(soundEnabled));
        props.setProperty("showDeliveryStatus", Boolean.toString(showDeliveryStatus));
        props.setProperty("showRightInfoPanel", Boolean.toString(showRightInfoPanel));
        props.setProperty("downloadDir", downloadDir);
        try {
            Files.createDirectories(CONFIG_DIR);
            try (Writer w = Files.newBufferedWriter(CONFIG_FILE, StandardCharsets.UTF_8)) {
                props.store(w, "Chat App User Settings");
            }
        } catch (IOException ignored) {}
    }

    private static int clampFontSize(int size) {
        if (size <= 13) return 13;
        if (size >= 16) return 16;
        return 14;
    }

    public static synchronized boolean isDarkTheme() { return darkTheme; }
    public static synchronized void setDarkTheme(boolean dark) { darkTheme = dark; save(); }

    public static synchronized int getMessageFontSize() { return messageFontSize; }
    public static synchronized void setMessageFontSize(int size) { messageFontSize = clampFontSize(size); save(); }

    public static synchronized boolean isSoundEnabled() { return soundEnabled; }
    public static synchronized void setSoundEnabled(boolean enabled) { soundEnabled = enabled; save(); }

    public static synchronized boolean isShowDeliveryStatus() { return showDeliveryStatus; }
    public static synchronized void setShowDeliveryStatus(boolean show) { showDeliveryStatus = show; save(); }

    public static synchronized boolean isShowRightInfoPanel() { return showRightInfoPanel; }
    public static synchronized void setShowRightInfoPanel(boolean show) { showRightInfoPanel = show; save(); }

    public static synchronized File getDownloadDir() {
        File dir = new File(downloadDir);
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static synchronized void setDownloadDir(File dir) {
        if (dir != null) {
            if (!dir.exists()) dir.mkdirs();
            downloadDir = dir.getAbsolutePath();
            save();
        }
    }
}
