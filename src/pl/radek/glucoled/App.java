package pl.radek.glucoled;

import javax.swing.ButtonGroup;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JFrame;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/** GlucoLED dla Windows: pływające okno z matrycą LED 64x16, dane z LibreLinkUp. */
public final class App implements Poller.Listener {
    private final JFrame frame = new JFrame("GlucoLED");
    private final LedPanel panel = new LedPanel();
    private Poller poller;
    private volatile String statusText = "Uruchamianie...";
    private volatile boolean statusError;

    public static void main(String[] args) {
        System.setProperty("sun.java2d.uiScale.enabled", "true");
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> fatal(e));
        try {
            Settings.load();
            Log.add("Java " + System.getProperty("java.version") + ", " + System.getProperty("os.name")
                    + ", ustawienia: " + Settings.dir());
        } catch (Throwable e) {
            fatal(e);
        }
        SwingUtilities.invokeLater(() -> {
            try {
                new App().start();
            } catch (Throwable e) {
                fatal(e);
            }
        });
    }

    /** Każdy nieobsłużony błąd: zapis do dziennika i okno z dokładną treścią (zamiast cichego zamknięcia). */
    static void fatal(Throwable e) {
        java.io.StringWriter sw = new java.io.StringWriter();
        e.printStackTrace(new java.io.PrintWriter(sw));
        String trace = sw.toString();
        try {
            Log.add("BŁĄD KRYTYCZNY: " + trace);
        } catch (Throwable ignored) {
        }
        try {
            javax.swing.JTextArea ta = new javax.swing.JTextArea(trace, 18, 80);
            ta.setEditable(false);
            javax.swing.JOptionPane.showMessageDialog(null, new javax.swing.JScrollPane(ta),
                    "GlucoLED - błąd", javax.swing.JOptionPane.ERROR_MESSAGE);
        } catch (Throwable ignored) {
        }
    }

    private void start() {
        Log.add("GlucoLED-Win uruchomiony");
        GlucoseData last = Settings.loadLast();
        panel.setData(last);

        frame.setUndecorated(true);
        frame.setBackground(Color.BLACK);
        frame.setAlwaysOnTop(Settings.onTop());
        frame.setContentPane(panel);
        frame.pack();
        placeWindow();
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                exit();
            }
        });
        installMouse();
        frame.setVisible(true);

        // odświeżanie obrazu: zegar, wiek odczytu, miganie strzałki (BLINK_MS)
        new Timer(500, e -> panel.repaint()).start();

        poller = new Poller(this, last);
        if (Settings.email().isEmpty() || Settings.password().isEmpty()) {
            SwingUtilities.invokeLater(this::openAccount);
        }
        poller.start();
    }

    // ------------------------------------------------------------------ Poller.Listener

    @Override
    public void onData(GlucoseData d) {
        SwingUtilities.invokeLater(() -> panel.setData(d));
    }

    @Override
    public void onStatus(String text, boolean error) {
        statusText = text;
        statusError = error;
        SwingUtilities.invokeLater(() -> panel.setToolTipText(tooltip()));
    }

    private String tooltip() {
        GlucoseData d = panel.data();
        String s = "<html>";
        if (d != null) {
            long min = (System.currentTimeMillis() - d.time) / 60000;
            s += "<b>" + Renderer.formatValue(d) + (d.mmol ? " mmol/L" : " mg/dL") + "</b>, " + min + " min temu<br>";
        }
        s += (statusError ? "<font color='red'>Błąd: " : "Status: ") + esc(statusText)
                + (statusError ? "</font>" : "") + "</html>";
        return s;
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;");
    }

    // ------------------------------------------------------------------ okno

    private void placeWindow() {
        int x = Settings.winX(), y = Settings.winY();
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        boolean visible = false;
        if (x != Integer.MIN_VALUE) {
            for (java.awt.GraphicsDevice gd : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices())
                if (gd.getDefaultConfiguration().getBounds().contains(x + 20, y + 20)) visible = true;
        }
        if (visible) frame.setLocation(x, y);
        else frame.setLocation(screen.x + screen.width - frame.getWidth() - 20, screen.y + 20);
    }

    private void installMouse() {
        MouseAdapter m = new MouseAdapter() {
            Point start;

            @Override
            public void mousePressed(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    showMenu(e);
                    return;
                }
                if (SwingUtilities.isLeftMouseButton(e)) start = e.getPoint();
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    showMenu(e);
                    return;
                }
                if (start != null) {
                    start = null;
                    Settings.setPos(frame.getX(), frame.getY());
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (start == null) return;
                Point p = e.getLocationOnScreen();
                frame.setLocation(p.x - start.x, p.y - start.y);
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2) poller.refreshNow(false);
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                panel.setToolTipText(tooltip());
            }
        };
        panel.addMouseListener(m);
        panel.addMouseMotionListener(m);
    }

    private void showMenu(MouseEvent e) {
        JPopupMenu menu = new JPopupMenu();

        JMenuItem st = new JMenuItem(statusError ? "Błąd: " + shorten(statusText) : "Status: " + shorten(statusText));
        st.setEnabled(false);
        menu.add(st);
        if (!Settings.patientName().isEmpty()) {
            JMenuItem who = new JMenuItem("Osoba: " + Settings.patientName());
            who.setEnabled(false);
            menu.add(who);
        }
        menu.addSeparator();

        // pole wyboru jak w GlucoLED 1.6: delta albo prognoza
        ButtonGroup g = new ButtonGroup();
        JRadioButtonMenuItem delta = new JRadioButtonMenuItem("Pokaż deltę", !Settings.prediction());
        JRadioButtonMenuItem pred = new JRadioButtonMenuItem("Pokaż prognozę za 20 min", Settings.prediction());
        g.add(delta);
        g.add(pred);
        delta.addActionListener(a -> { Settings.setPrediction(false); panel.repaint(); });
        pred.addActionListener(a -> { Settings.setPrediction(true); panel.repaint(); });
        menu.add(delta);
        menu.add(pred);

        JCheckBoxMenuItem calc = new JCheckBoxMenuItem("Licz trend z odczytów (10 min)", Settings.calcTrend());
        calc.addActionListener(a -> Settings.setCalcTrend(calc.isSelected()));
        menu.add(calc);
        menu.addSeparator();

        JMenu bright = new JMenu("Jasność");
        ButtonGroup bg = new ButtonGroup();
        for (int v : new int[]{25, 40, 50, 60, 75, 100}) {
            JRadioButtonMenuItem it = new JRadioButtonMenuItem(v + "%", Settings.brightness() == v);
            it.addActionListener(a -> { Settings.setBrightness(v); panel.repaint(); });
            bg.add(it);
            bright.add(it);
        }
        menu.add(bright);

        JMenu size = new JMenu("Rozmiar diody");
        ButtonGroup sg = new ButtonGroup();
        for (int v : new int[]{3, 4, 5, 6, 8, 10, 12, 14, 16}) {
            JRadioButtonMenuItem it = new JRadioButtonMenuItem(v + " px  (" + (64 * v) + "x" + (16 * v) + ")",
                    Settings.ledSize() == v);
            it.addActionListener(a -> {
                Settings.setLedSize(v);
                panel.setLedSize(v);
                frame.pack();
            });
            sg.add(it);
            size.add(it);
        }
        menu.add(size);

        JCheckBoxMenuItem off = new JCheckBoxMenuItem("Pokaż zgaszone diody", Settings.showOff());
        off.addActionListener(a -> { Settings.setShowOff(off.isSelected()); panel.repaint(); });
        menu.add(off);

        JCheckBoxMenuItem top = new JCheckBoxMenuItem("Zawsze na wierzchu", Settings.onTop());
        top.addActionListener(a -> {
            Settings.setOnTop(top.isSelected());
            frame.setAlwaysOnTop(top.isSelected());
        });
        menu.add(top);
        menu.addSeparator();

        JMenuItem acc = new JMenuItem("Konto LibreLinkUp...");
        acc.addActionListener(a -> openAccount());
        menu.add(acc);
        JMenuItem ref = new JMenuItem("Odśwież teraz");
        ref.addActionListener(a -> poller.refreshNow(false));
        menu.add(ref);
        JMenuItem log = new JMenuItem("Dziennik...");
        log.addActionListener(a -> showLog());
        menu.add(log);
        menu.addSeparator();
        JMenuItem quit = new JMenuItem("Zamknij");
        quit.addActionListener(a -> exit());
        menu.add(quit);

        menu.show(e.getComponent(), e.getX(), e.getY());
    }

    private static String shorten(String s) {
        if (s == null) return "";
        return s.length() > 70 ? s.substring(0, 70) + "..." : s;
    }

    private void openAccount() {
        boolean wasTop = frame.isAlwaysOnTop();
        frame.setAlwaysOnTop(false);
        boolean saved = new LoginDialog(frame).showDialog();
        frame.setAlwaysOnTop(wasTop);
        if (saved) poller.refreshNow(true);
    }

    private void showLog() {
        JTextArea ta = new JTextArea(Log.text(), 24, 90);
        ta.setEditable(false);
        ta.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        ta.setCaretPosition(ta.getDocument().getLength());
        JFrame f = new JFrame("GlucoLED - dziennik");
        f.setContentPane(new JScrollPane(ta));
        f.pack();
        f.setLocationRelativeTo(null);
        f.setAlwaysOnTop(true);
        f.setVisible(true);
    }

    private void exit() {
        Settings.setPos(frame.getX(), frame.getY());
        Log.add("Zamknięto");
        System.exit(0);
    }
}
