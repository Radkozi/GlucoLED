package pl.radek.glucoled;

import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Deque;

/** Dziennik w pamięci (ostatnie 300 wpisów) i w pliku %APPDATA%\GlucoLED\glucoled.log. */
final class Log {
    private Log() {}

    private static final Deque<String> lines = new ArrayDeque<>();
    private static final SimpleDateFormat F = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

    static synchronized void add(String msg) {
        String line = F.format(new Date()) + "  " + msg;
        lines.addLast(line);
        while (lines.size() > 300) lines.removeFirst();
        System.out.println(line);
        try {
            File f = new File(Settings.dir(), "glucoled.log");
            if (f.length() > 1_000_000) f.delete();
            try (FileWriter w = new FileWriter(f, true)) {
                w.write(line + System.lineSeparator());
            }
        } catch (Exception ignored) {
        }
    }

    static synchronized String text() {
        StringBuilder sb = new StringBuilder();
        for (String l : lines) sb.append(l).append('\n');
        return sb.toString();
    }
}
