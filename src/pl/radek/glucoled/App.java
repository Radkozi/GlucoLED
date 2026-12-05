package pl.radek.glucoled;

import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JComponent;
import javax.swing.JPanel;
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
import java.awt.Dimension;
import java.awt.Graphics;
import java.util.Locale;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/** GlucoLED dla Windows: pływające okno z matrycą LED 64x16 (+ wykres 64x32), dane z LibreLinkUp. */
public final class App implements Poller.Listener {
    private final JFrame frame = new JFrame("GlucoLED");
    private final LedPanel panel = new LedPanel(64, 16, now -> Renderer.render(dataRef(), now, 64, 16,
            Settings.brightness(), false, Settings.prediction()));
    /**
     * Wykres 256x64 w tym samym miejscu co wcześniej (64x32 diod głównych): dioda 1/4 szerokości i 1/2 wysokości;
     * kolumny 0-14 opisy osi Y, 15 przerwa, 16-255 wykres (240 kolumn).
     */
    private final LedPanel chart = new LedPanel(256, 64, 0.25f, 0.5f, now -> {
                ChartRenderer.autoScale = Settings.chartAuto();
                ChartRenderer.hourLines = Settings.chartHourLines();
                return ChartRenderer.render(ChartData.points(), now, Settings.chartHours(), 256, 64,
                        Settings.brightness(), Settings.chartLines(), Settings.yAxis());
            });
    private final JComponent gap = new JComponent() {
        @Override
        public Dimension getPreferredSize() {
            return new Dimension(64 * Settings.ledSize(), Settings.ledSize());
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(Color.BLACK);
            g.fillRect(0, 0, getWidth(), getHeight());
        }
    };
    private Poller poller;
    private volatile String statusText = "...";
    private volatile boolean statusError;

    private GlucoseData dataRef() {
        return panel.data();
    }

    public static void main(String[] args) {
        System.setProperty("sun.java2d.uiScale.enabled", "true");
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> fatal(e));
        try {
            Settings.load();
            Colors.load();
            Renderer.arrowStyle = ArrowStyle.of(Settings.arrowStyle());
            Locale.setDefault(L.en() ? Locale.ENGLISH : Locale.forLanguageTag("pl-PL"));
            Log.add("Java " + System.getProperty("java.version") + ", " + System.getProperty("os.name")
                    + ", " + L.t("ustawienia: ", "settings: ") + Settings.dir());
        } catch (Throwable e) {
            fatal(e);
        }
        if (args.length > 0 && "--test-autostart".equals(args[0])) { // test w CI
            Log.add("TEST autostart: exe=" + Autostart.exePath() + " lnk=" + Autostart.shortcut());
            Log.add("TEST autostart: set(true) -> " + Autostart.set(true) + ", enabled=" + Autostart.enabled());
            Log.add("TEST autostart: set(false) -> " + Autostart.set(false) + ", enabled=" + Autostart.enabled());
            System.exit(0);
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
            Log.add(L.t("BŁĄD KRYTYCZNY: ", "FATAL ERROR: ") + trace);
        } catch (Throwable ignored) {
        }
        try {
            javax.swing.JTextArea ta = new javax.swing.JTextArea(trace, 18, 80);
            ta.setEditable(false);
            javax.swing.JOptionPane.showMessageDialog(null, new javax.swing.JScrollPane(ta),
                    L.t("GlucoLED - błąd", "GlucoLED - error"), javax.swing.JOptionPane.ERROR_MESSAGE);
        } catch (Throwable ignored) {
        }
    }

    private void start() {
        Log.add(L.t("GlucoLED-Win uruchomiony", "GlucoLED-Win started"));
        statusText = L.t("Uruchamianie...", "Starting...");
        GlucoseData last = Settings.loadLast();
        panel.setData(last);

        JPanel root = new JPanel();
        root.setLayout(new BoxLayout(root, BoxLayout.Y_AXIS));
        root.setBackground(Color.BLACK);
        root.add(panel);
        root.add(gap);
        root.add(chart);

        frame.setUndecorated(true);
        frame.setBackground(Color.BLACK);
        frame.setAlwaysOnTop(Settings.onTop());
        frame.setContentPane(root);
        applyLayout();
        placeWindow();
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                exit();
            }
        });
        installMouse(panel);
        installMouse(chart);
        installMouse(gap);
        frame.setVisible(true);

        // odświeżanie obrazu: zegar, wiek odczytu, miganie strzałki (BLINK_MS)
        new Timer(500, e -> {
            panel.repaint();
            if (chart.isVisible()) chart.repaint();
        }).start();

        poller = new Poller(this, last);
        if (Settings.email().isEmpty() || Settings.password().isEmpty()) {
            SwingUtilities.invokeLater(this::openAccount);
        }
        poller.start();
    }

    /** Pokazuje/ukrywa wykres i dopasowuje rozmiar okna. */
    private void applyLayout() {
        boolean on = Settings.chart();
        chart.setVisible(on);
        gap.setVisible(on);
        gap.revalidate();
        frame.pack();
    }

    // ------------------------------------------------------------------ Poller.Listener

    @Override
    public void onData(GlucoseData d) {
        SwingUtilities.invokeLater(() -> panel.setData(d));
    }

    @Override
    public void onChart() {
        SwingUtilities.invokeLater(chart::repaint);
    }

    @Override
    public void onStatus(String text, boolean error) {
        statusText = text;
        statusError = error;
        SwingUtilities.invokeLater(() -> {
            String t = tooltip();
            panel.setToolTipText(t);
            chart.setToolTipText(t);
        });
    }

    private String tooltip() {
        GlucoseData d = panel.data();
        String s = "<html>";
        if (d != null) {
            long min = (System.currentTimeMillis() - d.time) / 60000;
            s += "<b>" + Renderer.formatValue(d) + (d.mmol ? " mmol/L" : " mg/dL") + "</b>, " + min
                    + L.t(" min temu", " min ago") + "<br>";
        }
        if (Settings.chart())
            s += L.t("Wykres: ostatnie ", "Chart: last ") + Settings.chartHours() + " h<br>";
        s += (statusError ? "<font color='red'>" + L.t("Błąd: ", "Error: ") : "Status: ") + esc(statusText)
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

    private void installMouse(JComponent comp) {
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
                comp.setToolTipText(tooltip());
            }
        };
        comp.addMouseListener(m);
        comp.addMouseMotionListener(m);
    }

    private void showMenu(MouseEvent e) {
        JPopupMenu menu = new JPopupMenu();

        JMenuItem st = new JMenuItem((statusError ? L.t("Błąd: ", "Error: ") : "Status: ") + shorten(statusText));
        st.setEnabled(false);
        menu.add(st);
        if (!Settings.patientName().isEmpty()) {
            JMenuItem who = new JMenuItem(L.t("Osoba: ", "Person: ") + Settings.patientName());
            who.setEnabled(false);
            menu.add(who);
        }
        menu.addSeparator();

        // pole wyboru jak w GlucoLED 1.6: delta albo prognoza
        ButtonGroup g = new ButtonGroup();
        JRadioButtonMenuItem delta = new JRadioButtonMenuItem(L.t("Pokaż deltę", "Show delta"), !Settings.prediction());
        JRadioButtonMenuItem pred = new JRadioButtonMenuItem(L.t("Pokaż prognozę za 20 min", "Show 20 min prediction"),
                Settings.prediction());
        g.add(delta);
        g.add(pred);
        delta.addActionListener(a -> { Settings.setPrediction(false); panel.repaint(); });
        pred.addActionListener(a -> { Settings.setPrediction(true); panel.repaint(); });
        menu.add(delta);
        menu.add(pred);

        JCheckBoxMenuItem calc = new JCheckBoxMenuItem(L.t("Licz trend z odczytów (10 min)",
                "Calculate trend from readings (10 min)"), Settings.calcTrend());
        calc.addActionListener(a -> Settings.setCalcTrend(calc.isSelected()));
        menu.add(calc);
        menu.addSeparator();

        // wykres trendu
        JMenu chartMenu = new JMenu(L.t("Wykres trendu", "Trend chart"));
        JCheckBoxMenuItem chartOn = new JCheckBoxMenuItem(L.t("Pokaż wykres pod spodem (128x64)",
                "Show chart below (128x64)"), Settings.chart());
        chartOn.addActionListener(a -> {
            Settings.setChart(chartOn.isSelected());
            applyLayout();
        });
        chartMenu.add(chartOn);
        chartMenu.addSeparator();
        ButtonGroup hg = new ButtonGroup();
        for (int h = 1; h <= 4; h++) {
            int hh = h;
            JRadioButtonMenuItem it = new JRadioButtonMenuItem(L.t("Ostatnie ", "Last ") + h + " h",
                    Settings.chartHours() == h);
            it.addActionListener(a -> { Settings.setChartHours(hh); chart.repaint(); });
            hg.add(it);
            chartMenu.add(it);
        }
        chartMenu.addSeparator();
        JCheckBoxMenuItem lines = new JCheckBoxMenuItem(L.t("Linie zakresu 70 / 180", "Range lines 70 / 180"),
                Settings.chartLines());
        lines.addActionListener(a -> { Settings.setChartLines(lines.isSelected()); chart.repaint(); });
        chartMenu.add(lines);
        JCheckBoxMenuItem hl = new JCheckBoxMenuItem(L.t("Linie godzin", "Hour lines"), Settings.chartHourLines());
        hl.addActionListener(a -> { Settings.setChartHourLines(hl.isSelected()); chart.repaint(); });
        chartMenu.add(hl);
        JCheckBoxMenuItem auto = new JCheckBoxMenuItem(L.t("Skala automatyczna", "Automatic scale"), Settings.chartAuto());
        auto.addActionListener(a -> { Settings.setChartAuto(auto.isSelected()); chart.repaint(); });
        chartMenu.add(auto);
        JCheckBoxMenuItem axis = new JCheckBoxMenuItem(L.t("Opisy osi Y", "Y axis labels"), Settings.yAxis());
        axis.addActionListener(a -> { Settings.setYAxis(axis.isSelected()); chart.repaint(); });
        chartMenu.add(axis);
        menu.add(chartMenu);
        menu.addSeparator();

        JMenuItem rc = new JMenuItem(L.t("Zakres i kolory...", "Range and colors..."));
        rc.addActionListener(a -> {
            boolean wasTop = frame.isAlwaysOnTop();
            frame.setAlwaysOnTop(false);
            if (new RangeColorsDialog(frame).showDialog()) {
                panel.repaint();
                chart.repaint();
            }
            frame.setAlwaysOnTop(wasTop);
        });
        menu.add(rc);

        JMenu bright = new JMenu(L.t("Jasność", "Brightness"));
        ButtonGroup bg = new ButtonGroup();
        for (int v : new int[]{25, 40, 50, 60, 75, 100}) {
            JRadioButtonMenuItem it = new JRadioButtonMenuItem(v + "%", Settings.brightness() == v);
            it.addActionListener(a -> { Settings.setBrightness(v); panel.repaint(); chart.repaint(); });
            bg.add(it);
            bright.add(it);
        }
        menu.add(bright);

        JMenu size = new JMenu(L.t("Rozmiar diody", "LED size"));
        ButtonGroup sg = new ButtonGroup();
        for (int v : new int[]{3, 4, 5, 6, 8, 10, 12, 14, 16}) {
            JRadioButtonMenuItem it = new JRadioButtonMenuItem(v + " px  (" + (64 * v) + "x" + (16 * v) + ")",
                    Settings.ledSize() == v);
            it.addActionListener(a -> {
                Settings.setLedSize(v);
                panel.setLedSize(v);
                chart.setLedSize(v);
                applyLayout();
            });
            sg.add(it);
            size.add(it);
        }
        menu.add(size);

        JCheckBoxMenuItem off = new JCheckBoxMenuItem(L.t("Pokaż zgaszone diody", "Show unlit LEDs"), Settings.showOff());
        off.addActionListener(a -> { Settings.setShowOff(off.isSelected()); panel.repaint(); chart.repaint(); });
        menu.add(off);

        JCheckBoxMenuItem top = new JCheckBoxMenuItem(L.t("Zawsze na wierzchu", "Always on top"), Settings.onTop());
        top.addActionListener(a -> {
            Settings.setOnTop(top.isSelected());
            frame.setAlwaysOnTop(top.isSelected());
        });
        menu.add(top);

        JCheckBoxMenuItem autostart = new JCheckBoxMenuItem(L.t("Uruchamiaj razem z Windows",
                "Start with Windows"), Autostart.enabled());
        autostart.setEnabled(Autostart.available());
        autostart.addActionListener(a -> {
            String err = Autostart.set(autostart.isSelected());
            if (err != null) {
                Log.add(L.t("Autostart - błąd: ", "Autostart - error: ") + err);
                javax.swing.JOptionPane.showMessageDialog(frame, err, "GlucoLED",
                        javax.swing.JOptionPane.ERROR_MESSAGE);
            }
        });
        menu.add(autostart);

        JMenu arrows = new JMenu(L.t("Strzałki trendu", "Trend arrows"));
        ButtonGroup ag = new ButtonGroup();
        for (ArrowStyle style : ArrowStyle.values()) {
            JRadioButtonMenuItem it = new JRadioButtonMenuItem(style.label + "  (" + (style.maxLevel() == 3
                    ? L.t("7 strzałek", "7 arrows") : L.t("5 strzałek", "5 arrows")) + ", "
                    + style.windowMin + " min)", Renderer.arrowStyle == style);
            it.addActionListener(a -> {
                Settings.setArrowStyle(style.name());
                Renderer.arrowStyle = style;
                Renderer.resetTrend();
                Log.add(L.t("Strzałki trendu: ", "Trend arrows: ") + style.label);
                panel.repaint();
            });
            ag.add(it);
            arrows.add(it);
        }
        menu.add(arrows);

        JMenu lang = new JMenu(L.t("Język / Language", "Language / Język"));
        ButtonGroup lg = new ButtonGroup();
        JRadioButtonMenuItem pl = new JRadioButtonMenuItem("Polski", !L.en());
        JRadioButtonMenuItem en = new JRadioButtonMenuItem("English", L.en());
        pl.addActionListener(a -> setLang("pl"));
        en.addActionListener(a -> setLang("en"));
        lg.add(pl);
        lg.add(en);
        lang.add(pl);
        lang.add(en);
        menu.add(lang);
        menu.addSeparator();

        JMenuItem acc = new JMenuItem(L.t("Konto LibreLinkUp...", "LibreLinkUp account..."));
        acc.addActionListener(a -> openAccount());
        menu.add(acc);
        JMenuItem ref = new JMenuItem(L.t("Odśwież teraz", "Refresh now"));
        ref.addActionListener(a -> poller.refreshNow(false));
        menu.add(ref);
        JMenuItem log = new JMenuItem(L.t("Dziennik...", "Log..."));
        log.addActionListener(a -> showLog());
        menu.add(log);
        menu.addSeparator();
        JMenuItem quit = new JMenuItem(L.t("Zamknij", "Exit"));
        quit.addActionListener(a -> exit());
        menu.add(quit);

        menu.show(e.getComponent(), e.getX(), e.getY());
    }

    private void setLang(String l) {
        Settings.setLang(l);
        Locale.setDefault(L.en() ? Locale.ENGLISH : Locale.forLanguageTag("pl-PL"));
        JComponent.setDefaultLocale(Locale.getDefault());
        Log.add(L.t("Język: polski", "Language: English"));
        poller.refreshNow(false); // komunikat statusu w nowym języku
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
        JFrame f = new JFrame(L.t("GlucoLED - dziennik", "GlucoLED - log"));
        f.setContentPane(new JScrollPane(ta));
        f.pack();
        f.setLocationRelativeTo(null);
        f.setAlwaysOnTop(true);
        f.setVisible(true);
    }

    private void exit() {
        Settings.setPos(frame.getX(), frame.getY());
        Log.add(L.t("Zamknięto", "Closed"));
        System.exit(0);
    }
}
