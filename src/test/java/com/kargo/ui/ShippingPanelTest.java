package com.kargo.ui;

import com.kargo.model.City;
import com.kargo.service.*;
import com.kargo.storage.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import javax.swing.*;
import java.awt.*;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ShippingPanelTest {
    @TempDir Path dir;
    private static void visit(Component c,List<Component> list){
        list.add(c);
        if(c instanceof Container p)for(var child:p.getComponents())visit(child,list);
    }
    private static JButton button(List<Component> list,String name){
        return list.stream().filter(c->c instanceof JButton b && name.equals(b.getText()))
                .map(JButton.class::cast).findFirst().orElseThrow();
    }
    @Test void csvManifestAndQuotedColumns(){
        try(var db=new JsonArchiveStore(dir.resolve("test"))){
            var store=new JsonCargoStore(db);
            long id=GroupDemo.seed(store);
            var sim=new SimulationEngine(store,10);sim.start();
            for(int i=0;i<50;i++)sim.tick(200);
            store.loadNext(id);
            var csv=ChargesPanel.csv(store.ledger(id));
            assertEquals(2,csv.size());
            assertEquals("170,00",csv.get(1)[7]);
            assertEquals("A-101",csv.get(1)[0]);
            assertEquals(List.of("A;1","B"),V3Ui.parseLine("\"A;1\";B",';'));
            assertTrue(V3Ui.escape("=1").contains("'="));
        }
    }
    @Test void manualThenAutomaticInSwing() throws Exception {
        try(var db=new JsonArchiveStore(dir.resolve("test"))){
            var store=new JsonCargoStore(db);
            GroupDemo.seed(store);
            var sim=new SimulationEngine(store,10);
            sim.start();for(int i=0;i<55;i++)sim.tick(200);
            SwingUtilities.invokeAndWait(()->{
                var ui=new V3Console(store,new V3Login.Session("test",true),1,()->{});
                try {
                    var parts=new ArrayList<Component>();visit(ui,parts);
                    button(parts,"FIFO yükle (1)").doClick(0);
                    button(parts,"Otomatik yükle").doClick(0);
                    assertTrue(store.track("A-101").detail().contains("06 KRG 01"));
                    assertTrue(store.track("A-102").detail().contains("06 KRG 02"));
                    assertEquals("Çıkış kapısında",store.track("A-103").status());
                } finally {ui.stop();}
            });
        }
    }
    @Test void priceFilterByPlateAndBarcode() throws Exception {
        try(var db=new JsonArchiveStore(dir.resolve("test"))){
            var store=new JsonCargoStore(db);
            GroupDemo.seed(store);
            var sim=new SimulationEngine(store,10);sim.start();
            for(int i=0;i<60;i++)sim.tick(200);
            store.autoLoad(City.ANKARA);
            SwingUtilities.invokeAndWait(()->{
                var parts=new ArrayList<Component>();visit(new ChargesPanel(store),parts);
                var table=parts.stream().filter(JTable.class::isInstance).map(JTable.class::cast).findFirst().orElseThrow();
                var search=parts.stream().filter(JTextField.class::isInstance).map(JTextField.class::cast).findFirst().orElseThrow();
                assertEquals(4,table.getRowCount());
                search.setText("06KRG01");assertEquals(1,table.getRowCount());
                assertEquals("A-101",table.getValueAt(0,0));
                search.setText("b-201");assertEquals("B-201",table.getValueAt(0,0));
            });
        }
    }
    @Test void code128AndUnicodeQrRender(){
        for(var barcode:List.of("A-101","İZMİR-34","Z".repeat(100))){
            var img=BarcodeLabel.create(new CargoStore.Tracking(barcode,"","İzmir","",List.of()));
            assertTrue(img.getWidth()>=680);
            assertEquals(360,img.getHeight());
        }
    }
    @Test void oldAndNewCsvServiceColumn() {
        assertEquals(6,V3Ui.parseLine("A;Ankara;10;20;30;15",';').size());
        assertEquals("EXPRESS",V3Ui.parseLine("A;Ankara;10;20;30;15;EXPRESS",';').get(6));
    }
}
