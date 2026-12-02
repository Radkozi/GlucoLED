package pl.radek.glucoled;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Klient (nieoficjalnego) API LibreLinkUp / LibreView.
 * Od 8.10.2025 wymagana wersja 4.16.0+ i nagłówek Account-Id = SHA256(userId).
 */
final class LibreLinkUp {
    static final String APP_VERSION = "4.16.0";
    static final String DEFAULT_HOST = "https://api.libreview.io";

    /** Błąd z czytelnym opisem po polsku. */
    static final class LluException extends Exception {
        /** true = nie ponawiać automatycznie (np. złe hasło - ochrona przed blokadą konta). */
        final boolean stop;
        /** true = serwer prosi o przerwę (HTTP 429). */
        final boolean backoff;

        LluException(String msg) {
            this(msg, false, false);
        }

        LluException(String msg, boolean stop, boolean backoff) {
            super(msg);
            this.stop = stop;
            this.backoff = backoff;
        }
    }

    /** Osoba udostępniająca dane (połączenie w LibreLinkUp). */
    static final class Patient {
        final String id, name;

        Patient(String id, String name) {
            this.id = id;
            this.name = name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    /** Aktualny odczyt z serwera. */
    static final class Reading {
        int mgdl;
        float value;      // w jednostce pacjenta
        boolean mmol;
        int trendArrow;   // 1..5 (0 = brak)
        long time;        // UTC [ms]
    }

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private final String email, password;
    private String host;
    private String token;
    private long tokenExpires;
    private String accountId;

    LibreLinkUp(String email, String password, String host) {
        this.email = email;
        this.password = password;
        this.host = host == null || host.isEmpty() ? DEFAULT_HOST : host;
    }

    String host() {
        return host;
    }

    // ------------------------------------------------------------------ logowanie

    void login() throws LluException {
        for (int attempt = 0; attempt < 3; attempt++) {
            String body = "{\"email\":" + Json.quote(email) + ",\"password\":" + Json.quote(password) + "}";
            Map<String, Object> r = call("POST", "/llu/auth/login", body, false);
            int status = (int) Json.num(r.get("status"), -1);
            Map<String, Object> data = Json.map(r.get("data"));

            if (data != null && Boolean.TRUE.equals(data.get("redirect"))) {
                String region = Json.str(data.get("region"));
                if (region == null || region.isEmpty())
                    throw new LluException("Serwer kazał zmienić region, ale go nie podał");
                host = "https://api-" + region + ".libreview.io";
                Log.add("Przekierowanie na region " + region + " (" + host + ")");
                continue;
            }
            if (status == 2)
                throw new LluException("Błędny e-mail lub hasło LibreLinkUp" + errorText(r), true, false);
            if (status == 4)
                throw new LluException("Konto wymaga akceptacji regulaminu/zasad. Zaloguj się w aplikacji "
                        + "LibreLinkUp na telefonie, zaakceptuj warunki i spróbuj ponownie" + stepText(data), true, false);
            if (status != 0)
                throw new LluException("Logowanie nieudane, status " + status + errorText(r));

            Map<String, Object> ticket = data == null ? null : Json.map(data.get("authTicket"));
            Map<String, Object> user = data == null ? null : Json.map(data.get("user"));
            if (ticket == null || user == null || ticket.get("token") == null || user.get("id") == null)
                throw new LluException("Odpowiedź logowania bez tokenu lub ID użytkownika");
            token = Json.str(ticket.get("token"));
            tokenExpires = (long) Json.num(ticket.get("expires"), 0) * 1000L;
            accountId = sha256(Json.str(user.get("id")));
            Log.add("Zalogowano do LibreLinkUp (" + host + ")");
            return;
        }
        throw new LluException("Zbyt wiele przekierowań regionu");
    }

    private void ensureLogin() throws LluException {
        long now = System.currentTimeMillis();
        if (token == null || (tokenExpires > 0 && now > tokenExpires - 60_000L)) login();
    }

    // ------------------------------------------------------------------ dane

    List<Patient> patients() throws LluException {
        List<Object> data = connections();
        List<Patient> out = new ArrayList<>();
        for (Object o : data) {
            Map<String, Object> c = Json.map(o);
            if (c == null) continue;
            String name = (nz(Json.str(c.get("firstName"))) + " " + nz(Json.str(c.get("lastName")))).trim();
            out.add(new Patient(Json.str(c.get("patientId")), name.isEmpty() ? "(bez nazwy)" : name));
        }
        return out;
    }

    /** Aktualny odczyt wskazanego pacjenta (pusty patientId = pierwszy na liście). */
    Reading current(String patientId) throws LluException {
        List<Object> data = connections();
        if (data.isEmpty())
            throw new LluException("Brak udostępnionych danych. Na koncie LibreLinkUp nie ma żadnego połączenia "
                    + "(zaproszenie z aplikacji LibreLink musi być zaakceptowane)");
        Map<String, Object> conn = null;
        for (Object o : data) {
            Map<String, Object> c = Json.map(o);
            if (c != null && (patientId == null || patientId.isEmpty() || patientId.equals(Json.str(c.get("patientId"))))) {
                conn = c;
                break;
            }
        }
        if (conn == null)
            throw new LluException("Nie znaleziono wybranej osoby na liście połączeń. Wybierz ją ponownie w ustawieniach konta");
        Map<String, Object> gm = Json.map(conn.get("glucoseMeasurement"));
        if (gm == null) throw new LluException("Serwer nie zwrócił aktualnego pomiaru (brak aktywnego sensora?)");

        Reading r = new Reading();
        r.mgdl = (int) Math.round(Json.num(gm.get("ValueInMgPerDl"), Double.NaN));
        if (r.mgdl <= 0) throw new LluException("Pomiar bez wartości mg/dL");
        r.mmol = (int) Json.num(gm.get("GlucoseUnits"), 1) == 0;
        r.value = r.mmol ? (float) Json.num(gm.get("Value"), r.mgdl / 18.0182) : r.mgdl;
        r.trendArrow = (int) Json.num(gm.get("TrendArrow"), 0);
        r.time = parseTime(Json.str(gm.get("FactoryTimestamp")));
        return r;
    }

    private List<Object> connections() throws LluException {
        ensureLogin();
        Map<String, Object> r;
        try {
            r = call("GET", "/llu/connections", null, true);
        } catch (AuthExpired e) {
            Log.add("Token wygasł - ponowne logowanie");
            token = null;
            login();
            r = call("GET", "/llu/connections", null, true);
        }
        int status = (int) Json.num(r.get("status"), -1);
        if (status != 0) throw new LluException("Pobieranie połączeń: status " + status + errorText(r));
        List<Object> data = Json.list(r.get("data"));
        return data == null ? new ArrayList<>() : data;
    }

    // ------------------------------------------------------------------ HTTP

    private static final class AuthExpired extends RuntimeException {
        AuthExpired() {
            super("Sesja wygasła (HTTP 401)");
        }
    }

    private Map<String, Object> call(String method, String path, String body, boolean auth) throws LluException {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(host + path))
                .timeout(Duration.ofSeconds(20))
                .header("product", "llu.android")
                .header("version", APP_VERSION)
                .header("Accept", "application/json")
                .header("Cache-Control", "no-cache")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) GlucoLED-Win");
        if (auth) {
            b.header("Authorization", "Bearer " + token);
            b.header("Account-Id", accountId);
        }
        if (body != null) {
            b.header("Content-Type", "application/json");
            b.method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        } else {
            b.method(method, HttpRequest.BodyPublishers.noBody());
        }

        HttpResponse<String> resp;
        try {
            resp = http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (java.net.ConnectException | java.net.UnknownHostException e) {
            throw new LluException("Brak połączenia z serwerem " + host + " (" + e.getClass().getSimpleName()
                    + ": " + e.getMessage() + ") - sprawdź internet");
        } catch (java.net.http.HttpTimeoutException e) {
            throw new LluException("Serwer " + host + " nie odpowiedział w czasie (timeout)");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LluException("Przerwano");
        } catch (Exception e) {
            throw new LluException("Błąd sieci: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }

        int code = resp.statusCode();
        String text = resp.body() == null ? "" : resp.body();
        if (code == 401 && auth) throw new AuthExpired();
        if (code == 429)
            throw new LluException("Serwer LibreView chwilowo blokuje zapytania (HTTP 429 - za dużo prób). Odczekaj kilka minut", false, true);
        if (code == 403)
            throw new LluException("Dostęp zabroniony (HTTP 403). Możliwe, że Abbott zmienił API albo zablokował konto po zbyt wielu próbach. Odpowiedź: " + cut(text));
        if (code >= 300)
            throw new LluException("Serwer zwrócił HTTP " + code + ": " + cut(text));

        Object parsed;
        try {
            parsed = Json.parse(text);
        } catch (Exception e) {
            throw new LluException("Nieczytelna odpowiedź serwera (" + e.getMessage() + "): " + cut(text));
        }
        Map<String, Object> m = Json.map(parsed);
        if (m == null) throw new LluException("Nieoczekiwana odpowiedź serwera: " + cut(text));
        int status = (int) Json.num(m.get("status"), 0);
        if (status == 911) throw new LluException("Serwer LibreView jest w trakcie prac serwisowych (status 911)");
        if (status == 920) throw new LluException("Abbott wymaga nowszej wersji aplikacji (status 920). Trzeba podnieść APP_VERSION w LibreLinkUp.java" + errorText(m));
        return m;
    }

    // ------------------------------------------------------------------ pomocnicze

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("M/d/yyyy h:mm:ss a", Locale.US);

    /** "12/2/2026 4:19:23 PM" (UTC) -> ms. */
    static long parseTime(String s) throws LluException {
        if (s == null) throw new LluException("Pomiar bez znacznika czasu");
        try {
            return LocalDateTime.parse(s.trim(), TS).toInstant(ZoneOffset.UTC).toEpochMilli();
        } catch (Exception e) {
            throw new LluException("Nieznany format czasu pomiaru: " + s);
        }
    }

    static String sha256(String s) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : h) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String errorText(Map<String, Object> r) {
        Map<String, Object> err = Json.map(r.get("error"));
        String msg = err == null ? null : Json.str(err.get("message"));
        return msg == null || msg.isEmpty() ? "" : " (serwer: " + msg + ")";
    }

    private static String stepText(Map<String, Object> data) {
        Map<String, Object> step = data == null ? null : Json.map(data.get("step"));
        String type = step == null ? null : Json.str(step.get("type"));
        return type == null ? "" : " [krok: " + type + "]";
    }

    private static String cut(String s) {
        s = s.replaceAll("\\s+", " ").trim();
        return s.length() > 200 ? s.substring(0, 200) + "..." : (s.isEmpty() ? "(pusta odpowiedź)" : s);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
