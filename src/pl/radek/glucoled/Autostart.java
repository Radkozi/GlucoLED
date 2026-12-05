package pl.radek.glucoled;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.TimeUnit;

/** Uruchamianie razem z Windows: skrót GlucoLED.lnk w folderze Autostart użytkownika. */
final class Autostart {
    private Autostart() {}

    /** Ścieżka GlucoLED.exe (ustawia ją launcher jpackage); null przy uruchomieniu z .jar. */
    static String exePath() {
        String p = System.getProperty("jpackage.app-path");
        return p != null && new File(p).isFile() ? p : null;
    }

    static File shortcut() {
        String app = System.getenv("APPDATA");
        if (app == null) return null;
        return new File(app, "Microsoft\\Windows\\Start Menu\\Programs\\Startup\\GlucoLED.lnk");
    }

    static boolean available() {
        return exePath() != null && shortcut() != null;
    }

    static boolean enabled() {
        File f = shortcut();
        return f != null && f.isFile();
    }

    /** Włącza/wyłącza autostart; zwraca null albo dokładny opis błędu. */
    static String set(boolean on) {
        File lnk = shortcut();
        String exe = exePath();
        if (lnk == null || exe == null)
            return L.t("Autostart działa tylko w zainstalowanej wersji (GlucoLED.exe).",
                    "Autostart works only in the installed version (GlucoLED.exe).");
        if (!on) {
            if (lnk.isFile() && !lnk.delete())
                return L.t("Nie można usunąć skrótu: ", "Cannot delete the shortcut: ") + lnk;
            Log.add(L.t("Autostart wyłączony", "Autostart disabled"));
            return null;
        }
        String ps = "$s=(New-Object -ComObject WScript.Shell).CreateShortcut('" + q(lnk.getPath()) + "');"
                + "$s.TargetPath='" + q(exe) + "';"
                + "$s.WorkingDirectory='" + q(new File(exe).getParent()) + "';"
                + "$s.Description='GlucoLED';$s.Save()";
        String enc = Base64.getEncoder().encodeToString(ps.getBytes(StandardCharsets.UTF_16LE));
        try {
            lnk.getParentFile().mkdirs();
            Process pr = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
                    "-ExecutionPolicy", "Bypass", "-EncodedCommand", enc).redirectErrorStream(true).start();
            String out = new String(pr.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            if (!pr.waitFor(20, TimeUnit.SECONDS)) {
                pr.destroyForcibly();
                return L.t("PowerShell nie odpowiedział w czasie", "PowerShell timed out");
            }
            if (!lnk.isFile())
                return L.t("Nie udało się utworzyć skrótu w Autostarcie. PowerShell: ",
                        "Could not create the Startup shortcut. PowerShell: ") + (out.isEmpty() ? "-" : out);
            Log.add(L.t("Autostart włączony: ", "Autostart enabled: ") + lnk);
            return null;
        } catch (Exception e) {
            return L.t("Błąd tworzenia skrótu: ", "Error creating the shortcut: ") + e;
        }
    }

    private static String q(String s) {
        return s.replace("'", "''");
    }
}
