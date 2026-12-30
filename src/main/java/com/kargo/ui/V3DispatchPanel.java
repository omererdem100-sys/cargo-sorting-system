package com.kargo.ui;

import com.kargo.model.*;
import com.kargo.storage.*;
import com.kargo.shipping.*;
import java.math.BigDecimal;
import javax.swing.*;
import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.function.Consumer;

final class V3DispatchPanel extends JPanel {
    private final CargoStore store;private final Runnable changed;private final Consumer<String> status;
    private final JTable gates=V3Ui.table("Kapı","Şehir","Doluluk","FIFO başı");
    private final VehicleLoadView loadView=new VehicleLoadView();
    private List<Vehicle> currentVehicles=List.of();
    private boolean updating;
    private final JTable vehicles=V3Ui.table("ID","Plaka","Hedef","Koli","kg","m³","Durum","Oluşturma");
    private final JTextField weightLimit = new JTextField("1000", 6);
    private final JTextField volumeLimit = new JTextField("12", 5);
    private final JLabel info = UiTheme.label("Araç seçin.", 13, Font.BOLD, UiTheme.MUTED);
    private final JButton oldLimits = new JButton("Eski araca sınır tanımla");
    private final Map<City,Parcel> first = new EnumMap<>(City.class);
    V3DispatchPanel(CargoStore store,Runnable changed,Consumer<String> status){
        super(new BorderLayout(0,10));this.store=store;this.changed=changed;this.status=status;
        setBackground(UiTheme.BG);setBorder(BorderFactory.createEmptyBorder(8,0,0,0));
        setPreferredSize(new Dimension(1010, 533));
        int[] widths = {40,104,84,78,113,125,95,133};
        for(int i=0;i<widths.length;i++) vehicles.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        JPanel north=UiTheme.surface(new BorderLayout(0,6));north.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UiTheme.LINE),BorderFactory.createEmptyBorder(9,10,9,10)));
        north.add(UiTheme.title("Çıkış kapıları"),BorderLayout.NORTH);north.add(V3Ui.scroll(gates),BorderLayout.CENTER);north.setPreferredSize(new Dimension(0,226));
        add(north,BorderLayout.NORTH);
        JPanel body=UiTheme.surface(new BorderLayout(0,8));body.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UiTheme.LINE),BorderFactory.createEmptyBorder(10,10,10,10)));
        JTextField plate=new JTextField(10);JComboBox<String> city=new JComboBox<>(Arrays.stream(City.values()).map(City::getDisplayName).toArray(String[]::new));JSpinner cap=new JSpinner(new SpinnerNumberModel(10,1,500,1));
        JPanel form=new JPanel(new FlowLayout(FlowLayout.LEFT,7,3));form.setOpaque(false);
        JButton create=UiTheme.primary("Araç aç");create.addActionListener(e->V3Ui.run(this,()->{long id=store.addVehicle(plate.getText(),City.values()[city.getSelectedIndex()],new Capacity((Integer)cap.getValue(),limit(weightLimit),limit(volumeLimit)));plate.setText("");status.accept("Yeni araç açıldı.");changed.run();selectTrip(id);}));
        form.add(new JLabel("Plaka"));form.add(plate);form.add(new JLabel("Varış"));form.add(city);form.add(new JLabel("Adet"));form.add(cap);
        form.add(new JLabel("kg"));form.add(weightLimit);form.add(new JLabel("m³"));form.add(volumeLimit);form.add(create);
        oldLimits.setVisible(false);
        oldLimits.addActionListener(e->V3Ui.run(this,()->{
            long id=V3Ui.selectedId(vehicles);
            store.setLegacyLimits(id,limit(weightLimit),limit(volumeLimit));
            changed.run();status.accept("Mevcut sefere kapasite tanımlandı.");
        }));
        form.add(oldLimits);
        JPanel top=new JPanel(new BorderLayout());top.setOpaque(false);top.add(UiTheme.title("Sevkiyat araçları"),BorderLayout.NORTH);top.add(form,BorderLayout.CENTER);
        body.add(top,BorderLayout.NORTH);
        JPanel middle=new JPanel(new BorderLayout(8,0));middle.setOpaque(false);middle.add(V3Ui.scroll(vehicles),BorderLayout.CENTER);middle.add(loadView,BorderLayout.EAST);body.add(middle,BorderLayout.CENTER);
        gates.getColumnModel().getColumn(2).setCellRenderer(new CapacityRenderer());
        vehicles.getColumnModel().getColumn(3).setCellRenderer(new CapacityRenderer());
        vehicles.getSelectionModel().addListSelectionListener(e->{if(!e.getValueIsAdjusting()&&!updating)reflectSelection();});
        JPanel actions=new JPanel(new FlowLayout(FlowLayout.LEFT,7,0));actions.setOpaque(false);
        JButton load=UiTheme.primary("FIFO yükle (1)");load.addActionListener(e->V3Ui.run(this,()->{String b=store.loadNext(V3Ui.selectedId(vehicles));status.accept(b+" araca yüklendi.");changed.run();}));
        JButton fill=new JButton("Aracı doldur");fill.addActionListener(e->V3Ui.run(this,()->{
            long id=V3Ui.selectedId(vehicles);int count=0;
            try{
                Vehicle v=store.vehicles().stream().filter(x->x.id()==id).findFirst().orElseThrow();
                if(v.dispatchedAt()!=null)throw new IllegalArgumentException("Araç sevk edilmiş.");
                int gate=(int)store.archive().load().parcels().stream().filter(x->x.deliveredAt()==null&&x.parcel().getCity()==v.city()).count();
                int n=Math.min(gate,v.capacity()-v.loaded());if(n==0)throw new IllegalArgumentException("Kuyruk boş veya araç dolu.");
                for(int i=0;i<n;i++){store.loadNext(id);count++;}
            }finally{status.accept(count+" koli yüklendi.");changed.run();}
        }));
        JButton auto = new JButton("Otomatik yükle");
        auto.setToolTipText("Seçili aracın şehrindeki ilk koli için uygun aracı bul ve yükle.");
        auto.addActionListener(e->V3Ui.run(this,()->{
            long id = V3Ui.selectedId(vehicles);
            Vehicle source = currentVehicles.stream().filter(v -> v.id()==id).findFirst().orElseThrow();
            var pick = store.autoLoad(source.city());
            changed.run(); selectTrip(pick.trip());
            status.accept(pick.barcode()+" otomatik olarak "+pick.plate()+" aracına yüklendi.");
        }));
        JButton send=new JButton("Sevk et");send.addActionListener(e->V3Ui.run(this,()->{
            long id=V3Ui.selectedId(vehicles);
            Vehicle v=store.vehicles().stream().filter(x->x.id()==id).findFirst().orElseThrow();
            if(v.loaded()==0||v.dispatchedAt()!=null)throw new IllegalArgumentException("Araç boş veya zaten sevk edilmiş.");
            if(JOptionPane.showConfirmDialog(this,v.plate()+" · "+v.loaded()+"/"+v.capacity()+" koli\nAraç sevk edilsin mi?","Sevkiyat",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return;
            store.dispatch(id);status.accept(v.plate()+" sevk edildi.");changed.run();
        }));
        JButton manifest=new JButton("Manifest CSV");manifest.addActionListener(e->V3Ui.run(this,()->{
            long id=V3Ui.selectedId(vehicles);var v=store.vehicles().stream().filter(x->x.id()==id).findFirst().orElseThrow();
            List<String[]> rows=ChargesPanel.csv(store.ledger(id));
            V3Ui.export(this,"manifest-"+id+".csv",rows);
        }));
        actions.add(load);actions.add(fill);actions.add(auto);actions.add(send);actions.add(manifest);
        JPanel below=new JPanel(new BorderLayout(0,6));below.setOpaque(false);
        below.add(info,BorderLayout.NORTH);below.add(actions);body.add(below,BorderLayout.SOUTH);add(body,BorderLayout.CENTER);
    }
    void refresh(OperationStore.Snapshot snapshot,List<Vehicle> vs){
        first.clear();
        List<Object[]> gs=new ArrayList<>();for(City city:City.values()){
            var q=snapshot.parcels().stream().filter(p->p.deliveredAt()==null&&p.parcel().getCity()==city).toList();
            if(!q.isEmpty())first.put(city,q.get(0).parcel());
            gs.add(new Object[]{city.getGateId(),city.getDisplayName(),q.size()+" / 10",q.isEmpty()?"—":q.get(0).parcel().getBarcode()});
        }
        V3Ui.rows(gates,gs);
        List<Object[]> vrows=new ArrayList<>();for(var v:vs)vrows.add(new Object[]{v.id(),v.plate(),v.city().getDisplayName(),v.loaded()+" / "+v.capacity(),
                V3Ui.dec(v.kg())+" / "+(v.limits()==null?"—":V3Ui.dec(v.limits().kg())),
                V3Ui.dec(v.m3())+" / "+(v.limits()==null?"—":V3Ui.dec(v.limits().m3())),v.dispatchedAt()!=null?"Sevk edildi":v.loaded()>=v.capacity()?"Sevke hazır":"Yükleniyor",V3Ui.time(v.createdAt())});
        updating=true;try{currentVehicles=vs;V3Ui.rows(vehicles,vrows);
            if(vehicles.getSelectedRow()<0 && !vs.isEmpty())vehicles.setRowSelectionInterval(0,0);}finally{updating=false;}reflectSelection();
    }
    private static BigDecimal limit(JTextField field) {
        String raw=field.getText().trim().replace(',','.');
        if (!raw.matches("[0-9]{1,10}([.][0-9]{1,12})?"))
            throw new IllegalArgumentException("kg ve m³ sınırları için pozitif sayı girin.");
        return new BigDecimal(raw);
    }
    private void selectTrip(long id) {
        for (int row=0;row<vehicles.getRowCount();row++) {
            if (((Number)vehicles.getValueAt(row,0)).longValue()==id) {
                vehicles.setRowSelectionInterval(row,row);
                vehicles.scrollRectToVisible(vehicles.getCellRect(row,0,true));
                break;
            }
        }
    }
    private void reflectSelection() {
        int row=vehicles.getSelectedRow();
        var v=row<0?null:currentVehicles.get(row);
        loadView.reflect(v);
        oldLimits.setVisible(v!=null && v.limits()==null && v.dispatchedAt()==null);
        info.setForeground(UiTheme.MUTED);
        if (v==null) {info.setText("Yükleme için araç açın.");return;}
        Parcel head=first.get(v.city());
        if (head==null) {info.setText(v.city().getDisplayName()+" kuyruğu boş.");return;}
        var issue=v.problem(head);
        var best=VehicleSelector.BEST_FIT.select(currentVehicles,head);
        info.setText("FIFO   "+head.getBarcode()+"   •   "+V3Ui.dec(BigDecimal.valueOf(head.getWeightKg()))+" kg   •   "+
                V3Ui.dec(ShippingParcel.volumeOf(head))+" m³      "+issue.orElse("Bu araca sığıyor.")+
                "      Öneri: "+best.map(Vehicle::plate).orElse("Uygun araç yok"));
        info.setForeground(issue.isPresent()?UiTheme.AMBER:UiTheme.GREEN);
    }
    private static final class CapacityRenderer extends JProgressBar implements javax.swing.table.TableCellRenderer{
        CapacityRenderer(){setStringPainted(true);setBorderPainted(false);}
        public Component getTableCellRendererComponent(JTable table,Object value,boolean selected,boolean focus,int row,int col){
            String s=String.valueOf(value);String[] tokens=s.split("/");
            int n=Integer.parseInt(tokens[0].strip()),max=Integer.parseInt(tokens[1].strip());
            setMaximum(max);setValue(n);setString(s);setForeground(UiTheme.loadColor(n,max));setBackground(UiTheme.LINE);return this;
        }
    }
}
