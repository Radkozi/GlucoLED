package pl.radek.glucoled;

import java.util.Calendar;
import java.util.List;

/** Wykres trendu na matrycy (domyślnie 64x32): linia z ostatnich 1-4 h. */
final class ChartRenderer {
    private ChartRenderer() {}

    static final int LO = 40;              // dół skali [mg/dL]
    static final int HI = 300;             // góra skali [mg/dL]
    static final int HI_EXT = 400;         // góra, gdy na wykresie jest wartość > 300
    /** Brakujące kolumny uzupełniamy między odczytami oddalonymi o max tyle (dane /graph co 5-15 min). */
    static final long INTERP_MAX_MS = 20 * 60_000L;
    /** Ostatni odczyt rysujemy do prawej krawędzi, jeśli nie jest starszy niż tyle. */
    static final long TAIL_MAX_MS = 5 * 60_000L;

    private static final int GREEN = rgb(0, 255, 60);
    private static final int YELLOW = rgb(255, 200, 0);
    private static final int ORANGE = rgb(255, 80, 0);
    private static final int RED = rgb(255, 0, 0);
    private static final int LINE_LOW = rgb(110, 0, 0);       // przerywana linia 70
    private static final int LINE_HIGH = rgb(110, 85, 0);     // przerywana linia 180
    private static final int TICK = rgb(90, 90, 90);          // znacznik pełnej godziny

    static int colorFor(int mgdl) {
        if (mgdl < Renderer.RANGE_LOW) return RED;
        if (mgdl > 250) return ORANGE;
        if (mgdl > Renderer.RANGE_HIGH) return YELLOW;
        return GREEN;
    }

    static int[] render(List<TrendCalc.Point> pts, long now, int hours, int w, int h, int brightness, boolean rangeLines) {
        int[] px = new int[w * h];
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
        int hi = max > HI ? HI_EXT : HI;

        // linie zakresu 70 i 180 (co druga dioda)
        int rLow = row(Renderer.RANGE_LOW, hi, h), rHigh = row(Renderer.RANGE_HIGH, hi, h);
        for (int x = 0; rangeLines && x < w; x += 2) {
            px[rLow * w + x] = Renderer.scale(LINE_LOW, brightness);
            px[rHigh * w + x] = Renderer.scale(LINE_HIGH, brightness);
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
            int r = row(val[c], hi, h);
            int color = Renderer.scale(colorFor(val[c]), brightness);
            if (prevRow < 0) {
                px[r * w + c] = color;
            } else {
                int mid = (prevRow + r) / 2;
                int prevColor = Renderer.scale(colorFor(val[c - 1]), brightness);
                fillV(px, w, c - 1, prevRow, mid, prevColor);
                fillV(px, w, c, mid, r, color);
            }
            prevRow = r;
        }
        return px;
    }

    private static int row(int mgdl, int hi, int h) {
        int v = Math.max(LO, Math.min(hi, mgdl));
        return Math.round((float) (hi - v) * (h - 1) / (hi - LO));
    }

    private static void fillV(int[] px, int w, int x, int r0, int r1, int color) {
        int a = Math.min(r0, r1), b = Math.max(r0, r1);
        for (int r = a; r <= b; r++) px[r * w + x] = color;
    }

    private static int rgb(int r, int g, int b) {
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
