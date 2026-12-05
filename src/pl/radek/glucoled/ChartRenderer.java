package pl.radek.glucoled;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Wykres trendu na matrycy: linia z ostatnich 1-4 h.
 * Z osią Y (yAxis): kolumny 0-14 = opisy wartości, kolumna 15 = przerwa, reszta = wykres.
 */
final class ChartRenderer {
    private ChartRenderer() {}

    static final int LO = 40;              // dół skali stałej [mg/dL]
    static final int HI = 300;             // góra skali stałej [mg/dL]
    static final int HI_EXT = 400;         // góra, gdy na wykresie jest wartość > 300
    /** Skala automatyczna: zapas nad maks. i pod min. */
    static final int AUTO_MARGIN = 10;
    /** Skala automatyczna zawsze obejmuje co najmniej ten przedział (linie 70 i 180 widoczne). */
    static final int AUTO_MIN_LO = 60, AUTO_MIN_HI = 190;
    /** Szerokość pola opisów osi Y (+1 kolumna przerwy). */
    static final int AXIS_W = 15;

    static boolean autoScale = false;
    static boolean hourLines = true;

    /** Brakujące kolumny uzupełniamy między odczytami oddalonymi o max tyle (dane /graph co 5-15 min). */
    static final long INTERP_MAX_MS = 20 * 60_000L;
    /** Ostatni odczyt rysujemy do prawej krawędzi, jeśli nie jest starszy niż tyle. */
    static final long TAIL_MAX_MS = 5 * 60_000L;

    private static final int LINE_LOW = rgb(110, 0, 0);       // przerywana linia 70
    private static final int LINE_HIGH = rgb(110, 85, 0);     // przerywana linia 180
    private static final int HOUR_LINE = rgb(62, 62, 80);     // linia pełnej godziny
    private static final int TICK = rgb(120, 120, 135);       // znacznik godziny na dole
    private static final int AXIS_RED = rgb(255, 0, 0);       // opisy 70 i 180
    private static final int AXIS_GRAY = rgb(130, 130, 130);  // pozostałe opisy

    static int colorFor(int mgdl) {
        return Colors.forMgdl(mgdl);
    }

    /** @param yAxis opisy wartości po lewej (kolumny 0-14) */
    static int[] render(List<TrendCalc.Point> pts, long now, int hours, int w, int h, int brightness,
                        boolean rangeLines, boolean yAxis) {
        int[] px = new int[w * h];
        int x0 = yAxis ? AXIS_W + 1 : 0;   // początek pola wykresu
        int pw = w - x0;                    // szerokość pola wykresu
        long span = hours * 3_600_000L;
        long start = now - span;

        // wartości dla kolumn
        int[] val = new int[pw];
        int max = 0, min = Integer.MAX_VALUE;
        for (int c = 0; c < pw; c++) {
            long t0 = start + span * c / pw, t1 = start + span * (c + 1) / pw, tc = (t0 + t1) / 2;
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
            if (val[c] > 0) {
                max = Math.max(max, val[c]);
                min = Math.min(min, val[c]);
            }
        }

        // skala
        int lo = LO, hi = max > HI ? HI_EXT : HI;
        if (autoScale) {
            lo = AUTO_MIN_LO;
            hi = AUTO_MIN_HI;
            if (max > 0) {
                if (min - AUTO_MARGIN < lo) lo = Math.max(20, (min - AUTO_MARGIN) / 10 * 10);
                if (max + AUTO_MARGIN > hi) hi = Math.min(450, (max + AUTO_MARGIN + 9) / 10 * 10);
            }
        }

        // linie pełnych godzin (pod wszystkim innym) i znaczniki na dole
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(start);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        cal.add(Calendar.HOUR_OF_DAY, 1);
        int lineC = Renderer.scale(HOUR_LINE, brightness), tickC = Renderer.scale(TICK, brightness);
        while (cal.getTimeInMillis() <= now) {
            int x = x0 + (int) ((cal.getTimeInMillis() - start) * pw / span);
            if (x >= x0 && x < w) {
                if (hourLines) for (int y = 0; y < h; y++) px[y * w + x] = lineC;
                px[(h - 1) * w + x] = tickC;
                px[(h - 2) * w + x] = tickC;
            }
            cal.add(Calendar.HOUR_OF_DAY, 1);
        }

        // przerywane linie 70 i 180
        boolean lowIn = Renderer.RANGE_LOW >= lo && Renderer.RANGE_LOW <= hi;
        boolean highIn = Renderer.RANGE_HIGH >= lo && Renderer.RANGE_HIGH <= hi;
        int rLow = row(Renderer.RANGE_LOW, lo, hi, h), rHigh = row(Renderer.RANGE_HIGH, lo, hi, h);
        for (int x = x0; rangeLines && x < w; x += 2) {
            if (lowIn) px[rLow * w + x] = Renderer.scale(LINE_LOW, brightness);
            if (highIn) px[rHigh * w + x] = Renderer.scale(LINE_HIGH, brightness);
        }

        if (yAxis) drawAxis(px, w, h, lo, hi, brightness);

        // linia trendu: pionowe skoki dzielone po połowie między sąsiednie kolumny, żeby była ciągła
        int prevRow = -1;
        for (int c = 0; c < pw; c++) {
            if (val[c] <= 0) {
                prevRow = -1;
                continue;
            }
            int r = row(val[c], lo, hi, h);
            int color = Renderer.scale(colorFor(val[c]), brightness);
            if (prevRow < 0) {
                px[r * w + x0 + c] = color;
            } else {
                int mid = (prevRow + r) / 2;
                int prevColor = Renderer.scale(colorFor(val[c - 1]), brightness);
                fillV(px, w, x0 + c - 1, prevRow, mid, prevColor);
                fillV(px, w, x0 + c, mid, r, color);
            }
            prevRow = r;
        }
        return px;
    }

    /**
     * Opisy osi Y: 70 i 180 zawsze (czerwone), pozostałe co "ładny" krok dobrany do skali,
     * tak żeby napisy się nie nakładały (min. 8 wierszy odstępu) i mieściły w polu.
     */
    private static void drawAxis(int[] px, int w, int h, int lo, int hi, int brightness) {
        List<int[]> labels = new ArrayList<>(); // {wartość, wiersz środka, czerwony?}
        for (int v : new int[]{Renderer.RANGE_HIGH, Renderer.RANGE_LOW})
            if (v >= lo && v <= hi) labels.add(new int[]{v, row(v, lo, hi, h), 1});

        final int minGap = 8;
        float rowsPerMg = (float) (h - 1) / (hi - lo);
        int step = 100;
        for (int s : new int[]{10, 20, 25, 50, 100}) {
            if (s * rowsPerMg >= minGap) {
                step = s;
                break;
            }
        }
        for (int v = hi / step * step; v >= lo; v -= step) {
            int r = row(v, lo, hi, h);
            if (r - 2 < 0 || r + 2 > h - 1) continue;
            boolean free = true;
            for (int[] l : labels)
                if (Math.abs(l[1] - r) < minGap) {
                    free = false;
                    break;
                }
            if (free) labels.add(new int[]{v, r, 0});
        }

        for (int[] l : labels) {
            String t = Integer.toString(l[0]);
            int ty = Math.max(0, Math.min(h - 5, l[1] - 2));
            int color = Renderer.scale(l[2] == 1 ? AXIS_RED : AXIS_GRAY, brightness);
            drawText(px, w, h, t, AXIS_W - textWidth(t), ty, color);
        }
    }

    private static int row(int mgdl, int lo, int hi, int h) {
        int v = Math.max(lo, Math.min(hi, mgdl));
        return Math.round((float) (hi - v) * (h - 1) / (hi - lo));
    }

    private static void fillV(int[] px, int w, int x, int r0, int r1, int color) {
        int a = Math.min(r0, r1), b = Math.max(r0, r1);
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
