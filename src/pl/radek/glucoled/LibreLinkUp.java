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
        String patientId;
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
                    throw new LluException(L.t("Serwer kazał zmienić region, ale go nie podał", "The server requested a region change but did not name the region"));
                host = "https://api-" + region + ".libreview.io";
                Log.add(L.t("Przekierowanie na region ", "Redirected to region ") + region + " (" + host + ")");
                continue;
            }
            if (status == 2)
                throw new LluException(L.t("Błędny e-mail lub hasło LibreLinkUp", "Wrong LibreLinkUp e-mail or password") + errorText(r), true, false);
            if (status == 4)
                throw new LluException(L.t("Konto wymaga akceptacji regulaminu/zasad. Zaloguj się w aplikacji LibreLinkUp na telefonie, zaakceptuj warunki i spróbuj ponownie", "The account requires accepting the terms/policy. Log in to the LibreLinkUp app on your phone, accept the terms and try again") + stepText(data), true, false);
            if (status != 0)
                throw new LluException(L.t("Logowanie nieudane, status ", "Login failed, status ") + status + errorText(r));

            Map<String, Object> ticket = data == null ? null : Json.map(data.get("authTicket"));
            Map<String, Object> user = data == null ? null : Json.map(data.get("user"));
            if (ticket == null || user == null || ticket.get("token") == null || user.get("id") == null)
                throw new LluException(L.t("Odpowiedź logowania bez tokenu lub ID użytkownika", "Login response without token or user ID"));
            token = Json.str(ticket.get("token"));
            tokenExpires = (long) Json.num(ticket.get("expires"), 0) * 1000L;
            accountId = sha256(Json.str(user.get("id")));
            Log.add(L.t("Zalogowano do LibreLinkUp (", "Logged in to LibreLinkUp (") + host + ")");
            return;
        }
        throw new LluException(L.t("Zbyt wiele przekierowań regionu", "Too many region redirects"));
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
            throw new LluException(L.t("Brak udostępnionych danych. Na koncie LibreLinkUp nie ma żadnego połączenia (zaproszenie z aplikacji LibreLink musi być zaakceptowane)", "No shared data. The LibreLinkUp account has no connections (the invitation from the LibreLink app must be accepted)"));
        Map<String, Object> conn = null;
        for (Object o : data) {
            Map<String, Object> c = Json.map(o);
            if (c != null && (patientId == null || patientId.isEmpty() || patientId.equals(Json.str(c.get("patientId"))))) {
                conn = c;
                break;
            }
        }
        if (conn == null)
            throw new LluException(L.t("Nie znaleziono wybranej osoby na liście połączeń. Wybierz ją ponownie w ustawieniach konta", "The selected person was not found among the connections. Select them again in the account settings"));
        Map<String, Object> gm = Json.map(conn.get("glucoseMeasurement"));
        if (gm == null) throw new LluException(L.t("Serwer nie zwrócił aktualnego pomiaru (brak aktywnego sensora?)", "The server returned no current measurement (no active sensor?)"));

        Reading r = new Reading();
        r.mgdl = (int) Math.round(Json.num(gm.get("ValueInMgPerDl"), Double.NaN));
        if (r.mgdl <= 0) throw new LluException(L.t("Pomiar bez wartości mg/dL", "Measurement without an mg/dL value"));
        r.mmol = (int) Json.num(gm.get("GlucoseUnits"), 1) == 0;
        r.value = r.mmol ? (float) Json.num(gm.get("Value"), r.mgdl / 18.0182) : r.mgdl;
        r.trendArrow = (int) Json.num(gm.get("TrendArrow"), 0);
        r.time = parseTime(Json.str(gm.get("FactoryTimestamp")));
        r.patientId = Json.str(conn.get("patientId"));
        return r;
    }

    /** Historia z ostatnich ~12 h (punkty co kilka-kilkanaście minut) do wykresu. */
    List<TrendCalc.Point> graph(String patientId) throws LluException {
        ensureLogin();
        String path = "/llu/connections/" + patientId + "/graph";
        Map<String, Object> r;
        try {
            r = call("GET", path, null, true);
        } catch (AuthExpired e) {
            token = null;
            login();
            r = call("GET", path, null, true);
        }
        int status = (int) Json.num(r.get("status"), -1);
        if (status != 0) throw new LluException(L.t("Pobieranie historii: status ", "Fetching history: status ") + status + errorText(r));
        Map<String, Object> data = Json.map(r.get("data"));
        List<Object> gd = data == null ? null : Json.list(data.get("graphData"));
        List<TrendCalc.Point> out = new ArrayList<>();
        if (gd == null) return out;
        for (Object o : gd) {
            Map<String, Object> m = Json.map(o);
            if (m == null) continue;
            int v = (int) Math.round(Json.num(m.get("ValueInMgPerDl"), 0));
            String ts = Json.str(m.get("FactoryTimestamp"));
            if (v <= 0 || ts == null) continue;
            try {
                out.add(new TrendCalc.Point(parseTime(ts), v));
            } catch (LluException ignored) {
            }
        }
        return out;
    }

    private List<Object> connections() throws LluException {
        ensureLogin();
        Map<String, Object> r;
        try {
            r = call("GET", "/llu/connections", null, true);
        } catch (AuthExpired e) {
            Log.add(L.t("Token wygasł - ponowne logowanie", "Token expired - logging in again"));
            token = null;
            login();
            r = call("GET", "/llu/connections", null, true);
        }
        int status = (int) Json.num(r.get("status"), -1);
        if (status != 0) throw new LluException(L.t("Pobieranie połączeń: status ", "Fetching connections: status ") + status + errorText(r));
        List<Object> data = Json.list(r.get("data"));
        return data == null ? new ArrayList<>() : data;
    }

    // ------------------------------------------------------------------ HTTP

    private static final class AuthExpired extends RuntimeException {
        AuthExpired() {
            super(L.t("Sesja wygasła (HTTP 401)", "Session expired (HTTP 401)"));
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
            throw new LluException(L.t("Brak połączenia z serwerem ", "Cannot connect to server ") + host + " (" + e.getClass().getSimpleName()
                    + ": " + e.getMessage() + L.t(") - sprawdź internet", ") - check your internet connection"));
        } catch (java.net.http.HttpTimeoutException e) {
            throw new LluException(L.t("Serwer ", "Server ") + host + L.t(" nie odpowiedział w czasie (timeout)", " did not respond in time (timeout)"));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LluException(L.t("Przerwano", "Interrupted"));
        } catch (Exception e) {
            throw new LluException(L.t("Błąd sieci: ", "Network error: ") + e.getClass().getSimpleName() + ": " + e.getMessage());
        }

        int code = resp.statusCode();
        String text = resp.body() == null ? "" : resp.body();
        if (code == 401 && auth) throw new AuthExpired();
        if (code == 429)
            throw new LluException(L.t("Serwer LibreView chwilowo blokuje zapytania (HTTP 429 - za dużo prób). Odczekaj kilka minut", "The LibreView server is temporarily blocking requests (HTTP 429 - too many attempts). Wait a few minutes"), false, true);
        if (code == 403)
            throw new LluException(L.t("Dostęp zabroniony (HTTP 403). Możliwe, że Abbott zmienił API albo zablokował konto po zbyt wielu próbach. Odpowiedź: ", "Access denied (HTTP 403). Abbott may have changed the API or locked the account after too many attempts. Response: ") + cut(text));
        if (code >= 300)
            throw new LluException(L.t("Serwer zwrócił HTTP ", "Server returned HTTP ") + code + ": " + cut(text));

        Object parsed;
        try {
            parsed = Json.parse(text);
        } catch (Exception e) {
            throw new LluException(L.t("Nieczytelna odpowiedź serwera (", "Unreadable server response (") + e.getMessage() + "): " + cut(text));
        }
        Map<String, Object> m = Json.map(parsed);
        if (m == null) throw new LluException(L.t("Nieoczekiwana odpowiedź serwera: ", "Unexpected server response: ") + cut(text));
        int status = (int) Json.num(m.get("status"), 0);
        if (status == 911) throw new LluException(L.t("Serwer LibreView jest w trakcie prac serwisowych (status 911)", "The LibreView server is under maintenance (status 911)"));
        if (status == 920) throw new LluException(L.t("Abbott wymaga nowszej wersji aplikacji (status 920). Trzeba podnieść APP_VERSION w LibreLinkUp.java", "Abbott requires a newer app version (status 920). APP_VERSION in LibreLinkUp.java must be raised") + errorText(m));
        return m;
    }

    // ------------------------------------------------------------------ pomocnicze

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("M/d/yyyy h:mm:ss a", Locale.US);

    /** "12/2/2026 4:19:23 PM" (UTC) -> ms. */
    static long parseTime(String s) throws LluException {
        if (s == null) throw new LluException(L.t("Pomiar bez znacznika czasu", "Measurement without a timestamp"));
        try {
            return LocalDateTime.parse(s.trim(), TS).toInstant(ZoneOffset.UTC).toEpochMilli();
        } catch (Exception e) {
            throw new LluException(L.t("Nieznany format czasu pomiaru: ", "Unknown measurement time format: ") + s);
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
        return msg == null || msg.isEmpty() ? "" : L.t(" (serwer: ", " (server: ") + msg + ")";
    }

    private static String stepText(Map<String, Object> data) {
        Map<String, Object> step = data == null ? null : Json.map(data.get("step"));
        String type = step == null ? null : Json.str(step.get("type"));
        return type == null ? "" : L.t(" [krok: ", " [step: ") + type + "]";
    }

    private static String cut(String s) {
        s = s.replaceAll("\\s+", " ").trim();
        return s.length() > 200 ? s.substring(0, 200) + "..." : (s.isEmpty() ? L.t("(pusta odpowiedź)", "(empty response)") : s);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
