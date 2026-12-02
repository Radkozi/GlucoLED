package pl.radek.glucoled;

import javax.swing.JComponent;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/** Matryca LED (np. 64x16 lub 64x32) rysowana jako okrągłe diody na czarnym tle. */
final class LedPanel extends JComponent {
    /** Źródło obrazu: tablica w*h kolorów RGB. */
    interface Source {
        int[] pixels(long now);
    }

    final int W, H;
    private final Source source;
    private volatile GlucoseData data;
    private int led = Settings.ledSize();

    /** Skala diody względem głównego wyświetlacza (wykres 128x64: 0.5). */
    private final float scale;

    LedPanel(int w, int h, Source source) {
        this(w, h, 1f, source);
    }

    LedPanel(int w, int h, float scale, Source source) {
        this.W = w;
        this.H = h;
        this.scale = scale;
        this.source = source;
    }

    void setData(GlucoseData d) {
        data = d;
        repaint();
    }

    GlucoseData data() {
        return data;
    }

    void setLedSize(int s) {
        led = s;
        revalidate();
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(Math.round(W * led * scale), Math.round(H * led * scale));
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, getWidth(), getHeight());

        int[] px = source.pixels(System.currentTimeMillis());
        boolean showOff = Settings.showOff();
        float s = led * scale;
        float dot = s * 0.72f;           // średnica diody
        float off = (s - dot) / 2f;
        float glow = s * 0.98f;
        float goff = (s - glow) / 2f;
        Color offColor = new Color(22, 22, 26);

        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int c = px[y * W + x] & 0xFFFFFF;
                float cx = x * s, cy = y * s;
                if (c == 0) {
                    if (showOff && s >= 2) {
                        g.setColor(offColor);
                        g.fill(new java.awt.geom.Ellipse2D.Float(cx + off, cy + off, dot, dot));
                    }
                    continue;
                }
                int r = (c >> 16) & 0xFF, gg = (c >> 8) & 0xFF, b = c & 0xFF;
                // delikatna poświata
                g.setColor(new Color(r, gg, b, 55));
                g.fill(new java.awt.geom.Ellipse2D.Float(cx + goff, cy + goff, glow, glow));
                // dioda
                g.setColor(new Color(r, gg, b));
                g.fill(new java.awt.geom.Ellipse2D.Float(cx + off, cy + off, dot, dot));
                // jasny środek
                if (s >= 6) {
                    float hs = dot * 0.4f;
                    g.setColor(new Color(Math.min(255, r + 90), Math.min(255, gg + 90), Math.min(255, b + 90), 150));
                    g.fill(new java.awt.geom.Ellipse2D.Float(cx + s / 2f - hs / 2f, cy + s / 2f - hs / 2f, hs, hs));
                }
            }
        }
        g.dispose();
    }
}
