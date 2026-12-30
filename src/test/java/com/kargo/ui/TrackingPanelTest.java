package com.kargo.ui;

import com.kargo.model.City;
import com.kargo.service.GroupDemo;
import com.kargo.service.SimulationEngine;
import com.kargo.storage.CargoStore;
import com.kargo.storage.JsonArchiveStore;
import com.kargo.storage.JsonCargoStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import javax.swing.*;
import java.awt.Component;
import java.awt.Container;
import java.nio.file.Path;
import java.util.List;
import java.util.ArrayList;
import static org.junit.jupiter.api.Assertions.*;

class TrackingPanelTest {
    @TempDir Path dir;

    private static List<Component> components(Component c) {
        var all = new ArrayList<Component>();
        all.add(c);
        if (c instanceof Container parent)
            for (Component child : parent.getComponents()) all.addAll(components(child));
        return all;
    }

    private static JTable table(List<Component> parts, String first) {
        return parts.stream().filter(c -> c instanceof JTable t && t.getColumnName(0).equals(first))
                .map(JTable.class::cast).findFirst().orElseThrow();
    }

    private static JButton button(List<Component> parts, String text) {
        return parts.stream().filter(c -> c instanceof JButton b && text.equals(b.getText()))
                .map(JButton.class::cast).findFirst().orElseThrow();
    }

    @Test void trackingWithoutBarcodeAndOptionalSearch() throws Exception {
        try (var db = new JsonArchiveStore(dir.resolve("find"))) {
            var store = new JsonCargoStore(db);
            SwingUtilities.invokeAndWait(() -> {
                var ui = new V3TrackPanel(store);
                var parts = components(ui);
                var list = table(parts, "Barkod");
                var history = table(parts, "Tarih / saat");
                var label = button(parts, "Barkod etiketini PNG kaydet");
                var search = parts.stream().filter(JTextField.class::isInstance)
                        .map(JTextField.class::cast).findFirst().orElseThrow();
                assertEquals(0, list.getRowCount());
                assertFalse(label.isEnabled());
                GroupDemo.seed(store);
                ui.refresh();
                assertEquals(4, list.getRowCount());
                assertEquals("Giriş kuyruğu", list.getValueAt(0, 2));
                assertTrue(label.isEnabled());
                search.setText("a-10");
                assertEquals(3, list.getRowCount());
                search.setText("A-102");
                assertEquals(1, list.getRowCount());
                assertTrue(history.getValueAt(0, 2).toString().contains("225"));
                search.setText("absent");
                assertEquals(0, list.getRowCount());
                assertEquals(0, history.getRowCount());
                assertFalse(label.isEnabled());
                button(parts, "Tümünü göster").doClick(0);
                assertEquals("", search.getText());
                assertEquals(4, list.getRowCount());
                assertTrue(label.isEnabled());
                search.setText("   ");
                search.postActionEvent();
                assertEquals(4, list.getRowCount());
            });
        }
    }

    @Test void selectedParcelFollowsLoadAndDispatch() throws Exception {
        try (var db = new JsonArchiveStore(dir.resolve("live"))) {
            var store = new JsonCargoStore(db);
            long id = GroupDemo.seed(store);
            SwingUtilities.invokeAndWait(() -> {
                var ui = new V3TrackPanel(store);
                var parts = components(ui);
                var list = table(parts, "Barkod");
                var history = table(parts, "Tarih / saat");
                for (int i=0; i<list.getRowCount(); i++)
                    if ("A-102".equals(list.getValueAt(i, 0))) list.setRowSelectionInterval(i, i);
                var sim = new SimulationEngine(store, 10);
                sim.start();
                for (int i=0; i<70; i++) sim.tick(200);
                ui.refresh();
                assertEquals("Çıkış kapısında", list.getValueAt(list.getSelectedRow(), 2));
                store.loadNext(id);
                var pick = store.autoLoad(City.ANKARA);
                ui.refresh();
                assertEquals("Araca yüklendi", list.getValueAt(list.getSelectedRow(), 2));
                store.dispatch(pick.trip());
                ui.refresh();
                assertEquals(4, list.getRowCount());
                assertEquals("A-102", list.getValueAt(list.getSelectedRow(), 0));
                assertEquals("06 KRG 02", list.getValueAt(list.getSelectedRow(), 3));
                assertEquals("Sevk edildi", list.getValueAt(list.getSelectedRow(), 2));
                assertEquals("Sevk edildi", history.getValueAt(history.getRowCount()-1, 1));
            });
        }
    }

    @Test void oneRowPerCodeAfterRejectionAndRestart() {
        var path = dir.resolve("restart");
        try (var db = new JsonArchiveStore(path)) {
            var store = new JsonCargoStore(db);
            GroupDemo.seed(store);
            assertFalse(store.submit("A-101","Ankara",1,10,10,10).accepted());
            assertFalse(store.submit("R-01","Ankara",-1,10,10,10).accepted());
            assertFalse(store.submit("", "Ankara",1,10,10,10).accepted());
        }
        try (var db = new JsonArchiveStore(path)) {
            var store = new JsonCargoStore(db);
            var rows = store.trackingRows();
            assertEquals(5, rows.size());
            assertEquals(5L, rows.stream().map(CargoStore.TrackingRow::barcode).distinct().count());
            for (var row: rows) {
                assertEquals(store.track(row.barcode()).status(),row.status());
                assertFalse(row.barcode().isBlank());
            }
        }
    }
}
