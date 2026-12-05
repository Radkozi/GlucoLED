package pl.radek.glucoled;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Liczy tempo zmian glikemii [mg/dL/min] z ostatnich odczytów (regresja liniowa).
 * Historia trzymana jako tekst "czas,mgdl;czas,mgdl;..." (do zapisu w ustawieniach).
 * Czysta Java, bez API Androida.
 */
public final class TrendCalc {
    private TrendCalc() {}

    /** Ile historii trzymać. */
    static final long KEEP_MS = 30 * 60_000L;
    /** Okno, z którego liczymy trend (10 minut + zapas na opóźnienia). */
    static final long WINDOW_MS = 10 * 60_000L + 30_000L;
    /** Minimalna liczba odczytów w oknie. */
    static final int MIN_POINTS = 5;
    /** Minimalny rozrzut czasu odczytów w oknie. */
    static final long MIN_SPAN_MS = 5 * 60_000L;

    static final class Point {
        final long t;
        final int v;

        Point(long t, int v) {
            this.t = t;
            this.v = v;
        }
    }

    static List<Point> parse(String hist) {
        List<Point> list = new ArrayList<>();
        if (hist == null || hist.isEmpty()) return list;
        for (String part : hist.split(";")) {
            int c = part.indexOf(',');
            if (c <= 0) continue;
            try {
                list.add(new Point(Long.parseLong(part.substring(0, c)), Integer.parseInt(part.substring(c + 1))));
            } catch (NumberFormatException ignored) {
            }
        }
        return list;
    }

    static String format(List<Point> list) {
        StringBuilder sb = new StringBuilder();
        for (Point p : list) {
            if (sb.length() > 0) sb.append(';');
            sb.append(p.t).append(',').append(p.v);
        }
        return sb.toString();
    }

    /** Dodaje odczyt (ten sam czas = nadpisanie), sortuje i usuwa stare. */
    public static String add(String hist, long t, int mgdl) {
        List<Point> list = parse(hist);
        // odczyty z tej samej minuty traktujemy jak duplikat
        list.removeIf(p -> Math.abs(p.t - t) < 30_000L);
        list.add(new Point(t, mgdl));
        list.sort((a, b) -> Long.compare(a.t, b.t));
        long newest = list.get(list.size() - 1).t;
        list.removeIf(p -> newest - p.t > KEEP_MS);
        return format(list);
    }

    /** Nachylenie [mg/dL/min] z odczytów w oknie kończącym się w chwili t; NaN = za mało danych. */
    public static float rate(String hist, long t) {
        return rate(hist, t, WINDOW_MS);
    }

    /** Trend z ostatnich windowMs (styl strzałek może mieć inne okno niż 10 min). */
    public static float rate(String hist, long t, long windowMs) {
        List<Point> pts = new ArrayList<>();
        for (Point p : parse(hist))
            if (p.t <= t + 30_000L && t - p.t <= windowMs) pts.add(p);
        if (pts.size() < MIN_POINTS) return Float.NaN;
        long tMin = Long.MAX_VALUE, tMax = Long.MIN_VALUE;
        for (Point p : pts) {
            tMin = Math.min(tMin, p.t);
            tMax = Math.max(tMax, p.t);
        }
        if (tMax - tMin < MIN_SPAN_MS) return Float.NaN;

        double n = pts.size(), sx = 0, sy = 0, sxx = 0, sxy = 0;
        for (Point p : pts) {
            double x = (p.t - tMin) / 60000.0; // minuty
            sx += x;
            sy += p.v;
            sxx += x * x;
            sxy += x * p.v;
        }
        double den = n * sxx - sx * sx;
        if (den == 0) return Float.NaN;
        float slope = (float) ((n * sxy - sx * sy) / den);
        // zaokrąglenie do 0.01, żeby log był czytelny
        return Math.round(slope * 100f) / 100f;
    }

    static String fmt(float r) {
        return Float.isNaN(r) ? "brak" : String.format(Locale.US, "%.2f", r);
    }
}
