package com.kargo.ui;

import com.kargo.model.City;
import com.kargo.model.Parcel;
import com.kargo.shipping.*;
import javax.swing.event.DocumentListener;
import javax.swing.event.DocumentEvent;
import com.kargo.storage.CargoStore;
import javax.swing.*;
import java.awt.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.function.Consumer;

final class V3EntryPanel extends JPanel {
    private final CargoStore store;private final Runnable changed;private final Consumer<String> status;
    private final JTextField barcode=new JTextField(),weight=new JTextField(),en=new JTextField(),height=new JTextField(),length=new JTextField();
    private final JComboBox<City> city=new JComboBox<>(City.values());
    private final JComboBox<ServiceType> service = new JComboBox<>(ServiceType.values());
    private final JLabel preview = UiTheme.label("Ölçüleri girin", 13, Font.BOLD, UiTheme.GREEN);
    private final JTextArea result=new JTextArea(2,15);
    V3EntryPanel(CargoStore store,Runnable changed,Consumer<String> status){
        super(new BorderLayout(0,8));this.store=store;this.changed=changed;this.status=status;
        setBackground(UiTheme.WHITE);setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UiTheme.LINE),BorderFactory.createEmptyBorder(11,11,11,11)));
        add(UiTheme.title("Koli kabul"),BorderLayout.NORTH);
        city.setRenderer(new DefaultListCellRenderer(){@Override public Component getListCellRendererComponent(JList<?> l,Object v,int i,boolean s,boolean f){return super.getListCellRendererComponent(l,v instanceof City c?c.getDisplayName():v,i,s,f);}});
        barcode.putClientProperty("JTextField.placeholderText","BRK-...");
        JPanel form=new JPanel();form.setLayout(new BoxLayout(form,BoxLayout.Y_AXIS));form.setOpaque(false);
        field(form,"Barkod",barcode);field(form,"Varış şehri",city);field(form,"Hizmet",service);field(form,"Ağırlık (kg)",weight);
        JPanel dims=new JPanel(new GridLayout(1,3,4,0));dims.setOpaque(false);dims.add(V3Ui.field("En (cm)",en));dims.add(V3Ui.field("Yük. (cm)",height));dims.add(V3Ui.field("Boy (cm)",length));dims.setMaximumSize(new Dimension(Integer.MAX_VALUE,54));form.add(dims);form.add(Box.createVerticalStrut(9));
        JPanel quote = new JPanel(new BorderLayout());
        quote.setOpaque(false);
        quote.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        quote.add(preview);
        form.add(quote);
        form.add(Box.createVerticalStrut(7));
        DocumentListener changes = new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { updateQuote(); }
            public void removeUpdate(DocumentEvent e) { updateQuote(); }
            public void changedUpdate(DocumentEvent e) { updateQuote(); }
        };
        for (var input : new JTextField[]{weight, en, height, length}) input.getDocument().addDocumentListener(changes);
        service.addActionListener(e -> updateQuote());
        service.setToolTipText("50 TL + 10 TL/kg • Ekspres ×1,5 • Kırılabilir +75 TL • 30 kg üzeri +100 TL");
        JButton add=UiTheme.primary("Giriş kuyruğuna al");add.addActionListener(e->V3Ui.run(this,this::submit));button(form,add);
        JButton sample=new JButton("Örnek doldur");sample.addActionListener(e->sample());button(form,sample);
        JButton batch=new JButton("Toplu örnek oluştur");batch.addActionListener(e->V3Ui.run(this,this::batch));button(form,batch);
        JButton csv=new JButton("CSV içe al");csv.addActionListener(e->V3Ui.run(this,this::importCsv));button(form,csv);
        form.add(Box.createVerticalStrut(8));
        barcode.addActionListener(e->V3Ui.run(this,this::submit));
        result.setEditable(false);result.setWrapStyleWord(true);result.setLineWrap(true);result.setBackground(UiTheme.BG);
        result.setText("Koli girişi bekleniyor.");
        add(form,BorderLayout.CENTER);add(new JScrollPane(result),BorderLayout.SOUTH);
    }
    private void field(JPanel p,String text,JComponent c){JPanel f=V3Ui.field(text,c);f.setMaximumSize(new Dimension(Integer.MAX_VALUE,52));p.add(f);p.add(Box.createVerticalStrut(7));}
    private void button(JPanel p,JButton b){b.setAlignmentX(Component.CENTER_ALIGNMENT);b.setMaximumSize(new Dimension(Integer.MAX_VALUE,34));p.add(b);p.add(Box.createVerticalStrut(5));}
    private static double num(String s){try{return Double.parseDouble(s.strip().replace(',','.'));}catch(Exception e){return Double.NaN;}}
    private String random(){return "BRK-"+UUID.randomUUID().toString().substring(0,8).toUpperCase(Locale.ROOT);}
    private void sample(){barcode.setText(random());weight.setText("5.5");en.setText("20");height.setText("15");length.setText("30");}
    private void updateQuote() {
        try {
            var sample = new Parcel(1,"Örnek",(City)city.getSelectedItem(),num(weight.getText()),
                    num(en.getText()),num(height.getText()),num(length.getText()));
            var item = ShippingParcel.of(sample, (ServiceType)service.getSelectedItem());
            preview.setText(V3Ui.money(item.calculatePrice())+"  /  "+V3Ui.dec(item.volumeM3())+" m³"
                    +(sample.isHeavy()?"  •  Ağır":""));
        } catch (com.kargo.exception.InvalidParcelException ex) { preview.setText("Ağırlık ve ölçüler gerekli"); }
    }
    private void submit(){
        City c=(City)city.getSelectedItem();
        CargoStore.Submission a=store.submit(barcode.getText(),c==null?"":c.getDisplayName(),num(weight.getText()),num(en.getText()),num(height.getText()),num(length.getText()),(ServiceType)service.getSelectedItem());
        result.setText(a.message());result.setForeground(a.accepted()?UiTheme.GREEN:UiTheme.RED);status.accept(a.message());changed.run();
        if(a.accepted()){barcode.setText("");barcode.requestFocusInWindow();}
    }
    private void batch(){
        JSpinner count=new JSpinner(new SpinnerNumberModel(10,1,100,1));
        if(JOptionPane.showConfirmDialog(this,count,"Kaç adet örnek koli?",JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION)return;
        int accepted=0,failed=0;
        Random r=new Random();
        try{for(int i=0;i<(Integer)count.getValue();i++){City c=City.values()[i%City.values().length];if(store.submit(random(),c.getDisplayName(),1+r.nextInt(35),20,15,30,(ServiceType)service.getSelectedItem()).accepted())accepted++;else failed++;}}
        finally{changed.run();}
        result.setText(accepted+" koli girişe alındı, "+failed+" ret.");status.accept(result.getText());
    }
    private void importCsv(){
        JFileChooser f=new JFileChooser();
        if(f.showOpenDialog(this)!=JFileChooser.APPROVE_OPTION)return;
        int good=0,bad=0;
        try{
            if(Files.size(f.getSelectedFile().toPath())>1024*1024)throw new IllegalArgumentException("CSV en fazla 1 MB olmalı.");
            var lines=Files.readAllLines(f.getSelectedFile().toPath(),StandardCharsets.UTF_8);
            if(lines.size()>1001)throw new IllegalArgumentException("Tek aktarım en fazla 1000 satır.");
            if(lines.isEmpty())throw new IllegalArgumentException("CSV boş.");
            String header=lines.get(0).replace("\uFEFF","").strip();
            char sep=header.indexOf(';')>=0?';':',';
            var h=V3Ui.parseLine(header,sep);
            if((h.size()!=6&&h.size()!=7)||(h.size()==7&&!h.get(6).strip().equalsIgnoreCase("service"))||!h.get(0).strip().equalsIgnoreCase("barcode")||!h.get(1).strip().equalsIgnoreCase("city")
                    ||!h.get(2).strip().equalsIgnoreCase("weight")||!h.get(3).strip().equalsIgnoreCase("width")
                    ||!h.get(4).strip().equalsIgnoreCase("height")||!h.get(5).strip().equalsIgnoreCase("length"))
                throw new IllegalArgumentException("Başlık: barcode;city;weight;width;height;length[;service]");
            for(int i=1;i<lines.size();i++){if(lines.get(i).isBlank())continue;java.util.List<String> row;try{row=V3Ui.parseLine(lines.get(i),sep);}catch(IllegalArgumentException e){bad++;continue;}if(row.size()!=h.size()){bad++;continue;}
                ServiceType type;
                try {type=row.size()==6 ? ServiceType.STANDARD : ServiceType.parse(row.get(6));}
                catch(IllegalArgumentException e){bad++;continue;}
                var a=store.submit(row.get(0),row.get(1),num(row.get(2)),num(row.get(3)),num(row.get(4)),num(row.get(5)),type);if(a.accepted())good++;else bad++;}
            result.setText(good+" giriş, "+bad+" ret/biçim hatası.");status.accept(result.getText());
        }catch(java.io.IOException e){throw new IllegalArgumentException("CSV okunamadı: "+e.getMessage());}
        finally{changed.run();}
    }
}
