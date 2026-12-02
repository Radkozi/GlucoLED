package pl.radek.glucoled;

import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Co minutę pobiera aktualny odczyt z LibreLinkUp i przelicza go jak GlucoLED 1.6. */
final class Poller {
    interface Listener {
        void onData(GlucoseData d);

        void onStatus(String text, boolean error);
    }

    static final long PERIOD_S = 60;
    /** Delta liczona do poprzedniego odczytu, jeśli nie jest starszy niż tyle. */
    static final long DELTA_MAX_GAP_MS = 15 * 60_000L;

    private final ScheduledExecutorService exec = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "poller");
        t.setDaemon(true);
        return t;
    });
    private final Listener listener;
    private LibreLinkUp client;
    private volatile GlucoseData current;
    private boolean stopped;     // np. złe hasło - nie ponawiamy, żeby nie zablokować konta
    private int skip;            // pominięte cykle po HTTP 429

    Poller(Listener l, GlucoseData last) {
        this.listener = l;
        this.current = last;
    }

    void start() {
        exec.scheduleWithFixedDelay(() -> poll(false), 0, PERIOD_S, TimeUnit.SECONDS);
    }

    /** Ręczne odświeżenie (też po zmianie konta). */
    void refreshNow(boolean accountChanged) {
        exec.execute(() -> {
            if (accountChanged) {
                client = null;
                current = null;
                listener.onData(null);
            }
            stopped = false;
            skip = 0;
            poll(true);
        });
    }

    private void poll(boolean manual) {
        if (stopped && !manual) return;
        if (skip > 0 && !manual) {
            skip--;
            return;
        }
        String email = Settings.email(), pass = Settings.password();
        if (email.isEmpty() || pass.isEmpty()) {
            listener.onStatus("Brak konta LibreLinkUp - kliknij prawym przyciskiem > Konto LibreLinkUp", true);
            return;
        }
        try {
            if (client == null) client = new LibreLinkUp(email, pass, Settings.host());
            LibreLinkUp.Reading r = client.current(Settings.patientId());
            if (!client.host().equals(Settings.host())) Settings.setHost(client.host());

            GlucoseData c = current;
            if (c != null && c.time == r.time && c.mgdl == r.mgdl) {
                listener.onStatus("OK (bez nowego odczytu)", false);
                return;
            }
            GlucoseData d = toData(r);
            current = d;
            Settings.saveLast(d);
            Log.add("LLU: " + Renderer.formatValue(d) + " delta " + Renderer.formatDelta(d)
                    + " strzałka LLU " + r.trendArrow + " (" + TrendCalc.fmt(d.srcRate) + ")"
                    + (d.rateCalc ? ", liczony " + TrendCalc.fmt(d.rate) : ", liczony: za mało odczytów"));
            listener.onData(d);
            listener.onStatus("OK", false);
        } catch (LibreLinkUp.LluException e) {
            Log.add("Błąd: " + e.getMessage());
            if (e.stop) {
                stopped = true;
                client = null;
                Log.add("Automatyczne pobieranie wstrzymane - popraw dane konta i kliknij Odśwież");
            }
            if (e.backoff) skip = 5;
            listener.onStatus(e.getMessage(), true);
        } catch (Exception e) {
            Log.add("Nieoczekiwany błąd: " + e);
            listener.onStatus("Nieoczekiwany błąd: " + e, true);
        }
    }

    /** Odczyt LLU -> GlucoseData: delta do poprzedniego odczytu, trend jak w GlucoseReceiver.applyTrend. */
    static GlucoseData toData(LibreLinkUp.Reading r) {
        String prevHist = Settings.history();

        float deltaMg = Float.NaN;
        TrendCalc.Point prev = null;
        List<TrendCalc.Point> pts = TrendCalc.parse(prevHist);
        for (TrendCalc.Point p : pts)
            if (p.t < r.time - 30_000L && r.time - p.t <= DELTA_MAX_GAP_MS && (prev == null || p.t > prev.t)) prev = p;
        if (prev != null) deltaMg = r.mgdl - prev.v;
        float delta = r.mmol ? deltaMg / 18.0182f : deltaMg;

        // strzałka LibreLinkUp 1..5 -> -2..2 (tak samo jak trend źródła w GDH)
        float src = r.trendArrow >= 1 && r.trendArrow <= 5 ? r.trendArrow - 3 : Float.NaN;
        GlucoseData d = new GlucoseData(r.mgdl, r.value, r.mmol, src, delta, r.time, 0);

        String hist = TrendCalc.add(prevHist, r.time, r.mgdl);
        Settings.setHistory(hist);
        if (!Settings.calcTrend()) return d;
        float rate = TrendCalc.rate(hist, r.time);
        if (Float.isNaN(rate)) return d; // za mało odczytów - zostaje strzałka z LibreLinkUp
        return d.withCalcRate(rate);
    }
}
