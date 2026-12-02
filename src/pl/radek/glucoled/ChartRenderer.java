package pl.radek.glucoled;

import java.util.Calendar;
import java.util.List;

/** Wykres trendu na matrycy (domyślnie 64x32): linia z ostatnich 1-4 h. */
final class ChartRenderer {
    private ChartRenderer() {}

    static final int LO = 40;              // dół skali [mg/dL]
    static final int HI = 300;             // góra skali [mg/dL]
    static final int HI_EXT = 400;         // góra, gdy na wykresie jest wartość > 300
    /** Skala automatyczna: zapas nad maks. i pod min. */
    static final int AUTO_MARGIN = 10;
    static boolean autoScale = false;
    /** Skala automatyczna zawsze obejmuje co najmniej ten przedział (linie 70 i 180 widoczne). */
    static final int AUTO_MIN_LO = 60, AUTO_MIN_HI = 190;
    /** Delikatne pionowe linie pełnych godzin. */
    static boolean hourLines = true;
    private static final int HOUR_LINE = rgb(38, 38, 46);
    /** Brakujące kolumny uzupełniamy między odczytami oddalonymi o max tyle (dane /graph co 5-15 min). */
    static final long INTERP_MAX_MS = 20 * 60_000L;
    /** Ostatni odczyt rysujemy do prawej krawędzi, jeśli nie jest starszy niż tyle. */
    static final long TAIL_MAX_MS = 5 * 60_000L;

    private static final int LINE_LOW = rgb(110, 0, 0);       // przerywana linia 70
    private static final int LINE_HIGH = rgb(110, 85, 0);     // przerywana linia 180
    private static final int TICK = rgb(90, 90, 90);          // znacznik pełnej godziny

    static int colorFor(int mgdl) {
        return Colors.forMgdl(mgdl);
    }

    static int[] render(List<TrendCalc.Point> pts, long now, int hours, int w, int h, int brightness, boolean rangeLines) {
        return render(pts, now, hours, w, h, brightness, rangeLines, false, false);
    }

    private static final int LABEL = rgb(120, 120, 120);
    private static final int LABEL_LOW = rgb(150, 30, 30);
    private static final int LABEL_HIGH = rgb(150, 115, 0);

    /**
     * @param labels opisy osi: godziny pod wykresem, 70 i 180 przy liniach zakresu
     * @param thick  linia o grubości 2 diod
     */
    static int[] render(List<TrendCalc.Point> pts, long now, int hours, int w, int h0, int brightness,
                        boolean rangeLines, boolean labels, boolean thick) {
        int[] px = new int[w * h0];
        int h = labels ? h0 - 7 : h0;   // wysokość pola wykresu (pod spodem 7 wierszy na godziny)
        long span = hours * 3_600_000L;
        long start = now - span;

        // wartości dla kolumn
        int[] val = new int[w];
        int max = 0;
        for (int c = 0; c < w; c++) {
            long t0 = start + span * c / w, t1 = start + span * (c + 1) / w, tc = (t0 + t1) / 2;
            long sum = 0;
            int n = 0;
            TrendCalc.Point prev = null, next = null;
            for (TrendCalc.Point p : pts) {
                if (p.t >= t0 && p.t < t1) {
                    sum += p.v;
                    n++;
                }
                if (p.t <= tc && (prev == null || p.t > prev.t)) prev = p;
                if (p.t >= tc && (next == null || p.t < next.t)) next = p;
            }
            if (n > 0) {
                val[c] = Math.round((float) sum / n);
            } else if (prev != null && next != null && next.t - prev.t <= INTERP_MAX_MS) {
                float f = next.t == prev.t ? 0f : (float) (tc - prev.t) / (next.t - prev.t);
                val[c] = Math.round(prev.v + (next.v - prev.v) * f);
            } else if (prev != null && next == null && tc - prev.t <= TAIL_MAX_MS) {
                val[c] = prev.v;
            }
            max = Math.max(max, val[c]);
        }
        int hi = max > HI ? HI_EXT : HI, lo = LO;
        if (autoScale) {
            int min = Integer.MAX_VALUE;
            for (int v : val) if (v > 0) min = Math.min(min, v);
            lo = AUTO_MIN_LO;
            hi = AUTO_MIN_HI;
            if (max > 0) {
                if (min - AUTO_MARGIN < lo) lo = Math.max(20, (min - AUTO_MARGIN) / 10 * 10);
                if (max + AUTO_MARGIN > hi) hi = Math.min(450, (max + AUTO_MARGIN + 9) / 10 * 10);
            }
        }
        final int fLo = lo;

        // delikatne pionowe linie pełnych godzin (pod wszystkim innym)
        if (hourLines) {
            Calendar hc = Calendar.getInstance();
            hc.setTimeInMillis(start);
            hc.set(Calendar.MINUTE, 0);
            hc.set(Calendar.SECOND, 0);
            hc.set(Calendar.MILLISECOND, 0);
            hc.add(Calendar.HOUR_OF_DAY, 1);
            int lc = Renderer.scale(HOUR_LINE, brightness);
            while (hc.getTimeInMillis() <= now) {
                int x = (int) ((hc.getTimeInMillis() - start) * w / span);
                if (x >= 0 && x < w) for (int y = 0; y < h; y++) px[y * w + x] = lc;
                hc.add(Calendar.HOUR_OF_DAY, 1);
            }
        }

        // linie zakresu 70 i 180 (co druga dioda)
        int rLow = row(Renderer.RANGE_LOW, fLo, hi, h), rHigh = row(Renderer.RANGE_HIGH, fLo, hi, h);
        boolean lowIn = Renderer.RANGE_LOW >= lo && Renderer.RANGE_LOW <= hi;
        boolean highIn = Renderer.RANGE_HIGH >= lo && Renderer.RANGE_HIGH <= hi;
        for (int x = 0; rangeLines && x < w; x += 2) {
            if (lowIn) px[rLow * w + x] = Renderer.scale(LINE_LOW, brightness);
            if (highIn) px[rHigh * w + x] = Renderer.scale(LINE_HIGH, brightness);
        }

        if (labels && rangeLines && lowIn && highIn) {
            drawText(px, w, h0, "180", 1, rHigh - 6, Renderer.scale(LABEL_HIGH, brightness));
            drawText(px, w, h0, "70", 1, rLow - 6, Renderer.scale(LABEL_LOW, brightness));
        }

        // znaczniki pełnych godzin (czas lokalny) na dolnej krawędzi
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(start);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.add(Calendar.HOUR_OF_DAY, 1);
        while (cal.getTimeInMillis() <= now) {
            int x = (int) ((cal.getTimeInMillis() - start) * w / span);
            if (x >= 0 && x < w) {
                px[(h - 1) * w + x] = Renderer.scale(TICK, brightness);
                px[(h - 2) * w + x] = Renderer.scale(TICK, brightness);
                if (labels) {
                    String t = String.format("%02d", cal.get(Calendar.HOUR_OF_DAY));
                    int tw = textWidth(t);
                    int tx = Math.max(0, Math.min(w - tw, x - tw / 2));
                    drawText(px, w, h0, t, tx, h0 - 5, Renderer.scale(LABEL, brightness));
                }
            }
            cal.add(Calendar.HOUR_OF_DAY, 1);
        }

        // linia trendu: pionowe skoki dzielone po połowie między sąsiednie kolumny, żeby była ciągła
        int prevRow = -1;
        for (int c = 0; c < w; c++) {
            if (val[c] <= 0) {
                prevRow = -1;
                continue;
            }
            int r = row(val[c], fLo, hi, h);
            int color = Renderer.scale(colorFor(val[c]), brightness);
            if (prevRow < 0) {
                fillV(px, w, h, c, r, r, color, thick);
            } else {
                int mid = (prevRow + r) / 2;
                int prevColor = Renderer.scale(colorFor(val[c - 1]), brightness);
                fillV(px, w, h, c - 1, prevRow, mid, prevColor, thick);
                fillV(px, w, h, c, mid, r, color, thick);
            }
            prevRow = r;
        }
        return px;
    }

    private static int row(int mgdl, int lo, int hi, int h) {
        int v = Math.max(lo, Math.min(hi, mgdl));
        return Math.round((float) (hi - v) * (h - 1) / (hi - lo));
    }

    private static void fillV(int[] px, int w, int h, int x, int r0, int r1, int color, boolean thick) {
        int a = Math.min(r0, r1), b = Math.max(r0, r1);
        if (thick) b = Math.min(h - 1, b + 1);
        for (int r = a; r <= b; r++) px[r * w + x] = color;
    }

    static int textWidth(String t) {
        int wsum = 0;
        for (int i = 0; i < t.length(); i++) {
            int idx = Renderer.SMALL_CHARS.indexOf(t.charAt(i));
            wsum += (i > 0 ? 1 : 0) + (idx >= 0 ? Renderer.smallGlyphW(idx) : 3);
        }
        return wsum;
    }

    /** Tekst małą czcionką 3x5 z GlucoLED. */
    static void drawText(int[] px, int w, int h, String t, int x, int y, int color) {
        for (int i = 0; i < t.length(); i++) {
            if (i > 0) x += 1;
            int idx = Renderer.SMALL_CHARS.indexOf(t.charAt(i));
            int gw = 3;
            if (idx >= 0) {
                String g = Renderer.SMALL_GLYPHS[idx];
                gw = Renderer.smallGlyphW(idx);
                for (int row = 0; row < 5; row++)
                    for (int col = 0; col < gw; col++) {
                        int xx = x + col, yy = y + row;
                        if (g.charAt(row * gw + col) == '#' && xx >= 0 && xx < w && yy >= 0 && yy < h)
                            px[yy * w + xx] = color;
                    }
            }
            x += gw;
        }
    }

    private static int rgb(int r, int g, int b) {
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
