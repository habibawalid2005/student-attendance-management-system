package ui;

import java.awt.Color;
import java.awt.Component;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JList;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.event.ChangeListener;
import javax.swing.plaf.basic.BasicButtonUI;
import javax.swing.plaf.basic.BasicComboBoxRenderer;
import javax.swing.text.JTextComponent;

/** Shared Swing palette and explicit component colors, independent of platform LAF state colors. */
public final class UiTheme {
    public static final Color NAVY = new Color(0x102A43);
    public static final Color BLUE = new Color(0x2563EB);
    public static final Color DARK_BLUE = new Color(0x173B67);
    public static final Color TURQUOISE = new Color(0x18A6A6);
    public static final Color BACKGROUND = new Color(0xF4F7FB);
    public static final Color WHITE = Color.WHITE;
    public static final Color TEXT = new Color(0x1E293B);
    public static final Color SECONDARY_TEXT = new Color(0x64748B);
    public static final Color BORDER = new Color(0xE2E8F0);
    public static final Color DANGER = new Color(0xDC2626);
    private static final Color DISABLED_BACKGROUND = new Color(0xE2E8F0);
    private static final Color DISABLED_FOREGROUND = new Color(0x475569);
    private static final String PALETTE_KEY = "sams.buttonPalette";
    private static final String BASE_BORDER_KEY = "sams.buttonBaseBorder";

    private UiTheme() { }

    /** Call after selecting the system Look and Feel and before creating a screen. */
    public static void installDefaults() {
        put("Button.background", WHITE);
        put("Button.foreground", TEXT);
        put("Button.disabledText", DISABLED_FOREGROUND);
        put("Button.select", new Color(0xE2E8F0));
        put("Label.foreground", TEXT);
        put("TextField.background", WHITE);
        put("TextField.foreground", TEXT);
        put("TextField.caretForeground", BLUE);
        put("TextField.selectionBackground", BLUE);
        put("TextField.selectionForeground", WHITE);
        put("PasswordField.background", WHITE);
        put("PasswordField.foreground", TEXT);
        put("PasswordField.caretForeground", BLUE);
        put("PasswordField.selectionBackground", BLUE);
        put("PasswordField.selectionForeground", WHITE);
        put("PasswordField.inactiveForeground", DISABLED_FOREGROUND);
        put("TextArea.background", WHITE);
        put("TextArea.foreground", TEXT);
        put("TextArea.caretForeground", BLUE);
        put("TextArea.selectionBackground", BLUE);
        put("TextArea.selectionForeground", WHITE);
        put("TextArea.inactiveForeground", DISABLED_FOREGROUND);
        put("ComboBox.background", WHITE);
        put("ComboBox.foreground", TEXT);
        put("ComboBox.selectionBackground", BLUE);
        put("ComboBox.selectionForeground", WHITE);
        put("ComboBox.disabledForeground", DISABLED_FOREGROUND);
        put("Table.background", WHITE);
        put("Table.foreground", TEXT);
        put("Table.selectionBackground", BLUE);
        put("Table.selectionForeground", WHITE);
        put("Table.gridColor", BORDER);
        put("TableHeader.background", BACKGROUND);
        put("TableHeader.foreground", DARK_BLUE);
        put("TabbedPane.background", BACKGROUND);
        put("TabbedPane.foreground", TEXT);
        put("TabbedPane.selected", WHITE);
        put("List.background", WHITE);
        put("List.foreground", TEXT);
        put("List.selectionBackground", BLUE);
        put("List.selectionForeground", WHITE);
        put("OptionPane.messageForeground", TEXT);
    }

    /** Applies readable palette colors and explicit hover, pressed, focus, and disabled states. */
    public static void styleButton(JButton button, Color background, Color foreground) {
        if (button.getClientProperty(PALETTE_KEY) != null) {
            throw new IllegalStateException("This button already has a UiTheme palette.");
        }
        button.setUI(new BasicButtonUI());
        button.setOpaque(true);
        button.setContentAreaFilled(true);
        button.setBorderPainted(true);
        button.setFocusPainted(false);
        button.setRolloverEnabled(true);
        button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        button.putClientProperty(BASE_BORDER_KEY, button.getBorder());
        button.putClientProperty(PALETTE_KEY, new ButtonPalette(background, readableForeground(background, foreground)));
        ChangeListener stateListener = event -> updateButton(button);
        button.getModel().addChangeListener(stateListener);
        button.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent event) { updateButton(button); }
            @Override public void focusLost(FocusEvent event) { updateButton(button); }
        });
        button.addPropertyChangeListener("enabled", event -> updateButton(button));
        updateButton(button);
    }

    /** Changes a themed button's normal palette, for example when navigation selection changes. */
    public static void setButtonPalette(JButton button, Color background, Color foreground) {
        if (!(button.getClientProperty(PALETTE_KEY) instanceof ButtonPalette)) {
            styleButton(button, background, foreground);
            return;
        }
        button.putClientProperty(PALETTE_KEY,
                new ButtonPalette(background, readableForeground(background, foreground)));
        updateButton(button);
    }

    public static void styleTextComponent(JTextComponent field) {
        field.setOpaque(true);
        field.setBackground(WHITE);
        field.setForeground(TEXT);
        field.setCaretColor(BLUE);
        field.setSelectionColor(BLUE);
        field.setSelectedTextColor(WHITE);
        if (field instanceof JTextField textField) {
            textField.setDisabledTextColor(DISABLED_FOREGROUND);
        }
    }

    public static void styleComboBox(JComboBox<?> comboBox) {
        comboBox.setBackground(WHITE);
        comboBox.setForeground(TEXT);
        comboBox.setRenderer(new BasicComboBoxRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                    boolean selected, boolean focused) {
                Component component = super.getListCellRendererComponent(list, value, index, selected, focused);
                component.setBackground(selected ? BLUE : WHITE);
                component.setForeground(selected ? WHITE : TEXT);
                return component;
            }
        });
    }

    public static void styleTable(JTable table) {
        table.setOpaque(true);
        table.setBackground(WHITE);
        table.setForeground(TEXT);
        table.setSelectionBackground(BLUE);
        table.setSelectionForeground(WHITE);
        table.setGridColor(BORDER);
        table.getTableHeader().setOpaque(true);
        table.getTableHeader().setBackground(BACKGROUND);
        table.getTableHeader().setForeground(DARK_BLUE);
    }

    private static void updateButton(JButton button) {
        Object value = button.getClientProperty(PALETTE_KEY);
        if (!(value instanceof ButtonPalette palette)) return;

        Color background;
        Color foreground;
        if (!button.isEnabled()) {
            background = DISABLED_BACKGROUND;
            foreground = DISABLED_FOREGROUND;
        } else if (button.getModel().isPressed() && button.getModel().isArmed()) {
            background = darken(palette.background(), 0.16f);
            foreground = readableForeground(background, palette.foreground());
        } else if (button.getModel().isRollover()) {
            background = darken(palette.background(), 0.08f);
            foreground = readableForeground(background, palette.foreground());
        } else {
            background = palette.background();
            foreground = palette.foreground();
        }
        button.setBackground(background);
        button.setForeground(foreground);
        button.setBorder(button.hasFocus()
                ? BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(TURQUOISE, 2), baseBorder(button))
                : baseBorder(button));
    }

    private static Border baseBorder(JButton button) {
        Object border = button.getClientProperty(BASE_BORDER_KEY);
        return border instanceof Border saved ? saved : BorderFactory.createEmptyBorder(8, 12, 8, 12);
    }

    private static Color readableForeground(Color background, Color preferred) {
        if (contrast(background, preferred) >= 4.5) return preferred;
        Color best = TEXT;
        if (contrast(background, NAVY) > contrast(background, best)) best = NAVY;
        if (contrast(background, WHITE) > contrast(background, best)) best = WHITE;
        return best;
    }

    private static Color darken(Color color, float amount) {
        return new Color(Math.max(0, Math.round(color.getRed() * (1 - amount))),
                Math.max(0, Math.round(color.getGreen() * (1 - amount))),
                Math.max(0, Math.round(color.getBlue() * (1 - amount))));
    }

    private static double contrast(Color first, Color second) {
        double a = luminance(first);
        double b = luminance(second);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    private static double luminance(Color color) {
        return 0.2126 * linear(color.getRed()) + 0.7152 * linear(color.getGreen()) + 0.0722 * linear(color.getBlue());
    }

    private static double linear(int component) {
        double value = component / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }

    private static void put(String key, Color color) { UIManager.put(key, color); }

    private record ButtonPalette(Color background, Color foreground) { }
}
