package com.kargo.ui;

import com.kargo.shipping.ShippingParcel;
import com.kargo.storage.CargoStore;
import com.kargo.storage.CargoStore.Row;
import com.kargo.storage.CargoStore;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class ChargesPanel extends JPanel {
    private final JTextField search=new JTextField(16);
    private final JComboBox<String> state=new JComboBox<>(new String[]{"Tümü","Kapıda","Araçta","Sevk edildi","Eski çıkış"});
    private final JTable rows=V3Ui.table("Barkod","Şehir","Hizmet","kg","m³","Tutar","Durum","Plaka");
    private final JLabel types=UiTheme.label(" ",13,Font.BOLD,UiTheme.GREEN);
    private final JLabel summary=UiTheme.title(" ");
    private final List<Row> entries;
    private List<Row> visible;

    ChargesPanel(CargoStore store) {
        super(new BorderLayout(0,12));
        setBorder(BorderFactory.createEmptyBorder(14,12,12,12));
        setBackground(UiTheme.WHITE);
        entries=store.ledger(null);
        JPanel tools=new JPanel(new FlowLayout(FlowLayout.LEFT,8,0));
        tools.setOpaque(false);
        tools.add(new JLabel("Barkod veya plaka"));
        tools.add(search);
        tools.add(state);
        JButton download=UiTheme.primary("CSV kaydet");
        download.addActionListener(e->V3Ui.export(this,"gonderiler.csv",csv(visible)));
        tools.add(download);
        JPanel top=new JPanel(new BorderLayout(0,12));
        top.setOpaque(false);
        top.add(tools,BorderLayout.NORTH);
        top.add(summary);
        top.add(types,BorderLayout.SOUTH);
        add(top,BorderLayout.NORTH);
        int[] widths={135,85,147,55,88,105,95,110};
        for(int i=0;i<widths.length;i++)rows.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        add(V3Ui.scroll(rows));
        add(UiTheme.label("Ayrıştırılan gönderiler • Sevk tutarı kabul tutarının içindedir. Ücreti olmayan eski kayıtlar tutara eklenmez.",
                12,Font.PLAIN,UiTheme.MUTED),BorderLayout.SOUTH);
        search.getDocument().addDocumentListener(new DocumentListener(){
            public void changedUpdate(DocumentEvent e){refresh();}
            public void insertUpdate(DocumentEvent e){refresh();}
            public void removeUpdate(DocumentEvent e){refresh();}
        });
        state.addActionListener(e->refresh());
        refresh();
    }

    private void refresh() {
        String q=search.getText().strip().toUpperCase(Locale.ROOT);
        visible=entries.stream().filter(x->state.getSelectedIndex()==0 || x.status().equals(state.getSelectedItem()))
                .filter(x->x.parcel().getBarcode().toUpperCase(Locale.ROOT).contains(q)
                        || x.plate().toUpperCase(Locale.ROOT).replace(" ","").contains(q.replace(" ",""))).toList();
        var data=new ArrayList<Object[]>();
        for(var x:visible){
            var p=x.parcel();
            data.add(new Object[]{p.getBarcode(),p.getCity().getDisplayName(),x.charge().service(),
                p.getWeightKg(),V3Ui.dec(ShippingParcel.volumeOf(p)),V3Ui.money(x.charge().price()),x.status(),x.plate()});
        }
        V3Ui.rows(rows,data);
        List<String> breakdown=new ArrayList<>();
        for (var type:com.kargo.shipping.ServiceType.values()) {
            var group=visible.stream().filter(x -> x.charge().service().startsWith(type.toString())).toList();
            breakdown.add(type+"   "+group.size()+" koli   /   "+V3Ui.money(CargoStore.total(group,false)));
        }
        types.setText(String.join("        •        ",breakdown));
        summary.setText(visible.size()+" koli     •     Kabul tutarı   "+V3Ui.money(CargoStore.total(visible,false))
                +"     •     Sevk tutarı   "+V3Ui.money(CargoStore.total(visible,true))
                +"     •     Ücreti bilinmeyen   "+visible.stream().filter(x->x.charge().price()==null).count());
    }

    static List<String[]> csv(List<Row> rows) {
        List<String[]> out=new ArrayList<>();
        out.add(new String[]{"Barkod","Plaka","Hedef","Durum","Hizmet","kg","m³","Tutar (TL)","Sefer"});
        for (var row:rows){
            var p=row.parcel();
            var price=row.charge().price();
            out.add(new String[]{p.getBarcode(),row.plate(),p.getCity().getDisplayName(),row.status(),
                    row.charge().service(),Double.toString(p.getWeightKg()).replace('.',','),
                    V3Ui.dec(ShippingParcel.volumeOf(p)),price==null?"":price.toPlainString().replace('.',','),
                    row.trip()==0?"":Long.toString(row.trip())});
        }
        return out;
    }
}
