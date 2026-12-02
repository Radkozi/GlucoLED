package pl.radek.glucoled;

/** Jeden odczyt glikemii otrzymany z GlucoDataHandler. */
public final class GlucoseData {
    public final int mgdl;        // zawsze mg/dL
    public final float value;     // w jednostce wybranej w GDH (mg/dL albo mmol/L)
    public final boolean mmol;    // true, jeśli GDH pokazuje mmol/L
    public final float rate;      // trend z GDH (NaN = brak)
    public final float delta;     // delta w jednostce wyświetlania (NaN = brak)
    public final long time;       // czas pomiaru [ms]
    public final int alarm;       // bity alarmów z GDH
    public final boolean sample;  // dane testowe (bez histerezy)
    public final float srcRate;   // trend oryginalnie z GDH
    public final boolean rateCalc; // true = trend policzony przez GlucoLED z odczytów

    public GlucoseData(int mgdl, float value, boolean mmol, float rate, float delta, long time, int alarm) {
        this(mgdl, value, mmol, rate, delta, time, alarm, false);
    }

    public GlucoseData(int mgdl, float value, boolean mmol, float rate, float delta, long time, int alarm,
                       boolean sample) {
        this(mgdl, value, mmol, rate, delta, time, alarm, sample, rate, false);
    }

    public GlucoseData(int mgdl, float value, boolean mmol, float rate, float delta, long time, int alarm,
                       boolean sample, float srcRate, boolean rateCalc) {
        this.sample = sample;
        this.srcRate = srcRate;
        this.rateCalc = rateCalc;
        this.mgdl = mgdl;
        this.value = value;
        this.mmol = mmol;
        this.rate = rate;
        this.delta = delta;
        this.time = time;
        this.alarm = alarm;
    }

    /** Kopia z trendem policzonym przez GlucoLED. */
    public GlucoseData withCalcRate(float r) {
        return new GlucoseData(mgdl, value, mmol, r, delta, time, alarm, sample, srcRate, true);
    }

    /** Dane przykładowe do przycisku "Wyślij test". */
    public static GlucoseData sample(long now) {
        return new GlucoseData(123, 123f, false, 1.4f, 4f, now - 60_000L, 0, true);
    }
}
