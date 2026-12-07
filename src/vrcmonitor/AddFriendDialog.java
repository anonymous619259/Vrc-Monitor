package vrcmonitor;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.Predicate;

/** Modal dialog to add a friend: search by name, or paste a user ID and name directly. */
final class AddFriendDialog extends JDialog {

    /** Adds the friend. Returns an error message to show, or null on success. */
    interface Adder { String add(String userId, String displayName); }

    private final DefaultListModel<String> results = new DefaultListModel<>();
    private final Map<String, String[]> found = new HashMap<>(); // list text -> {userId, displayName}
    private final JTextField idField   = new JTextField();
    private final JTextField nameField = new JTextField();
    private final JLabel message = Ui.label(" ", Theme.ui(Font.PLAIN, 11), Theme.ERROR);

    AddFriendDialog(JFrame owner, VRChatApiClient api, Executor worker, Predicate<Exception> authFailure, Adder adder) {
        super(owner, "Add friend", true);
        getContentPane().setBackground(Theme.BG);

        JPanel root = new Glass.Backdrop(this, new BorderLayout(0, 12));
        root.setBorder(BorderFactory.createEmptyBorder(20, 22, 16, 22));
        root.setBackground(Theme.BG);

        // Search row
        JTextField query = new JTextField();
        Ui.placeholder(query, "Search by display name");
        query.setFont(Theme.ui(Font.PLAIN, 13));
        query.setOpaque(false);
        JButton searchButton = Ui.primary("Search");
        JPanel searchRow = new JPanel(new BorderLayout(8, 0));
        searchRow.setOpaque(false);
        searchRow.add(query, BorderLayout.CENTER);
        searchRow.add(searchButton, BorderLayout.EAST);

        JPanel top = new JPanel(new BorderLayout(0, 10));
        top.setOpaque(false);
        top.add(Ui.label("Add friend", Theme.ui(Font.BOLD, 16), Theme.TEXT), BorderLayout.NORTH);
        top.add(searchRow, BorderLayout.CENTER);
        root.add(top, BorderLayout.NORTH);

        // Results
        JList<String> list = new JList<>(results);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setFont(Theme.ui(Font.PLAIN, 13));
        list.setFixedCellHeight(28);
        list.setOpaque(false);
        list.setBackground(new java.awt.Color(0, 0, 0, 0));
        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.GLASS_BORDER, 1, true));
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setOpaque(false);
        scroll.setPreferredSize(new Dimension(420, 170));
        root.add(scroll, BorderLayout.CENTER);

        // Manual fields + buttons
        idField.setFont(Theme.ui(Font.PLAIN, 13));
        idField.setOpaque(false);
        nameField.setOpaque(false);
        nameField.setFont(Theme.ui(Font.PLAIN, 13));
        Ui.placeholder(idField, "usr_...");
        Ui.placeholder(nameField, "Display name");
        JPanel fields = new JPanel(new GridLayout(2, 2, 10, 6));
        fields.setOpaque(false);
        fields.add(Ui.label("User ID", Theme.ui(Font.PLAIN, 11), Theme.TEXT_DIM));
        fields.add(Ui.label("Display name", Theme.ui(Font.PLAIN, 11), Theme.TEXT_DIM));
        fields.add(idField);
        fields.add(nameField);

        JButton cancel = Ui.ghost("Cancel");
        cancel.addActionListener(e -> dispose());
        JButton add = Ui.primary("Add");
        add.addActionListener(e -> submit(adder));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(cancel);
        buttons.add(add);

        JPanel bottom = new JPanel(new BorderLayout(0, 6));
        bottom.setOpaque(false);
        bottom.add(fields, BorderLayout.NORTH);
        bottom.add(message, BorderLayout.CENTER);
        bottom.add(buttons, BorderLayout.SOUTH);
        root.add(bottom, BorderLayout.SOUTH);

        // Behaviour
        searchButton.addActionListener(e -> search(api, worker, authFailure, query.getText().trim()));
        query.addActionListener(e -> searchButton.doClick());
        list.addListSelectionListener(e -> {
            String[] pick = found.get(list.getSelectedValue());
            if (pick != null) { idField.setText(pick[0]); nameField.setText(pick[1]); message.setText(" "); }
        });
        list.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { if (e.getClickCount() == 2) add.doClick(); }
        });

        setContentPane(root);
        getRootPane().setDefaultButton(add);
        pack();
        setResizable(false);
        setLocationRelativeTo(owner);
    }

    private void submit(Adder adder) {
        String error = adder.add(idField.getText().trim(), nameField.getText().trim());
        if (error == null) dispose();
        else message.setText(error);
    }

    private void search(VRChatApiClient api, Executor worker, Predicate<Exception> authFailure, String query) {
        if (query.isEmpty()) return;
        results.clear();
        found.clear();
        results.addElement("searching...");
        worker.execute(() -> {
            try {
                JsonArray users = api.searchUsers(query);
                SwingUtilities.invokeLater(() -> {
                    results.clear();
                    for (int i = 0; i < users.size(); i++) {
                        JsonObject u = users.get(i).getAsJsonObject();
                        String id   = Json.str(u, "id");
                        String name = Json.str(u, "displayName");
                        if (id == null || name == null) continue;
                        String entry = name + "   (" + Ui.statusText(Json.str(u, "state", "")).toLowerCase() + ")";
                        results.addElement(entry);
                        found.put(entry, new String[]{id, name});
                    }
                    if (results.isEmpty()) results.addElement("no results");
                });
            } catch (Exception ex) {
                if (authFailure.test(ex)) return;
                SwingUtilities.invokeLater(() -> {
                    results.clear();
                    results.addElement("search failed: " + ex.getMessage());
                });
            }
        });
    }
}
