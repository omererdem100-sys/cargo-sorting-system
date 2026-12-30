package com.kargo.ui;

import com.kargo.storage.CargoStore;
import com.kargo.storage.CargoStore.TrackingRow;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

final class V3TrackPanel extends JPanel {
    private final CargoStore store;
    private final JTextField barcode = new JTextField(18);
    private final JLabel count = UiTheme.title("Kargolar");
    private final JLabel state = UiTheme.title("İşlem geçmişi");
    private final JTextArea details = new JTextArea(2, 10);
    private final JTable parcels = table("Barkod", "Şehir", "Durum", "Plaka");
    private final JTable history = table("Tarih / saat", "Aşama", "Açıklama");
    private final JButton label = new JButton("Barkod etiketini PNG kaydet");
    private List<TrackingRow> all = List.of();
    private CargoStore.Tracking current;
    private boolean updating;

    V3TrackPanel(CargoStore store) {
        super(new BorderLayout(0, 10));
        this.store = store;
        setBackground(UiTheme.BG);
        setBorder(BorderFactory.createEmptyBorder(9, 0, 0, 0));
        var form = UiTheme.surface(new BorderLayout(8, 0));
        var search = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        search.setOpaque(false);
        var prompt = new JLabel("Barkod ara (isteğe bağlı)");
        prompt.setLabelFor(barcode);
        search.add(prompt);
        search.add(barcode);
        var reset = UiTheme.primary("Tümünü göster");
        reset.addActionListener(e -> {
            barcode.setText("");
            V3Ui.run(this, this::refresh);
            barcode.requestFocusInWindow();
        });
        search.add(reset);
        form.add(search, BorderLayout.CENTER);
        label.setEnabled(false);
        label.addActionListener(e -> { if (current != null) BarcodeLabel.save(this, current); });
        var actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        actions.setOpaque(false);
        actions.add(label);
        form.add(actions, BorderLayout.EAST);
        add(form, BorderLayout.NORTH);

        var body = new JPanel(new GridLayout(1, 2, 10, 0));
        body.setOpaque(false);
        var left = section();
        left.add(count, BorderLayout.NORTH);
        widths(parcels, 126, 98, 175, 106);
        left.add(V3Ui.scroll(parcels), BorderLayout.CENTER);
        body.add(left);

        var right = section();
        var top = new JPanel(new BorderLayout(0, 5));
        top.setOpaque(false);
        top.add(state, BorderLayout.NORTH);
        details.setEditable(false);
        details.setLineWrap(true);
        details.setWrapStyleWord(true);
        details.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        details.setForeground(UiTheme.MUTED);
        details.setOpaque(false);
        top.add(details, BorderLayout.CENTER);
        right.add(top, BorderLayout.NORTH);
        widths(history, 130, 113, 250);
        right.add(V3Ui.scroll(history), BorderLayout.CENTER);
        body.add(right);
        add(body, BorderLayout.CENTER);

        parcels.getSelectionModel().addListSelectionListener(e -> {
            if (!updating && !e.getValueIsAdjusting()) V3Ui.run(this, this::showSelection);
        });
        barcode.getDocument().addDocumentListener(new DocumentListener() {
            private void changed() { V3Ui.run(V3TrackPanel.this, () -> filter(true)); }
            public void insertUpdate(DocumentEvent e) { changed(); }
            public void removeUpdate(DocumentEvent e) { changed(); }
            public void changedUpdate(DocumentEvent e) { changed(); }
        });
        barcode.addActionListener(e -> V3Ui.run(this, () -> filter(true)));
        refresh();
    }

    private static JTable table(String... columns) {
        JTable t = V3Ui.table(columns);
        t.setDefaultRenderer(Object.class, new javax.swing.table.DefaultTableCellRenderer() {
            @Override public Component getTableCellRendererComponent(JTable t, Object v,
                    boolean selected, boolean focus, int row, int col) {
                super.getTableCellRendererComponent(t, v, selected, focus, row, col);
                setToolTipText(Objects.toString(v, ""));
                return this;
            }
        });
        return t;
    }

    private static JPanel section() {
        var box = UiTheme.surface(new BorderLayout(0, 8));
        box.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UiTheme.LINE),
                BorderFactory.createEmptyBorder(10, 10, 10, 10)));
        return box;
    }

    private static void widths(JTable table, int... sizes) {
        for (int i = 0; i < sizes.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(sizes[i]);
    }

    void refresh() {
        var rows = store.trackingRows();
        if (!rows.equals(all)) {
            all = rows;
            filter(false);
        } else showSelection();
    }

    private void filter(boolean typed) {
        String input = barcode.getText().strip();
        String previous = current == null ? "" : current.barcode();
        int selected = -1, exact = -1;
        var model = (DefaultTableModel) parcels.getModel();
        updating = true;
        try {
            model.setRowCount(0);
            for (var row : all) {
                String code = row.barcode();
                if (!input.isEmpty() && !containsIgnoreCase(code, input)) continue;
                if (code.equals(previous)) selected = model.getRowCount();
                if (code.equals(input)) exact = model.getRowCount();
                model.addRow(new Object[]{code, row.city(), row.status(), row.plate()});
            }
            int n = model.getRowCount();
            count.setText(input.isEmpty() ? "Tüm kargolar (" + n + ")" : "Arama sonuçları (" + n + " / " + all.size() + ")");
            if (n > 0) {
                if (exact >= 0 && (typed || selected < 0)) selected = exact;
                if (selected < 0) selected = 0;
                parcels.setRowSelectionInterval(selected, selected);
                if (typed) parcels.scrollRectToVisible(parcels.getCellRect(selected, 0, true));
            }
        } finally { updating = false; }
        showSelection();
    }

    private static boolean containsIgnoreCase(String code, String input) {
        for (int i = 0; i <= code.length() - input.length(); i++)
            if (code.regionMatches(true, i, input, 0, input.length())) return true;
        return false;
    }

    private void showSelection() {
        int index = parcels.getSelectedRow();
        if (index < 0) {
            current = null;
            label.setEnabled(false);
            boolean empty = all.isEmpty();
            state.setText(empty ? "Henüz kargo yok" : parcels.getRowCount() == 0 ? "Sonuç bulunamadı" : "Kargo seçin");
            details.setText(empty ? "Kabul edilen kargolar burada listelenecek."
                    : parcels.getRowCount() == 0 ? "Aramayı temizleyerek tüm kargoları görebilirsiniz." : "");
            V3Ui.rows(history, List.of());
            return;
        }
        String code = parcels.getValueAt(index, 0).toString();
        label.setEnabled(false);
        var trace = store.track(code);
        label.setEnabled(!trace.status().equals("Bulunamadı"));
        if (trace.equals(current)) return;
        current = trace;
        state.setText(code + "  ·  " + trace.status());
        state.setToolTipText(state.getText());
        details.setText((trace.city() + "  " + trace.detail()).strip());
        details.setCaretPosition(0);
        List<Object[]> events = new ArrayList<>();
        for (var e : trace.events())
            events.add(new Object[]{V3Ui.time(e.time().toEpochMilli()), e.type(), e.description()});
        V3Ui.rows(history, events);
        if (!events.isEmpty()) history.scrollRectToVisible(history.getCellRect(events.size()-1, 0, true));
    }
}
