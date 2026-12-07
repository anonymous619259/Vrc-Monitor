package vrcmonitor;

import com.formdev.flatlaf.FlatDarkLaf;

import javax.swing.BorderFactory;
import javax.swing.UIManager;
import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Colours, fonts and the FlatLaf overrides that give the app its look. */
final class Theme {
    private Theme() {}

    static final Color BG         = new Color(18, 18, 20);
    static final Color SURFACE    = new Color(26, 26, 30);
    static final Color SURFACE2   = new Color(34, 34, 40);
    static final Color BORDER     = new Color(48, 48, 56);
    static final Color ACCENT     = new Color(124, 93, 250);
    static final Color ACCENT_DIM = new Color(90, 65, 190);
    static final Color WARNING    = new Color(230, 168, 60);
    static final Color ERROR      = new Color(220, 80, 80);
    static final Color TEXT       = new Color(215, 215, 220);
    static final Color TEXT_DIM   = new Color(160, 160, 172);
    static final Color TEXT_FAINT = new Color(120, 120, 134);

    // Frosted glass: translucent colours that let the blurred backdrop (see Glass) show through.
    static final Color GLASS_TINT          = new Color(18, 18, 26, 150);    // over the whole window
    static final Color GLASS_BAR           = new Color(0, 0, 0, 70);        // header strip
    static final Color GLASS_PANEL         = new Color(255, 255, 255, 18);  // cards: slightly lighter frost
    static final Color GLASS_PANEL_HOVER   = new Color(255, 255, 255, 34);
    static final Color GLASS_BORDER        = new Color(255, 255, 255, 38);
    static final Color GLASS_BORDER_HOVER  = new Color(124, 93, 250, 170);
    // Buttons: darker frost than the panels
    static final Color GLASS_BUTTON        = new Color(8, 8, 14, 150);
    static final Color GLASS_BUTTON_HOVER  = new Color(40, 40, 56, 170);
    static final Color GLASS_BUTTON_PRESS  = new Color(0, 0, 0, 200);
    static final Color GLASS_BUTTON_EDGE   = new Color(255, 255, 255, 46);

    static final Color DOT_ONLINE  = new Color(74, 197, 120);
    static final Color DOT_ACTIVE  = new Color(230, 168, 60);
    static final Color DOT_OFFLINE = new Color(80, 80, 90);

    private static final Set<String> INSTALLED = new HashSet<>(Arrays.asList(
        GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));

    private static final String MONO_FAMILY = firstInstalled(
        new String[]{"JetBrains Mono", "Cascadia Code", "Cascadia Mono", "Consolas"}, Font.MONOSPACED);
    private static final String UI_FAMILY = firstInstalled(
        new String[]{"Segoe UI", "Inter", "SF Pro Text", "Helvetica Neue"}, Font.SANS_SERIF);

    private static String firstInstalled(String[] preferred, String fallback) {
        for (String name : preferred) if (INSTALLED.contains(name)) return name;
        return fallback;
    }

    /** Monospaced font for data / log text. */
    static Font mono(int style, int size) { return new Font(MONO_FAMILY, style, size); }

    /** Proportional font for labels and buttons. */
    static Font ui(int style, int size) { return new Font(UI_FAMILY, style, size); }

    static String hex(Color c) {
        return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
    }

    /** The same colour with a different opacity (0-255). */
    static Color alpha(Color c, int alpha) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha);
    }

    /** Installs FlatLaf (dark) and overrides its tokens with our palette. Call once, before creating windows. */
    static void install() {
        FlatDarkLaf.setup();

        UIManager.put("@background",         BG);
        UIManager.put("@foreground",         TEXT);
        UIManager.put("@disabledForeground", TEXT_DIM);

        UIManager.put("Panel.background",              BG);
        UIManager.put("TabbedPane.background",         BG);
        UIManager.put("TabbedPane.selectedBackground", SURFACE);
        UIManager.put("TabbedPane.underlineColor",     ACCENT);
        UIManager.put("TabbedPane.focusColor",         SURFACE2);

        UIManager.put("TextField.background", new Color(8, 8, 14, 120));
        UIManager.put("TextField.foreground", TEXT);
        UIManager.put("TextField.border", BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(GLASS_BUTTON_EDGE, 1, true),
            BorderFactory.createEmptyBorder(5, 8, 5, 8)));
        UIManager.put("PasswordField.background", new Color(8, 8, 14, 120));

        UIManager.put("TextArea.background", SURFACE2);
        UIManager.put("TextArea.foreground", TEXT);

        UIManager.put("Table.background",          SURFACE);
        UIManager.put("Table.alternateRowColor",   SURFACE2);
        UIManager.put("Table.foreground",          TEXT);
        UIManager.put("Table.gridColor",           BORDER);
        UIManager.put("Table.selectionBackground", ACCENT_DIM);
        UIManager.put("Table.selectionForeground", TEXT);
        UIManager.put("TableHeader.background",    SURFACE2);
        UIManager.put("TableHeader.foreground",    TEXT_DIM);
        UIManager.put("TableHeader.separatorColor", BORDER);

        UIManager.put("List.background",          SURFACE);
        UIManager.put("List.foreground",          TEXT);
        UIManager.put("List.selectionBackground", ACCENT_DIM);
        UIManager.put("List.selectionForeground", TEXT);

        UIManager.put("ScrollBar.width",       8);
        UIManager.put("ScrollBar.thumbArc",    999);
        UIManager.put("ScrollBar.thumb",       new Color(255, 255, 255, 70));
        UIManager.put("ScrollBar.track",       new Color(0, 0, 0, 0));
        UIManager.put("ScrollPane.background", SURFACE);

        UIManager.put("Button.arc",                6);
        UIManager.put("Component.arc",             6);
        UIManager.put("Button.background",         SURFACE2);
        UIManager.put("Button.foreground",         TEXT);
        UIManager.put("Button.focusedBorderColor", ACCENT);
        UIManager.put("Button.default.background", ACCENT);
        UIManager.put("Button.default.foreground", Color.WHITE);

        UIManager.put("Spinner.background", SURFACE2);
        UIManager.put("Spinner.foreground", TEXT);

        UIManager.put("OptionPane.background",        SURFACE);
        UIManager.put("OptionPane.messageForeground", TEXT);

        UIManager.put("PopupMenu.background",              SURFACE2);
        UIManager.put("PopupMenu.borderColor",             BORDER);
        UIManager.put("PopupMenu.borderCornerRadius",      10);
        UIManager.put("MenuItem.background",               SURFACE2);
        UIManager.put("MenuItem.selectionBackground",      ACCENT_DIM);
        UIManager.put("CheckBoxMenuItem.background",       SURFACE2);
        UIManager.put("CheckBoxMenuItem.selectionBackground", ACCENT_DIM);
        UIManager.put("ComboBox.background",               SURFACE2);
        UIManager.put("ComboBox.buttonBackground",         SURFACE2);
        UIManager.put("ComboBox.selectionBackground",      ACCENT_DIM);
        UIManager.put("TextComponent.arc",                 8);
        UIManager.put("ScrollPane.border",                 BorderFactory.createEmptyBorder());
    }
}
