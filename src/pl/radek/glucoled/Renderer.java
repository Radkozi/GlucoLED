package pl.radek.glucoled;

import java.util.Locale;

/**
 * Rysuje odczyt glikemii na małej matrycy LED (np. 64x16).
 * Czysta Java (bez API Androida), zwraca piksele ARGB.
 */
public final class Renderer {

    // ---- Duża czcionka 4x7 (skalowana) ----
    private static final String[] BIG_DIGITS = {
            ".##.#..##..##..##..##..#.##.", // 0
            "..#..##...#...#...#...#..###", // 1
            ".##.#..#...#..#..#..#...####", // 2
            "###....#...#.##....#...####.", // 3
            "..#..##.#.#.#.#.####..#...#.", // 4
            "#####...###....#...##..#.##.", // 5
            ".##.#...#...###.#..##..#.##.", // 6
            "####...#..#...#..#...#...#..", // 7
            ".##.#..##..#.##.#..##..#.##.", // 8
            ".##.#..##..#.###...#...#.##.", // 9
    };
    private static final String BIG_MINUS = "............####............";

    // ---- Gładka czcionka 8x14 (dla ekranów o wysokości >= 16) ----
    // '#' = świecąca dioda; 'o' i '.' = zgaszona
    private static final String[][] HQ_DIGITS = {
            { // 0
                    "..####..", ".######.", "##o..o##", "##....##", "##....##", "##....##", "##....##",
                    "##....##", "##....##", "##....##", "##....##", "##o..o##", ".######.", "..####.."},
            { // 1
                    "...##...", "..###...", ".####...", "##o##...", "...##...", "...##...", "...##...",
                    "...##...", "...##...", "...##...", "...##...", "...##...", ".######.", ".######."},
            { // 2
                    "..####..", ".######.", "##o..o##", "......##", "......##", ".....o##", "....o##o",
                    "...o##o.", "..o##o..", ".o##o...", "o##o....", "##o.....", "########", "########"},
            { // 3
                    "..####..", ".######.", "##o..o##", "......##", "......##", ".....o##", "...####o",
                    "...####o", ".....o##", "......##", "......##", "##o..o##", ".######.", "..####.."},
            { // 4
                    "....o##.", "...o###.", "..o####.", ".o##o##.", "o##o.##.", "##o..##.", "##...##.",
                    "########", "########", ".....##.", ".....##.", ".....##.", ".....##.", ".....##."},
            { // 5
                    "########", "########", "##......", "##......", "##......", "######o.", "#######o",
                    ".....o##", "......##", "......##", "......##", "##o..o##", ".######.", "..####.."},
            { // 6
                    "..####..", ".######.", "##o..o##", "##......", "##......", "##o###o.", "########",
                    "###..o##", "##....##", "##....##", "##....##", "##o..o##", ".######.", "..####.."},
            { // 7
                    "########", "########", "......##", ".....o##", ".....##o", "....o##.", "....##o.",
                    "...o##..", "...##o..", "...##...", "..o##...", "..##o...", "..##....", "..##...."},
            { // 8
                    "..####..", ".######.", "##o..o##", "##....##", "##o..o##", ".######.", "..####..",
                    ".######.", "##o..o##", "##....##", "##....##", "##o..o##", ".######.", "..####.."},
            { // 9
                    "..####..", ".######.", "##o..o##", "##....##", "##....##", "##....##", "##o..###",
                    ".#######", "..###o##", "......##", "......##", "##o..o##", ".######.", "..####.."},
    };
    private static final String[] HQ_MINUS = {
            "........", "........", "........", "........", "........", "........", ".######.",
            ".######.", "........", "........", "........", "........", "........", "........"};

    // ---- Strzałki trendu 14x14 (projekt Radka, wg FreeStyle Libre) ----
    // Strzałki w górę to odbicie góra-dół strzałek w dół.
    private static final String[] ARROW_FLAT = { // zmienia się powoli
            "..............",
            "......##......",
            ".......##.....",
            "........##....",
            ".........##...",
            "..........##..",
            ".############.",
            ".############.",
            "..........##..",
            ".........##...",
            "........##....",
            ".......##.....",
            "......##......",
            ".............."
    };
    private static final String[] ARROW_FALLING = { // spada (1-2 mg/dL/min)
            "..............",
            "..#...........",
            ".###..........",
            "..###.........",
            "...###......#.",
            "....###....##.",
            ".....###...##.",
            "......###..##.",
            ".......###.##.",
            "........#####.",
            ".........####.",
            ".....########.",
            "....#########.",
            ".............."
    };
    private static final String[] ARROW_FALLING_FAST = { // szybko spada (>2 mg/dL/min)
            "..............",
            "......##......",
            "......##......",
            "......##......",
            "......##......",
            "......##......",
            ".#....##....#.",
            ".##...##...##.",
            "..##..##..##..",
            "...##.##.##...",
            "....######....",
            ".....####.....",
            "......##......",
            ".............."
    };

    private static final String[] ARROW_FALLING_VERY_FAST = { // bardzo szybko spada (>3 mg/dL/min)
            "..............",
            "..##......##..",
            "..##......##..",
            "..##......##..",
            "..##......##..",
            "..##......##..",
            "..##......##..",
            "..##......##..",
            "..##......##..",
            "#.##.#..#.##.#",
            "######..######",
            ".####....####.",
            "..##......##..",
            ".............."
    };
    private static final String[] NO_TREND = { // brak trendu
            "..............",
            "....######....",
            "...########...",
            "...##....##...",
            ".........##...",
            "........###...",
            ".......###....",
            "......###.....",
            "......##......",
            "......##......",
            "..............",
            "......##......",
            "......##......",
            ".............."
    };

    // ---- Mała czcionka 3x5 ----
    static final String SMALL_CHARS = "0123456789+-.mh?!:>";
    static final String[] SMALL_GLYPHS = {
            "####.##.##.####", // 0
            ".#.##..#..#.###", // 1
            "###..#####..###", // 2
            "###..####..####", // 3
            "#.##.####..#..#", // 4
            "####..###..####", // 5
            "####..####.####", // 6
            "###..#.#..#..#.", // 7
            "####.#####.####", // 8
            "####.####..####", // 9
            "....#.###.#....", // +
            "......###......", // -
            "#", // . (1 szer.)
            "..........####.#.#.##.#.#", // m (5 szer.)
            "#..#..###.##.##", // h
            "###..#.#.....#.", // ?
            ".#..#..#.....#.", // !
            ".#.#.", // : (1 szer.)
            "......#.####..#.....", // > mała strzałka w prawo (4 szer.)
    };

    private static final int GREEN = rgb(0, 255, 60);
    private static final int YELLOW = rgb(255, 200, 0);
    private static final int ORANGE = rgb(255, 80, 0);
    private static final int RED = rgb(255, 0, 0);
    private static final int GRAY = rgb(110, 110, 110);
    private static final int WHITE = rgb(255, 255, 255);
    private static final int DELTA_COLOR = rgb(150, 170, 255);
    private static final int CLOCK_COLOR = rgb(170, 170, 170);

    /** Po ilu minutach odczyt uznajemy za nieaktualny (szary). */
    public static final int STALE_MINUTES = 11;
    /** Okres migania strzałki przy prognozie niskiego cukru [ms]. */
    public static final long BLINK_MS = 3000;

    private final int w, h;
    private final int[] px;
    private boolean prediction = true;

    private Renderer(int w, int h) {
        this.w = w;
        this.h = h;
        this.px = new int[w * h];
        java.util.Arrays.fill(px, 0xFF000000);
    }

    /**
     * @param data       odczyt (null = brak danych)
     * @param now        bieżący czas [ms]
     * @param brightness 1..100 [%]
     * @param rotate180  obrót ekranu do góry nogami
     */
    public static int[] render(GlucoseData data, long now, int w, int h, int brightness, boolean rotate180) {
        return render(data, now, w, h, brightness, rotate180, true);
    }

    /** @param prediction true = prognoza za 20 min zamiast delty */
    public static int[] render(GlucoseData data, long now, int w, int h, int brightness, boolean rotate180,
                               boolean prediction) {
        Renderer r = new Renderer(w, h);
        r.prediction = prediction;
        r.draw(data, now);
        r.applyBrightness(brightness);
        if (rotate180) r.rotate();
        return r.px;
    }

    // ------------------------------------------------------------------

    private void draw(GlucoseData d, long now) {
        boolean hq = h >= 16;                       // gładka czcionka 8x14
        int s = hq ? Math.max(1, (h - 2) / 14) : Math.max(1, (h - 2) / 7); // skala dużej czcionki
        int bigH = (hq ? 14 : 7) * s;
        int y0 = (h - bigH) / 2;

        String valueText;
        int valueColor;
        float ageMin = Float.NaN;
        if (d == null) {
            valueText = "---";
            valueColor = Colors.obsoleteColor();
        } else {
            valueText = formatValue(d);
            ageMin = (now - d.time) / 60000f;
            valueColor = ageMin >= STALE_MINUTES ? Colors.obsoleteColor() : colorFor(d);
        }
        boolean stale = !Float.isNaN(ageMin) && ageMin >= STALE_MINUTES;

        // górna linia małej kolumny: delta, a przy starych danych - wiek odczytu na czerwono
        String topText;
        int topColor = DELTA_COLOR;
        if (d == null) {
            topText = "?";
        } else if (stale) {
            int m = (int) ageMin;
            topText = m < 100 ? m + "m" : (m / 60) + "h";
            topColor = RED;
        } else {
            topText = prediction && !Float.isNaN(d.rate) ? formatPrediction(d) : formatDelta(d);
        }
        // dolna linia: zegar
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(now);
        String clockText = String.format(Locale.US, "%02d:%02d",
                cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE));

        boolean hasArrow = d != null && !stale;    // przy braku trendu rysujemy "?"
        int level = 0;
        int arrowColor = WHITE;
        String[] sprite = null;
        if (hasArrow) {
            if (Float.isNaN(d.rate)) {
                sprite = NO_TREND;
            } else {
                level = trendLevel(d);
                sprite = arrowSprite(level);
                arrowColor = arrowColor(d, level);
                if (prediction) topColor = arrowColor == WHITE ? DELTA_COLOR : arrowColor;
            }
        }
        // powolne miganie strzałki, gdy za 20 min grozi niski cukier
        boolean blinkOff = d != null && predictsLow(d, now) && (now / BLINK_MS) % 2 == 1;
        int arrowW = hasArrow ? spriteWidth(sprite, bigH) : 0;
        int gap = Math.max(2, s);
        int digitGap = hq ? 2 : 1;

        int smallW = Math.max(smallWidth(topText), smallWidth(clockText));
        boolean showSmall = h >= 11;
        boolean showArrow = hasArrow;
        int valueW = bigWidth(valueText, s, hq, digitGap);

        // dopasowanie do szerokości: mniejsze odstępy, potem rezygnacja z elementów
        if (totalWidth(valueW, showArrow, arrowW, showSmall, smallW, gap) > w) gap = 1;
        if (totalWidth(valueW, showArrow, arrowW, showSmall, smallW, gap) > w && digitGap > 1) {
            digitGap = 1;
            valueW = bigWidth(valueText, s, hq, digitGap);
        }
        if (totalWidth(valueW, showArrow, arrowW, showSmall, smallW, gap) > w) showSmall = false;
        if (totalWidth(valueW, showArrow, arrowW, showSmall, smallW, gap) > w) showArrow = false;

        int x = 0; // wyrównanie do lewej krawędzi
        drawBig(valueText, x, y0, s, valueColor, hq, digitGap);
        x += valueW;
        if (showArrow) {
            x += gap;
            if (!blinkOff) drawSprite(sprite, x, y0, bigH, arrowColor);
            x += arrowW;
        }
        if (showSmall) {
            x += gap;
            if (!topText.isEmpty()) drawSmall(topText, x, y0, topColor);
            drawSmall(clockText, x, y0 + bigH - 5, CLOCK_COLOR);
        }
    }

    private static int totalWidth(int valueW, boolean arrow, int arrowSize, boolean small, int smallW, int gap) {
        int t = valueW;
        if (arrow) t += gap + arrowSize;
        if (small) t += gap + smallW;
        return t;
    }

    static String formatValue(GlucoseData d) {
        if (d.mmol) return String.format(Locale.US, "%.1f", d.value);
        return Integer.toString(Math.round(d.value));
    }

    static String formatDelta(GlucoseData d) {
        if (Float.isNaN(d.delta)) return "";
        if (d.mmol) {
            float v = Math.round(d.delta * 10f) / 10f;
            return (v >= 0 ? "+" : "") + String.format(Locale.US, "%.1f", v);
        }
        int v = Math.round(d.delta);
        return (v >= 0 ? "+" : "") + v;
    }

    static int colorFor(GlucoseData d) {
        int a = d.alarm;
        if ((a & 7) == 7) return RED;      // bardzo niski
        if ((a & 7) == 6) return ORANGE;   // bardzo wysoki
        if ((a & 3) == 3) return RED;      // niski
        if ((a & 3) == 2) return YELLOW;   // wysoki
        // brak bitów alarmu -> progi i kolory z ustawień (Zakres i kolory)
        return Colors.forMgdl(d.mgdl);
    }

    // ---- czcionki ----

    private static int bigWidth(String t, int s, boolean hq, int gap) {
        int dw = hq ? 8 : 4, dotW = hq ? 2 : 1;
        int wsum = 0;
        for (int i = 0; i < t.length(); i++) {
            if (i > 0) wsum += gap * s;
            wsum += (t.charAt(i) == '.' ? dotW : dw) * s;
        }
        return wsum;
    }

    private void drawBig(String t, int x, int y, int s, int color, boolean hq, int gap) {
        int dw = hq ? 8 : 4, rows = hq ? 14 : 7;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (i > 0) x += gap * s;
            if (c == '.') {
                int dotW = hq ? 2 : 1;
                fillRect(x, y + (rows - dotW) * s, dotW * s, dotW * s, color);
                x += dotW * s;
                continue;
            }
            for (int row = 0; row < rows; row++) {
                for (int col = 0; col < dw; col++) {
                    char p = glyphPixel(c, hq, row, col);
                    if (p == '#') fillRect(x + col * s, y + row * s, s, s, color);
                }
            }
            x += dw * s;
        }
    }

    private static char glyphPixel(char c, boolean hq, int row, int col) {
        if (hq) {
            String[] g = c == '-' ? HQ_MINUS : (c >= '0' && c <= '9' ? HQ_DIGITS[c - '0'] : null);
            if (g == null || col >= g[row].length()) return '.';
            return g[row].charAt(col);
        }
        String g = c == '-' ? BIG_MINUS : (c >= '0' && c <= '9' ? BIG_DIGITS[c - '0'] : null);
        return g == null ? '.' : g.charAt(row * 4 + col);
    }

    static int scale(int c, int percent) {
        return rgb(((c >> 16) & 0xFF) * percent / 100, ((c >> 8) & 0xFF) * percent / 100, (c & 0xFF) * percent / 100);
    }

    private static int smallWidth(String t) {
        int wsum = 0;
        for (int i = 0; i < t.length(); i++) {
            if (i > 0) wsum += 1;
            int idx = SMALL_CHARS.indexOf(t.charAt(i));
            wsum += idx >= 0 ? smallGlyphW(idx) : 3;
        }
        return wsum;
    }

    static int smallGlyphW(int idx) {
        return SMALL_GLYPHS[idx].length() / 5 == 0 ? 1 : SMALL_GLYPHS[idx].length() / 5;
    }

    private void drawSmall(String t, int x, int y, int color) {
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (i > 0) x += 1;
            if (c == '.') {
                set(x, y + 4, color);
                x += 1;
                continue;
            }
            int idx = SMALL_CHARS.indexOf(c);
            int gw = 3;
            if (idx >= 0) {
                String g = SMALL_GLYPHS[idx];
                gw = smallGlyphW(idx);
                for (int row = 0; row < 5; row++)
                    for (int col = 0; col < gw; col++)
                        if (g.charAt(row * gw + col) == '#') set(x + col, y + row, color);
            }
            x += gw;
        }
    }

    // ---- strzałka trendu ----

    // ---- Progi (mg/dL i mg/dL/min) ----
    static final int RANGE_LOW = 70;
    static final int RANGE_HIGH = 180;
    static final int NEAR_LOW = 90;          // spadek w stronę dolnej granicy
    static final int PREDICT_MIN = 20;       // prognoza na tyle minut
    static final float HYSTERESIS = 0.2f;
    private static final long HYST_MAX_GAP_MS = 15 * 60_000L;

    /** Sposób wyświetlania strzałek (Ustawienia > Strzałki trendu). */
    static volatile ArrowStyle arrowStyle = ArrowStyle.GDH;

    /** Poziom strzałki bez histerezy wg wybranego systemu (progi w mg/dL/min). */
    static int rawLevel(float rate) {
        return arrowStyle.level(rate);
    }

    /**
     * Histereza tylko dla trendu liczonego płynnie (np. co minutę z sensora).
     * Wartości całkowite to gotowe strzałki ze źródła (np. LibreLinkUp) i używamy ich wprost.
     */
    static int hystLevel(int prev, float rate, boolean smooth) {
        int raw = rawLevel(rate);
        if (!smooth && rate == Math.rint(rate)) return arrowStyle.clamp((int) rate);
        if (raw > prev && rawLevel(rate - HYSTERESIS) > prev) return rawLevel(rate - HYSTERESIS);
        if (raw < prev && rawLevel(rate + HYSTERESIS) < prev) return rawLevel(rate + HYSTERESIS);
        if (raw == prev) return raw;
        return prev;
    }

    // stan histerezy (zmienia się tylko przy nowym odczycie)
    private static long hystTime = -1;
    private static int hystLevel;
    private static float hystRate = Float.NaN;

    /** Po zmianie stylu strzałek: policz poziom od nowa. */
    static synchronized void resetTrend() {
        hystTime = -1;
        hystRate = Float.NaN;
    }

    static synchronized int trendLevel(GlucoseData d) {
        if (d.sample) return rawLevel(d.rate);
        // gotowa strzałka ze źródła (LibreLinkUp: -2..2) - bez przeliczania progów
        if (!d.rateCalc && d.rate == Math.rint(d.rate)) return arrowStyle.clamp((int) d.rate);
        if (d.time == hystTime && Float.compare(d.rate, hystRate) == 0) return hystLevel;
        boolean continuous = hystTime > 0 && d.time > hystTime && d.time - hystTime <= HYST_MAX_GAP_MS;
        int l = continuous ? hystLevel(hystLevel, d.rate, d.rateCalc) : rawLevel(d.rate);
        if (d.time >= hystTime) {
            hystTime = d.time;
            hystLevel = l;
            hystRate = d.rate;
        }
        return l;
    }

    static String[] arrowSprite(int level) {
        int a = Math.abs(level);
        if (a == 0) return ARROW_FLAT;
        String[] down = a == 1 ? ARROW_FALLING : a == 2 ? ARROW_FALLING_FAST : ARROW_FALLING_VERY_FAST;
        if (level < 0) return down;
        String[] up = new String[down.length];
        for (int i = 0; i < down.length; i++) up[i] = down[down.length - 1 - i];
        return up;
    }

    /** Prognoza w mg/dL za PREDICT_MIN minut (NaN = brak trendu). */
    static float predictMgdl(GlucoseData d) {
        if (Float.isNaN(d.rate)) return Float.NaN;
        return Math.max(0f, Math.min(999f, d.mgdl + d.rate * PREDICT_MIN));
    }

    /** Kolor strzałki: czerwony = za 20 min poniżej 70, żółty = w stronę granicy zakresu, biały = reszta. */
    static int arrowColor(GlucoseData d, int level) {
        float p = predictMgdl(d);
        if (Float.isNaN(p)) return WHITE;
        if (p < RANGE_LOW) return RED;
        if (level > 0 && p > RANGE_HIGH) return YELLOW;
        if (level < 0 && p < NEAR_LOW) return YELLOW;
        return WHITE;
    }

    /** Czy grozi niski cukier (strzałka miga). */
    static boolean predictsLow(GlucoseData d, long now) {
        if (d == null || (now - d.time) / 60000f >= STALE_MINUTES) return false;
        float p = predictMgdl(d);
        return !Float.isNaN(p) && p < RANGE_LOW;
    }

    static String formatPrediction(GlucoseData d) {
        float p = predictMgdl(d);
        if (Float.isNaN(p)) return "";
        if (d.mmol) return ">" + String.format(Locale.US, "%.1f", p / 18.0182f);
        return ">" + Math.round(p);
    }

    private static int[] spriteCols(String[] sp) {
        int min = Integer.MAX_VALUE, max = -1;
        for (String row : sp)
            for (int c = 0; c < row.length(); c++)
                if (row.charAt(c) == '#') {
                    min = Math.min(min, c);
                    max = Math.max(max, c);
                }
        return max < 0 ? new int[]{0, 0} : new int[]{min, max};
    }

    /** Szerokość strzałki po obcięciu pustych kolumn i przeskalowaniu do wysokości targetH. */
    private static int spriteWidth(String[] sp, int targetH) {
        int[] c = spriteCols(sp);
        return Math.max(1, Math.round((c[1] - c[0] + 1) * targetH / (float) sp.length));
    }

    private void drawSprite(String[] sp, int x, int y, int targetH, int color) {
        int[] c = spriteCols(sp);
        int srcW = c[1] - c[0] + 1;
        int dstW = spriteWidth(sp, targetH);
        for (int ry = 0; ry < targetH; ry++) {
            String row = sp[ry * sp.length / targetH];
            for (int rx = 0; rx < dstW; rx++) {
                int col = c[0] + rx * srcW / dstW;
                if (row.charAt(col) == '#') set(x + rx, y + ry, color);
            }
        }
    }

    // ---- piksele ----

    private void set(int x, int y, int color) {
        if (x < 0 || y < 0 || x >= w || y >= h) return;
        px[y * w + x] = color;
    }

    private void fillRect(int x, int y, int rw, int rh, int color) {
        for (int j = 0; j < rh; j++)
            for (int i = 0; i < rw; i++) set(x + i, y + j, color);
    }

    private void applyBrightness(int percent) {
        int p = Math.max(1, Math.min(100, percent));
        if (p == 100) return;
        for (int i = 0; i < px.length; i++) {
            int c = px[i];
            int r = ((c >> 16) & 0xFF) * p / 100;
            int g = ((c >> 8) & 0xFF) * p / 100;
            int b = (c & 0xFF) * p / 100;
            px[i] = rgb(r, g, b);
        }
    }

    private void rotate() {
        for (int i = 0, j = px.length - 1; i < j; i++, j--) {
            int t = px[i];
            px[i] = px[j];
            px[j] = t;
        }
    }

    private static int rgb(int r, int g, int b) {
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
