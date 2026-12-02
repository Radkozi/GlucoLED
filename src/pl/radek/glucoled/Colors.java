package pl.radek.glucoled;

/** Progi i kolory wartości (jak "Target range" w GlucoDataHandler). Wartości w mg/dL, kolory RGB. */
final class Colors {
    private Colors() {}

    static final int DEF_VERY_LOW = 70, DEF_TARGET_BOTTOM = 70, DEF_TARGET_TOP = 180, DEF_VERY_HIGH = 250;
    static final int DEF_VERY = 0xFF0000, DEF_HIGH_LOW = 0xFFC800, DEF_TARGET = 0x00FF3C, DEF_OBSOLETE = 0x6E6E6E;

    static volatile int veryLow, targetBottom, targetTop, veryHigh;
    static volatile int very, highLow, target, obsolete;

    static void load() {
        veryLow = Settings.intVal("thrVL", DEF_VERY_LOW);
        targetBottom = Settings.intVal("thrTB", DEF_TARGET_BOTTOM);
        targetTop = Settings.intVal("thrTT", DEF_TARGET_TOP);
        veryHigh = Settings.intVal("thrVH", DEF_VERY_HIGH);
        very = Settings.colorVal("colV", DEF_VERY);
        highLow = Settings.colorVal("colHL", DEF_HIGH_LOW);
        target = Settings.colorVal("colT", DEF_TARGET);
        obsolete = Settings.colorVal("colO", DEF_OBSOLETE);
    }

    static void save(int vl, int tb, int tt, int vh, int cv, int chl, int ct, int co) {
        Settings.putValues(new String[]{"thrVL", "thrTB", "thrTT", "thrVH", "colV", "colHL", "colT", "colO"},
                new String[]{Integer.toString(vl), Integer.toString(tb), Integer.toString(tt), Integer.toString(vh),
                        hex(cv), hex(chl), hex(ct), hex(co)});
        load();
    }

    static String hex(int c) {
        return String.format("%06X", c & 0xFFFFFF);
    }

    /** Kolor dla wartości [mg/dL]: bardzo niski/wysoki, niski/wysoki, w zakresie. */
    static int forMgdl(int v) {
        int c;
        if (v < veryLow || v > veryHigh) c = very;
        else if (v < targetBottom || v > targetTop) c = highLow;
        else c = target;
        return 0xFF000000 | c;
    }

    static int obsoleteColor() {
        return 0xFF000000 | obsolete;
    }
}
