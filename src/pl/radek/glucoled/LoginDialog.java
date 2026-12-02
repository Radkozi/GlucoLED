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

/** Okno danych konta LibreLinkUp: login, hasło, wybór osoby. */
final class LoginDialog extends JDialog {
    private final JTextField email = new JTextField(Settings.email(), 26);
    private final JPasswordField pass = new JPasswordField(Settings.password(), 26);
    private final JComboBox<LibreLinkUp.Patient> patient = new JComboBox<>();
    private final JLabel status = new JLabel(" ");
    private final JButton loginBtn = new JButton("Zaloguj i sprawdź");
    private final JButton saveBtn = new JButton("Zapisz");
    private String host = "";
    private boolean saved;

    LoginDialog(Window owner) {
        super(owner, "GlucoLED - konto LibreLinkUp", ModalityType.APPLICATION_MODAL);
        setAlwaysOnTop(true);
        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;

        JLabel info = new JLabel("<html>Dane konta <b>LibreLinkUp</b> (aplikacja obserwującego),<br>"
                + "na które udostępniono odczyty z LibreLink.</html>");
        c.gridx = 0; c.gridy = 0; c.gridwidth = 2;
        p.add(info, c);
        c.gridwidth = 1;

        c.gridy = 1; c.gridx = 0; p.add(new JLabel("E-mail:"), c);
        c.gridx = 1; p.add(email, c);
        c.gridy = 2; c.gridx = 0; p.add(new JLabel("Hasło:"), c);
        c.gridx = 1; p.add(pass, c);

        JCheckBox show = new JCheckBox("Pokaż hasło");
        char echo = pass.getEchoChar();
        show.addActionListener(e -> pass.setEchoChar(show.isSelected() ? (char) 0 : echo));
        c.gridy = 3; c.gridx = 1; p.add(show, c);

        c.gridy = 4; c.gridx = 0; p.add(new JLabel("Osoba:"), c);
        c.gridx = 1; p.add(patient, c);
        patient.setEnabled(false);
        String savedId = Settings.patientId();
        if (!savedId.isEmpty()) {
            patient.addItem(new LibreLinkUp.Patient(savedId, Settings.patientName()));
            host = Settings.host();
        }

        status.setPreferredSize(new Dimension(380, 48));
        status.setVerticalAlignment(JLabel.TOP);
        c.gridy = 5; c.gridx = 0; c.gridwidth = 2; p.add(status, c);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton cancel = new JButton("Anuluj");
        buttons.add(loginBtn);
        buttons.add(saveBtn);
        buttons.add(cancel);
        c.gridy = 6; p.add(buttons, c);

        saveBtn.setEnabled(patient.getItemCount() > 0);
        loginBtn.addActionListener(e -> doLogin());
        saveBtn.addActionListener(e -> doSave());
        cancel.addActionListener(e -> dispose());
        getRootPane().setDefaultButton(loginBtn);

        setContentPane(p);
        pack();
        setResizable(false);
        setLocationRelativeTo(null);
    }

    boolean showDialog() {
        setVisible(true);
        return saved;
    }

    private void doLogin() {
        String em = email.getText().trim(), pw = new String(pass.getPassword());
        if (em.isEmpty() || pw.isEmpty()) {
            error("Podaj e-mail i hasło.");
            return;
        }
        loginBtn.setEnabled(false);
        saveBtn.setEnabled(false);
        status.setForeground(Color.DARK_GRAY);
        status.setText("Łączenie z LibreLinkUp...");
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
                    Log.add("Logowanie (okno konta): " + err);
                    return null;
                }
            }

            @Override
            protected void done() {
                loginBtn.setEnabled(true);
                List<LibreLinkUp.Patient> list;
                try {
                    list = get();
                } catch (Exception ex) {
                    error("Nieoczekiwany błąd: " + ex);
                    return;
                }
                if (list == null) {
                    error(err);
                    return;
                }
                if (list.isEmpty()) {
                    error("Zalogowano, ale na koncie nie ma udostępnionych danych. "
                            + "Zaakceptuj zaproszenie z LibreLink w aplikacji LibreLinkUp.");
                    return;
                }
                host = h;
                patient.removeAllItems();
                for (LibreLinkUp.Patient pt : list) patient.addItem(pt);
                patient.setEnabled(list.size() > 1);
                saveBtn.setEnabled(true);
                getRootPane().setDefaultButton(saveBtn);
                status.setForeground(new Color(0, 120, 0));
                status.setText("<html>Zalogowano. Znaleziono " + list.size()
                        + (list.size() == 1 ? " osobę" : " osoby/osób") + ". Kliknij Zapisz.</html>");
            }
        }.execute();
    }

    private void doSave() {
        LibreLinkUp.Patient pt = (LibreLinkUp.Patient) patient.getSelectedItem();
        String em = email.getText().trim(), pw = new String(pass.getPassword());
        if (pt == null || em.isEmpty() || pw.isEmpty()) {
            error("Najpierw zaloguj się i wybierz osobę.");
            return;
        }
        Settings.setAccount(em, pw, host, pt.id, pt.name);
        Log.add("Zapisano konto " + em + ", osoba: " + pt.name);
        saved = true;
        dispose();
    }

    private void error(String msg) {
        status.setForeground(new Color(190, 0, 0));
        status.setText("<html>" + msg.replace("&", "&amp;").replace("<", "&lt;") + "</html>");
        pack();
    }
}
