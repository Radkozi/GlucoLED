package pl.radek.glucoled;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Properties;

/** Ustawienia, ostatni odczyt i historia w %APPDATA%\GlucoLED\glucoled.properties. */
final class Settings {
    private Settings() {}

    private static final Properties p = new Properties();

    static File dir() {
        String app = System.getenv("APPDATA");
        File d = new File(app != null ? app : System.getProperty("user.home"), "GlucoLED");
        d.mkdirs();
        return d;
    }

    private static File file() {
        return new File(dir(), "glucoled.properties");
    }

    static synchronized void load() {
        File f = file();
        if (!f.exists()) return;
        try (FileInputStream in = new FileInputStream(f)) {
            p.load(in);
        } catch (Exception e) {
            Log.add(L.t("Nie można wczytać ustawień: ", "Cannot load settings: ") + e.getMessage());
        }
    }

    static synchronized void save() {
        try (FileOutputStream out = new FileOutputStream(file())) {
            p.store(out, "GlucoLED");
        } catch (Exception e) {
            Log.add(L.t("Nie można zapisać ustawień: ", "Cannot save settings: ") + e.getMessage());
        }
    }

    private static synchronized String get(String k, String def) {
        return p.getProperty(k, def);
    }

    private static synchronized void put(String k, String v) {
        if (v == null) p.remove(k);
        else p.setProperty(k, v);
        save();
    }

    private static int getInt(String k, int def) {
        try {
            return Integer.parseInt(get(k, Integer.toString(def)));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static boolean getBool(String k, boolean def) {
        return Boolean.parseBoolean(get(k, Boolean.toString(def)));
    }

    // ---- konto ----
    static String email() { return get("email", ""); }
    static String password() { return decrypt(get("pass", "")); }
    static String host() { return get("host", ""); }
    static String patientId() { return get("patient", ""); }
    static String patientName() { return get("patientName", ""); }

    static synchronized void setAccount(String email, String pass, String host, String patientId, String patientName) {
        String pid = patientId == null ? "" : patientId;
        boolean changed = !email.equalsIgnoreCase(p.getProperty("email", "")) || !pid.equals(p.getProperty("patient", ""));
        p.setProperty("email", email);
        p.setProperty("pass", encrypt(pass));
        p.setProperty("host", host == null ? "" : host);
        p.setProperty("patient", pid);
        p.setProperty("patientName", patientName == null ? "" : patientName);
        // inne konto/osoba = nowa historia
        if (changed) {
            p.remove("hist");
            p.remove("l_time");
            ChartData.clear();
        }
        save();
    }

    static void setHost(String h) { put("host", h); }

    // ---- wygląd (jak w GlucoLED 1.6) ----
    static boolean prediction() { return getBool("pred", true); }
    static void setPrediction(boolean v) { put("pred", Boolean.toString(v)); }

    static boolean calcTrend() { return getBool("calc", true); }
    static void setCalcTrend(boolean v) { put("calc", Boolean.toString(v)); }

    static int brightness() { return getInt("bright", 100); }
    static void setBrightness(int v) { put("bright", Integer.toString(v)); }

    static int ledSize() { return getInt("led", 8); }
    static void setLedSize(int v) { put("led", Integer.toString(v)); }

    static boolean onTop() { return getBool("top", true); }
    static void setOnTop(boolean v) { put("top", Boolean.toString(v)); }

    static boolean showOff() { return getBool("off", true); }
    static void setShowOff(boolean v) { put("off", Boolean.toString(v)); }

    static String lang() { return get("lang", "pl"); }
    static void setLang(String v) { put("lang", v); }

    static boolean chart() { return getBool("chart", true); }
    static void setChart(boolean v) { put("chart", Boolean.toString(v)); }

    static boolean chartLines() { return getBool("chartLines", true); }
    static void setChartLines(boolean v) { put("chartLines", Boolean.toString(v)); }

    static boolean chartAuto() { return getBool("chartAuto", true); }
    static void setChartAuto(boolean v) { put("chartAuto", Boolean.toString(v)); }

    static boolean chartHourLines() { return getBool("chartHourLines", true); }
    static void setChartHourLines(boolean v) { put("chartHourLines", Boolean.toString(v)); }

    static int intVal(String k, int def) { return getInt(k, def); }

    static int colorVal(String k, int def) {
        try {
            return Integer.parseInt(get(k, String.format("%06X", def)), 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return def;
        }
    }

    static synchronized void putValues(String[] keys, String[] vals) {
        for (int i = 0; i < keys.length; i++) p.setProperty(keys[i], vals[i]);
        save();
    }

    static String arrowStyle() { return get("arrows", "GDH"); }
    static void setArrowStyle(String v) { put("arrows", v); }

    static boolean yAxis() { return getBool("yAxis", true); }
    static void setYAxis(boolean v) { put("yAxis", Boolean.toString(v)); }

    static int chartHours() { return Math.max(1, Math.min(4, getInt("chartH", 3))); }
    static void setChartHours(int v) { put("chartH", Integer.toString(v)); }

    static int winX() { return getInt("x", Integer.MIN_VALUE); }
    static int winY() { return getInt("y", Integer.MIN_VALUE); }
    static synchronized void setPos(int x, int y) {
        p.setProperty("x", Integer.toString(x));
        p.setProperty("y", Integer.toString(y));
        save();
    }

    // ---- historia i ostatni odczyt ----
    static String history() { return get("hist", ""); }
    static void setHistory(String h) { put("hist", h); }

    static synchronized void saveLast(GlucoseData d) {
        p.setProperty("l_mgdl", Integer.toString(d.mgdl));
        p.setProperty("l_val", Float.toString(d.value));
        p.setProperty("l_mmol", Boolean.toString(d.mmol));
        p.setProperty("l_rate", Float.toString(d.rate));
        p.setProperty("l_delta", Float.toString(d.delta));
        p.setProperty("l_time", Long.toString(d.time));
        p.setProperty("l_src", Float.toString(d.srcRate));
        p.setProperty("l_calc", Boolean.toString(d.rateCalc));
        save();
    }

    static synchronized GlucoseData loadLast() {
        try {
            long t = Long.parseLong(p.getProperty("l_time", "0"));
            if (t == 0) return null;
            float rate = Float.parseFloat(p.getProperty("l_rate", "NaN"));
            return new GlucoseData(Integer.parseInt(p.getProperty("l_mgdl")), Float.parseFloat(p.getProperty("l_val")),
                    Boolean.parseBoolean(p.getProperty("l_mmol")), rate,
                    Float.parseFloat(p.getProperty("l_delta", "NaN")), t, 0, false,
                    Float.parseFloat(p.getProperty("l_src", Float.toString(rate))),
                    Boolean.parseBoolean(p.getProperty("l_calc", "false")));
        } catch (Exception e) {
            return null;
        }
    }

    // ---- hasło: AES-GCM z kluczem z nazwy użytkownika Windows i komputera ----
    // To zaciemnienie (hasło nie leży jawnym tekstem), a nie pełna ochrona przed kimś z dostępem do konta Windows.

    private static SecretKeySpec key() throws Exception {
        String seed = "GlucoLED|" + System.getProperty("user.name") + "|" + System.getenv("COMPUTERNAME");
        byte[] k = MessageDigest.getInstance("SHA-256").digest(seed.getBytes(StandardCharsets.UTF_8));
        return new SecretKeySpec(k, "AES");
    }

    static String encrypt(String plain) {
        if (plain == null || plain.isEmpty()) return "";
        try {
            byte[] iv = new byte[12];
            new SecureRandom().nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] all = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, all, 0, iv.length);
            System.arraycopy(ct, 0, all, iv.length, ct.length);
            return Base64.getEncoder().encodeToString(all);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static String decrypt(String enc) {
        if (enc == null || enc.isEmpty()) return "";
        try {
            byte[] all = Base64.getDecoder().decode(enc);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, all, 0, 12));
            return new String(c.doFinal(all, 12, all.length - 12), StandardCharsets.UTF_8);
        } catch (Exception e) {
            Log.add(L.t("Nie można odczytać zapisanego hasła (inny użytkownik/komputer?) - podaj je ponownie", "Cannot read the saved password (different user/computer?) - enter it again"));
            return "";
        }
    }
}
