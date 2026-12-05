package pl.radek.glucoled;

/**
 * Algorytmy strzałek trendu różnych systemów CGM.
 * Progi w mg/dL na minutę; okno = z ilu ostatnich minut liczony jest trend.
 */
enum ArrowStyle {
    /** FreeStyle Libre: 5 strzałek, >2 ↑, 1-2 ↗, <1 →. */
    LIBRE("FreeStyle Libre", 15, 1f, 2f, Float.NaN),
    /** Dexcom G6/G7: 7 strzałek, >3 ⇈, 2-3 ↑, 1-2 ↗, <1 →. */
    DEXCOM("Dexcom", 15, 1f, 2f, 3f),
    /** Accu-Chek SmartGuide: 5 strzałek, 0,8-1,7 mmol/L w 15 min (≈1-2 mg/dL/min), ≥1,7 szybko. */
    SMARTGUIDE("Accu-Chek SmartGuide", 15, 0.8f * 18.0182f / 15f, 1.7f * 18.0182f / 15f, Float.NaN),
    /** LinX 15: brak oficjalnych progów w dostępnych materiałach - jak Dexcom (7 strzałek). */
    LINX("LinX 15", 15, 1f, 2f, 3f),
    /** GlucoDataHandler (getRateSymbol): ≥3 ⇈, ≥2 ↑, ≥1 ↗, >-1 →; trend z 10 min. */
    GDH("GlucoDataHandler", 10, 1f, 2f, 3f);

    final String label;
    final int windowMin;
    final float t1, t2, t3;

    ArrowStyle(String label, int windowMin, float t1, float t2, float t3) {
        this.label = label;
        this.windowMin = windowMin;
        this.t1 = t1;
        this.t2 = t2;
        this.t3 = t3;
    }

    int maxLevel() {
        return Float.isNaN(t3) ? 2 : 3;
    }

    int clamp(int level) {
        int m = maxLevel();
        return Math.max(-m, Math.min(m, level));
    }

    int level(float rate) {
        if (this == GDH) { // dokładnie jak GDH: progi włącznie w górę, wyłącznie w dół
            if (rate >= 3f) return 3;
            if (rate >= 2f) return 2;
            if (rate >= 1f) return 1;
            if (rate > -1f) return 0;
            if (rate > -2f) return -1;
            if (rate > -3f) return -2;
            return -3;
        }
        float a = Math.abs(rate);
        int l;
        if (!Float.isNaN(t3) && a > t3) l = 3;
        else if (a > t2) l = 2;
        else if (a > t1) l = 1;
        else l = 0;
        return rate < 0 ? -l : l;
    }

    static ArrowStyle of(String name) {
        try {
            return valueOf(name);
        } catch (Exception e) {
            return GDH;
        }
    }
}
