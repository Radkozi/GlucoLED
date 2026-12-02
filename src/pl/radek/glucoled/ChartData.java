package pl.radek.glucoled;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** Historia odczytów do wykresu (do 4,5 h), w pliku %APPDATA%\GlucoLED\chart.txt. */
final class ChartData {
    private ChartData() {}

    static final long KEEP_MS = 4 * 3_600_000L + 30 * 60_000L;
    /** Odczyty bliżej siebie niż tyle traktujemy jako ten sam (np. z /graph i z bieżącego). */
    private static final long SAME_MS = 30_000L;

    private static final TreeMap<Long, Integer> pts = new TreeMap<>();
    private static boolean loaded;

    private static File file() {
        return new File(Settings.dir(), "chart.txt");
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        try {
            File f = file();
            if (!f.exists()) return;
            for (String line : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
                String[] a = line.trim().split(",");
                if (a.length == 2) pts.put(Long.parseLong(a[0]), Integer.parseInt(a[1]));
            }
        } catch (Exception e) {
            Log.add("chart.txt: " + e.getMessage());
        }
    }

    private static void save() {
        StringBuilder sb = new StringBuilder();
        for (var e : pts.entrySet()) sb.append(e.getKey()).append(',').append(e.getValue()).append('\n');
        try {
            Files.write(file().toPath(), sb.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            Log.add("chart.txt: " + e.getMessage());
        }
    }

    /** Dodaje odczyty (czas UTC ms, mg/dL). */
    static synchronized void add(List<TrendCalc.Point> list) {
        load();
        boolean changed = false;
        for (TrendCalc.Point p : list) {
            if (p.v <= 0) continue;
            Long lo = pts.floorKey(p.t + SAME_MS);
            if (lo != null && Math.abs(lo - p.t) <= SAME_MS) continue;
            Long hi = pts.ceilingKey(p.t - SAME_MS);
            if (hi != null && Math.abs(hi - p.t) <= SAME_MS) continue;
            pts.put(p.t, p.v);
            changed = true;
        }
        long cut = System.currentTimeMillis() - KEEP_MS;
        while (!pts.isEmpty() && pts.firstKey() < cut) {
            pts.pollFirstEntry();
            changed = true;
        }
        if (changed) save();
    }

    static synchronized List<TrendCalc.Point> points() {
        load();
        List<TrendCalc.Point> out = new ArrayList<>(pts.size());
        for (var e : pts.entrySet()) out.add(new TrendCalc.Point(e.getKey(), e.getValue()));
        return out;
    }

    static synchronized void clear() {
        pts.clear();
        loaded = true;
        save();
    }
}
