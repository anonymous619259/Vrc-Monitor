package vrcmonitor;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.FlowLayout;

/** Modal dialog for the polling intervals and notification switch. */
final class SettingsDialog extends JDialog {

    SettingsDialog(JFrame owner, Settings settings, Runnable onSaved) {
        super(owner, "Settings", true);
        getContentPane().setBackground(Theme.BG);

        JPanel root = new Glass.Backdrop(this, new BorderLayout(0, 16));
        root.setBorder(BorderFactory.createEmptyBorder(20, 22, 16, 22));
        root.setBackground(Theme.BG);

        JSpinner friends = spinner(settings.userInterval, 30, 3600, 30);
        JSpinner gap     = spinner(settings.userGap, 0, 30, 1);
        JSpinner self    = spinner(settings.selfInterval, 10, 3600, 10);
        JCheckBox notify = new JCheckBox("Desktop notifications when a friend comes online", settings.notifications);
        notify.setFont(Theme.ui(Font.PLAIN, 12));
        notify.setOpaque(false);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(6, 0, 6, 14);
        c.anchor = GridBagConstraints.WEST;

        addRow(form, c, 0, "Check friends every (seconds)", friends);
        addRow(form, c, 1, "Pause between friends (seconds)", gap);
        addRow(form, c, 2, "Check my own instance every (seconds)", self);
        c.gridx = 0; c.gridy = 3; c.gridwidth = 2; c.insets = new Insets(14, 0, 0, 0);
        form.add(notify, c);

        root.add(Ui.label("Settings", Theme.ui(Font.BOLD, 16), Theme.TEXT), BorderLayout.NORTH);
        root.add(form, BorderLayout.CENTER);

        JButton cancel = Ui.ghost("Cancel");
        cancel.addActionListener(e -> dispose());
        JButton save = Ui.primary("Save");
        save.addActionListener(e -> {
            settings.userInterval  = (Integer) friends.getValue();
            settings.userGap       = (Integer) gap.getValue();
            settings.selfInterval  = (Integer) self.getValue();
            settings.notifications = notify.isSelected();
            settings.save();
            onSaved.run();
            dispose();
        });
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(cancel);
        buttons.add(save);
        root.add(buttons, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().setDefaultButton(save);
        pack();
        setResizable(false);
        setLocationRelativeTo(owner);
    }

    private static JSpinner spinner(int value, int min, int max, int step) {
        JSpinner s = new JSpinner(new SpinnerNumberModel(value, min, max, step));
        s.setFont(Theme.ui(Font.PLAIN, 12));
        return s;
    }

    private static void addRow(JPanel form, GridBagConstraints c, int row, String label, JSpinner spinner) {
        c.gridy = row; c.gridwidth = 1; c.insets = new Insets(6, 0, 6, 14);
        c.gridx = 0;
        form.add(Ui.label(label, Theme.ui(Font.PLAIN, 12), Theme.TEXT_DIM), c);
        c.gridx = 1;
        form.add(spinner, c);
    }
}
