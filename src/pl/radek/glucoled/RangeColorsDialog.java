package pl.radek.glucoled;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JColorChooser;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSeparator;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;

/** Okno "Zakres i kolory": progi wartości i kolory (próbki w kwadracikach). */
final class RangeColorsDialog extends JDialog {
    private final JSpinner vl = spinner(Colors.veryLow), tb = spinner(Colors.targetBottom),
            tt = spinner(Colors.targetTop), vh = spinner(Colors.veryHigh);
    private final ColorButton cv = new ColorButton(Colors.very), chl = new ColorButton(Colors.highLow),
            ct = new ColorButton(Colors.target), co = new ColorButton(Colors.obsolete);
    private final JLabel status = new JLabel(" ");
    private boolean saved;

    RangeColorsDialog(Window owner) {
        super(owner, L.t("GlucoLED - zakres i kolory", "GlucoLED - range and colors"), ModalityType.APPLICATION_MODAL);
        setAlwaysOnTop(true);
        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(3, 4, 3, 4);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        int y = 0;

        y = header(p, c, y, L.t("Zakres", "Target range"));
        y = row(p, c, y, L.t("Bardzo niski cukier", "Very low glucose"),
                L.t("Poniżej tej wartości: kolor bardzo niski/wysoki", "Below this value: very high/low color"), vl);
        y = row(p, c, y, L.t("Dolna granica zakresu", "Target bottom glucose"),
                L.t("Poniżej tej wartości: kolor niski/wysoki", "Below this value: high/low color"), tb);
        y = row(p, c, y, L.t("Górna granica zakresu", "Target top glucose"),
                L.t("Powyżej tej wartości: kolor niski/wysoki", "Above this value: high/low color"), tt);
        y = row(p, c, y, L.t("Bardzo wysoki cukier", "Very high glucose"),
                L.t("Powyżej tej wartości: kolor bardzo niski/wysoki", "Above this value: very high/low color"), vh);

        c.gridx = 0; c.gridy = y++; c.gridwidth = 2;
        p.add(new JSeparator(), c);
        c.gridwidth = 1;

        y = header(p, c, y, L.t("Kolory", "Colors"));
        y = row(p, c, y, L.t("Kolor bardzo wysoki/niski", "Very high/low color"),
                L.t("Dla bardzo wysokich i bardzo niskich wartości", "For very high and very low values"), cv);
        y = row(p, c, y, L.t("Kolor wysoki/niski", "High/low color"),
                L.t("Dla wysokich i niskich wartości", "For high and low values"), chl);
        y = row(p, c, y, L.t("Kolor w zakresie", "Target color"),
                L.t("Dla wartości w zakresie", "For values in the target range"), ct);
        y = row(p, c, y, L.t("Kolor nieaktualnej wartości", "Obsolete value color"),
                L.t("Gdy brak nowych odczytów", "When there are no new readings"), co);

        JLabel note = new JLabel(L.t("<html><i>Linie 70 i 180 na wykresie się nie zmieniają.</i></html>",
                "<html><i>The 70 and 180 lines on the chart do not change.</i></html>"));
        c.gridx = 0; c.gridy = y++; c.gridwidth = 2;
        p.add(note, c);
        status.setForeground(new Color(190, 0, 0));
        c.gridy = y++;
        p.add(status, c);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton def = new JButton(L.t("Domyślne", "Defaults"));
        JButton save = new JButton(L.t("Zapisz", "Save"));
        JButton cancel = new JButton(L.t("Anuluj", "Cancel"));
        buttons.add(def);
        buttons.add(save);
        buttons.add(cancel);
        c.gridy = y;
        p.add(buttons, c);

        def.addActionListener(e -> {
            vl.setValue(Colors.DEF_VERY_LOW);
            tb.setValue(Colors.DEF_TARGET_BOTTOM);
            tt.setValue(Colors.DEF_TARGET_TOP);
            vh.setValue(Colors.DEF_VERY_HIGH);
            cv.set(Colors.DEF_VERY);
            chl.set(Colors.DEF_HIGH_LOW);
            ct.set(Colors.DEF_TARGET);
            co.set(Colors.DEF_OBSOLETE);
            status.setText(" ");
        });
        save.addActionListener(e -> doSave());
        cancel.addActionListener(e -> dispose());
        getRootPane().setDefaultButton(save);

        setContentPane(p);
        pack();
        setResizable(false);
        setLocationRelativeTo(null);
    }

    boolean showDialog() {
        setVisible(true);
        return saved;
    }

    private void doSave() {
        int a = (Integer) vl.getValue(), b = (Integer) tb.getValue(), t = (Integer) tt.getValue(), d = (Integer) vh.getValue();
        if (!(a <= b && b < t && t <= d)) {
            status.setText(L.t("Wartości muszą spełniać: bardzo niski ≤ dolna < górna ≤ bardzo wysoki",
                    "Values must satisfy: very low ≤ bottom < top ≤ very high"));
            pack();
            return;
        }
        Colors.save(a, b, t, d, cv.color, chl.color, ct.color, co.color);
        Log.add(L.t("Zakres: ", "Range: ") + a + "/" + b + "/" + t + "/" + d + L.t(", kolory: ", ", colors: ")
                + Colors.hex(cv.color) + " " + Colors.hex(chl.color) + " " + Colors.hex(ct.color) + " " + Colors.hex(co.color));
        saved = true;
        dispose();
    }

    private static JSpinner spinner(int v) {
        JSpinner s = new JSpinner(new SpinnerNumberModel(v, 40, 400, 1));
        ((JSpinner.DefaultEditor) s.getEditor()).getTextField().setColumns(4);
        return s;
    }

    private static int header(JPanel p, GridBagConstraints c, int y, String text) {
        JLabel l = new JLabel(text);
        l.setFont(l.getFont().deriveFont(Font.BOLD, l.getFont().getSize() + 2f));
        l.setForeground(new Color(40, 100, 200));
        c.gridx = 0; c.gridy = y; c.gridwidth = 2;
        p.add(l, c);
        c.gridwidth = 1;
        return y + 1;
    }

    private static int row(JPanel p, GridBagConstraints c, int y, String title, String desc, Component field) {
        JLabel l = new JLabel("<html><b>" + title + "</b><br><font color='#666666'>" + desc + "</font></html>");
        c.gridx = 0; c.gridy = y; c.weightx = 1;
        p.add(l, c);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        right.add(field);
        if (field instanceof JSpinner) right.add(new JLabel("mg/dL"));
        c.gridx = 1; c.weightx = 0;
        p.add(right, c);
        return y + 1;
    }

    /** Przycisk z próbką koloru w kwadraciku; klik otwiera wybór koloru. */
    private final class ColorButton extends JButton {
        int color;

        ColorButton(int rgb) {
            color = rgb & 0xFFFFFF;
            setIcon(new Icon() {
                @Override
                public void paintIcon(Component comp, Graphics g, int x, int y) {
                    g.setColor(new Color(color));
                    g.fillRect(x, y, 26, 26);
                    g.setColor(Color.DARK_GRAY);
                    g.drawRect(x, y, 25, 25);
                }

                @Override
                public int getIconWidth() {
                    return 26;
                }

                @Override
                public int getIconHeight() {
                    return 26;
                }
            });
            setFocusPainted(false);
            setContentAreaFilled(false);
            setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
            setToolTipText("#" + Colors.hex(color));
            addActionListener(e -> {
                Color chosen = JColorChooser.showDialog(RangeColorsDialog.this, L.t("Wybierz kolor", "Choose a color"),
                        new Color(color));
                if (chosen != null) set(chosen.getRGB());
            });
        }

        void set(int rgb) {
            color = rgb & 0xFFFFFF;
            setToolTipText("#" + Colors.hex(color));
            repaint();
        }
    }
}
