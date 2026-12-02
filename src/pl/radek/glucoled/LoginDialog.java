package pl.radek.glucoled;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.util.List;

/**
 * Okno konta LibreLinkUp. Po udanym zalogowaniu pola są zablokowane i hasła nie da się podejrzeć;
 * zmiana konta tylko przez "Wyczyść".
 */
final class LoginDialog extends JDialog {
    private final JTextField email = new JTextField(26);
    private final JPasswordField pass = new JPasswordField(26);
    private final JCheckBox show = new JCheckBox(L.t("Pokaż hasło", "Show password"));
    private final JComboBox<LibreLinkUp.Patient> patient = new JComboBox<>();
    private final JLabel status = new JLabel(" ");
    private final JButton loginBtn = new JButton(L.t("Zaloguj i sprawdź", "Log in and check"));
    private final JButton clearBtn = new JButton(L.t("Wyczyść", "Clear"));
    private final JButton saveBtn = new JButton(L.t("Zapisz", "Save"));
    private final char echo;
    private String host = "";
    private boolean saved;
    private boolean locked;

    LoginDialog(Window owner) {
        super(owner, L.t("GlucoLED - konto LibreLinkUp", "GlucoLED - LibreLinkUp account"), ModalityType.APPLICATION_MODAL);
        setAlwaysOnTop(true);
        echo = pass.getEchoChar();

        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;

        JLabel info = new JLabel(L.t(
                "<html>Dane konta <b>LibreLinkUp</b> (aplikacja obserwującego),<br>na które udostępniono odczyty z LibreLink.</html>",
                "<html><b>LibreLinkUp</b> account (the follower app)<br>that LibreLink readings are shared with.</html>"));
        c.gridx = 0; c.gridy = 0; c.gridwidth = 2;
        p.add(info, c);
        c.gridwidth = 1;

        c.gridy = 1; c.gridx = 0; p.add(new JLabel(L.t("E-mail:", "E-mail:")), c);
        c.gridx = 1; p.add(email, c);
        c.gridy = 2; c.gridx = 0; p.add(new JLabel(L.t("Hasło:", "Password:")), c);
        c.gridx = 1; p.add(pass, c);
        show.addActionListener(e -> pass.setEchoChar(show.isSelected() && !locked ? (char) 0 : echo));
        c.gridy = 3; c.gridx = 1; p.add(show, c);

        c.gridy = 4; c.gridx = 0; p.add(new JLabel(L.t("Osoba:", "Person:")), c);
        c.gridx = 1; p.add(patient, c);
        patient.setEnabled(false);

        status.setPreferredSize(new Dimension(400, 48));
        status.setVerticalAlignment(JLabel.TOP);
        c.gridy = 5; c.gridx = 0; c.gridwidth = 2; p.add(status, c);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton cancel = new JButton(L.t("Anuluj", "Cancel"));
        buttons.add(loginBtn);
        buttons.add(clearBtn);
        buttons.add(saveBtn);
        buttons.add(cancel);
        c.gridy = 6; p.add(buttons, c);

        loginBtn.addActionListener(e -> doLogin());
        clearBtn.addActionListener(e -> doClear());
        saveBtn.addActionListener(e -> doSave());
        cancel.addActionListener(e -> dispose());

        // zapisane, działające konto -> od razu zablokowane
        String savedPass = Settings.password();
        if (!Settings.email().isEmpty() && !savedPass.isEmpty()) {
            email.setText(Settings.email());
            pass.setText(savedPass);
            host = Settings.host();
            if (!Settings.patientId().isEmpty())
                patient.addItem(new LibreLinkUp.Patient(Settings.patientId(), Settings.patientName()));
            lock();
            status.setForeground(Color.DARK_GRAY);
            status.setText(L.t("<html>Konto zapisane. Aby zmienić użytkownika, kliknij <b>Wyczyść</b>.</html>",
                    "<html>Account saved. To change the user, click <b>Clear</b>.</html>"));
        } else {
            unlock();
        }

        setContentPane(p);
        pack();
        setResizable(false);
        setLocationRelativeTo(null);
    }

    boolean showDialog() {
        setVisible(true);
        return saved;
    }

    /** Po udanym logowaniu: bez edycji i bez podglądu hasła. */
    private void lock() {
        locked = true;
        show.setSelected(false);
        show.setEnabled(false);
        pass.setEchoChar(echo);
        email.setEditable(false);
        pass.setEditable(false);
        saveBtn.setEnabled(patient.getItemCount() > 0);
        getRootPane().setDefaultButton(saveBtn);
    }

    private void unlock() {
        locked = false;
        show.setEnabled(true);
        email.setEditable(true);
        pass.setEditable(true);
        saveBtn.setEnabled(false);
        getRootPane().setDefaultButton(loginBtn);
    }

    private void doClear() {
        email.setText("");
        pass.setText("");
        show.setSelected(false);
        pass.setEchoChar(echo);
        patient.removeAllItems();
        patient.setEnabled(false);
        host = "";
        unlock();
        status.setForeground(Color.DARK_GRAY);
        status.setText(L.t("Wpisz nowy e-mail i hasło, potem kliknij Zaloguj i sprawdź.",
                "Enter a new e-mail and password, then click Log in and check."));
        email.requestFocusInWindow();
    }

    private void doLogin() {
        String em = email.getText().trim(), pw = new String(pass.getPassword());
        if (em.isEmpty() || pw.isEmpty()) {
            error(L.t("Podaj e-mail i hasło.", "Enter the e-mail and password."));
            return;
        }
        loginBtn.setEnabled(false);
        clearBtn.setEnabled(false);
        saveBtn.setEnabled(false);
        status.setForeground(Color.DARK_GRAY);
        status.setText(L.t("Łączenie z LibreLinkUp...", "Connecting to LibreLinkUp..."));
        new SwingWorker<List<LibreLinkUp.Patient>, Void>() {
            String err;
            String h;

            @Override
            protected List<LibreLinkUp.Patient> doInBackground() {
                try {
                    LibreLinkUp c = new LibreLinkUp(em, pw, "");
                    c.login();
                    h = c.host();
                    return c.patients();
                } catch (LibreLinkUp.LluException ex) {
                    err = ex.getMessage();
                    Log.add(L.t("Logowanie (okno konta): ", "Login (account window): ") + err);
                    return null;
                }
            }

            @Override
            protected void done() {
                loginBtn.setEnabled(true);
                clearBtn.setEnabled(true);
                List<LibreLinkUp.Patient> list;
                try {
                    list = get();
                } catch (Exception ex) {
                    error(L.t("Nieoczekiwany błąd: ", "Unexpected error: ") + ex);
                    if (locked) saveBtn.setEnabled(patient.getItemCount() > 0);
                    return;
                }
                if (list == null) {
                    error(err);
                    if (locked) saveBtn.setEnabled(patient.getItemCount() > 0);
                    return;
                }
                if (list.isEmpty()) {
                    error(L.t("Zalogowano, ale na koncie nie ma udostępnionych danych. "
                                    + "Zaakceptuj zaproszenie z LibreLink w aplikacji LibreLinkUp.",
                            "Logged in, but the account has no shared data. "
                                    + "Accept the LibreLink invitation in the LibreLinkUp app."));
                    return;
                }
                host = h;
                patient.removeAllItems();
                for (LibreLinkUp.Patient pt : list) patient.addItem(pt);
                patient.setEnabled(list.size() > 1);
                lock();
                status.setForeground(new Color(0, 120, 0));
                status.setText(L.t("<html>Zalogowano. Znaleziono osób: " + list.size() + ". Kliknij Zapisz.</html>",
                        "<html>Logged in. People found: " + list.size() + ". Click Save.</html>"));
            }
        }.execute();
    }

    private void doSave() {
        LibreLinkUp.Patient pt = (LibreLinkUp.Patient) patient.getSelectedItem();
        String em = email.getText().trim(), pw = new String(pass.getPassword());
        if (!locked || pt == null || em.isEmpty() || pw.isEmpty()) {
            error(L.t("Najpierw zaloguj się i wybierz osobę.", "Log in and select a person first."));
            return;
        }
        Settings.setAccount(em, pw, host, pt.id, pt.name);
        Log.add(L.t("Zapisano konto ", "Saved account ") + em + L.t(", osoba: ", ", person: ") + pt.name);
        saved = true;
        dispose();
    }

    private void error(String msg) {
        status.setForeground(new Color(190, 0, 0));
        status.setText("<html>" + (msg == null ? "" : msg.replace("&", "&amp;").replace("<", "&lt;")) + "</html>");
        pack();
    }
}
