package com.kargo.ui;

import com.kargo.model.City;
import com.kargo.model.Parcel;
import com.kargo.storage.OperationStore;
import com.kargo.storage.ArchiveStore;
import com.kargo.storage.StorageException;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;
import java.util.List;
import java.util.function.Predicate;

final class AdminDialog extends JDialog {
    private record Row(Instant date, Object[] cells) {}
    private final ArchiveStore store;
    private final JTable cargo = table("ID","Barkod","Varış","Ağırlık (kg)","En × Yük. × Boy (cm)","Kabul zamanı","Kapı çıkış zamanı","Durum");
    private final JTable refused = table("Ret zamanı","Barkod","Varış","Neden");
    private final JTable audit = table("İşlem zamanı","İşlem","Barkod","Açıklama");
    private final JTable geography = table("Varış merkezi","Kabul edilen","Kuyrukta","Kapıdan alınan");
    private final JTabbedPane tabs = new JTabbedPane();
    private final JTextField search = new JTextField(13);
    private final JTextField from = new JTextField(9);
    private final JTextField to = new JTextField(9);
    private final JComboBox<String> period = new JComboBox<>(new String[]{"Tüm zamanlar","Bugün","Son 7 gün","Bu ay","Özel aralık"});
    private final JLabel filtered = UiTheme.label("",12,Font.PLAIN,UiTheme.MUTED);
    private final JLabel accepted = valueLabel(), queued = valueLabel(), delivered = valueLabel(), rejected = valueLabel();
    private final DateTimeFormatter timeFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss");
    private final ZoneId zone = ZoneId.systemDefault();

    AdminDialog(Window owner, ArchiveStore store, String username) {
        super(owner,"Aktarma merkezi · Yönetim",ModalityType.APPLICATION_MODAL);
        this.store=store;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        JPanel root=new JPanel(new BorderLayout(0,10));
        root.setBackground(UiTheme.BG);
        root.add(header(username),BorderLayout.NORTH);

        JPanel body=new JPanel(new BorderLayout(0,10));
        body.setOpaque(false);
        body.setBorder(BorderFactory.createEmptyBorder(0,14,8,14));
        JPanel strip=UiTheme.surface(new GridLayout(1,4,0,0));
        strip.add(metric("Kabul kaydı",accepted,UiTheme.GREEN));
        strip.add(metric("Kuyrukta",queued,UiTheme.BLUE));
        strip.add(metric("Kapıdan alınan",delivered,UiTheme.INK));
        strip.add(metric("Ret kaydı",rejected,UiTheme.RED));
        JPanel top=new JPanel(new BorderLayout(0,8));
        top.setOpaque(false); top.add(strip,BorderLayout.NORTH); top.add(filters(),BorderLayout.SOUTH);
        body.add(top,BorderLayout.NORTH);

        tabs.addTab("Kargo arşivi",scroll(cargo));
        tabs.addTab("Ret kayıtları",scroll(refused));
        tabs.addTab("İşlem geçmişi",scroll(audit));
        tabs.addTab("Şehir istatistikleri",scroll(geography));
        body.add(tabs,BorderLayout.CENTER);
        JPanel footer=new JPanel(new BorderLayout(6,0));
        footer.setOpaque(false);
        JButton export=new JButton("Görünen tabloyu CSV aktar");
        export.addActionListener(e->exportCurrent());
        footer.add(filtered,BorderLayout.CENTER);
        footer.add(export,BorderLayout.EAST);
        body.add(footer,BorderLayout.SOUTH);
        root.add(body,BorderLayout.CENTER);
        setContentPane(root);
        Rectangle screen=GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setMinimumSize(new Dimension(Math.min(900,screen.width),Math.min(550,screen.height)));
        setSize(Math.min(1160,screen.width-30),Math.min(750,screen.height-30));
        setLocationRelativeTo(owner);
        refresh();
    }

    private JPanel header(String username) {
        JPanel header=new JPanel(new BorderLayout(8,0));
        header.setBackground(UiTheme.NAVY);
        header.setBorder(BorderFactory.createEmptyBorder(12,14,12,14));
        header.add(UiTheme.label("Yönetici paneli  ·  "+username,19,Font.BOLD,Color.WHITE),BorderLayout.WEST);
        JPanel actions=new JPanel(new FlowLayout(FlowLayout.RIGHT,7,0)); actions.setOpaque(false);
        JButton password=new JButton("Parola değiştir");
        password.addActionListener(e->{AdminAccess.changePassword(this,store,username);refresh();});
        JButton close=new JButton("Arşivi kapat");close.addActionListener(e->dispose());
        actions.add(password);actions.add(close);
        header.add(actions,BorderLayout.EAST);
        return header;
    }

    private JPanel filters() {
        JPanel p=UiTheme.surface(new GridLayout(2,1,0,0));
        JPanel line1=new JPanel(new FlowLayout(FlowLayout.LEFT,8,4));line1.setOpaque(false);
        JPanel line2=new JPanel(new FlowLayout(FlowLayout.LEFT,8,4));line2.setOpaque(false);
        search.putClientProperty("JTextField.placeholderText","Barkod, şehir, neden...");
        from.putClientProperty("JTextField.placeholderText","YYYY-AA-GG");
        to.putClientProperty("JTextField.placeholderText","YYYY-AA-GG");
        JButton apply=UiTheme.primary("Filtrele");
        JButton clear=new JButton("Sıfırla");
        apply.addActionListener(e->refresh());
        search.addActionListener(e->refresh());
        from.addActionListener(e->refresh()); to.addActionListener(e->refresh());
        period.addActionListener(e->{
            LocalDate today=LocalDate.now(zone);
            switch (period.getSelectedIndex()) {
                case 0 -> {from.setText("");to.setText("");}
                case 1 -> {from.setText(today.toString());to.setText(today.toString());}
                case 2 -> {from.setText(today.minusDays(6).toString());to.setText(today.toString());}
                case 3 -> {from.setText(today.withDayOfMonth(1).toString());to.setText(today.toString());}
                default -> {}
            }
            if(period.getSelectedIndex()!=4) refresh();
        });
        clear.addActionListener(e->{search.setText("");period.setSelectedIndex(0);from.setText("");to.setText("");refresh();});
        line1.add(new JLabel("Ara"));line1.add(search);line1.add(period);
        line2.add(new JLabel("Başlangıç"));line2.add(from);
        line2.add(new JLabel("Bitiş"));line2.add(to);
        line2.add(apply);line2.add(clear);
        p.add(line1);p.add(line2);
        return p;
    }

    private void refresh() {
        try {
            LocalDate start=parseDate(from.getText()),end=parseDate(to.getText());
            if(start!=null && end!=null && end.isBefore(start))
                throw new IllegalArgumentException("Bitiş tarihi başlangıç tarihinden önce olamaz.");
            String keyword=normalize(search.getText());
            Predicate<Row> filter=row->{
                LocalDate d=row.date().atZone(zone).toLocalDate();
                if(start!=null && d.isBefore(start) || end!=null && d.isAfter(end)) return false;
                return keyword.isEmpty() || normalize(Arrays.toString(row.cells())).contains(keyword);
            };

            OperationStore.Snapshot snapshot=store.load();
            List<Row> cargoRows=new ArrayList<>(),rejectRows=new ArrayList<>(),eventRows=new ArrayList<>();
            int[] total=new int[City.values().length], pending=total.clone(), done=total.clone();
            int pendingCount=0,deliveredCount=0;
            for(OperationStore.CargoRecord r:snapshot.parcels()) {
                Parcel p=r.parcel();
                Row row=new Row(r.acceptedAt(),new Object[]{p.getId(),p.getBarcode(),p.getCity().getDisplayName(),
                        p.getWeightKg(),String.format(Locale.ROOT,"%.1f × %.1f × %.1f",p.getWidthCm(),p.getHeightCm(),p.getLengthCm()),
                        format(r.acceptedAt()),format(r.deliveredAt()),r.deliveredAt()==null?"Kuyrukta":"Kapıdan alındı"});
                if(!filter.test(row)) continue;
                cargoRows.add(row);
                total[p.getCity().ordinal()]++;
                if(r.deliveredAt()==null) {pending[p.getCity().ordinal()]++;pendingCount++;}
                else {done[p.getCity().ordinal()]++;deliveredCount++;}
            }
            cargoRows.sort(Comparator.comparing(Row::date).reversed());
            for(OperationStore.RejectionRecord r:snapshot.rejections()) {
                Row row=new Row(r.time(),new Object[]{format(r.time()),r.rejected().barcode(),r.destination(),r.rejected().reason()});
                if(filter.test(row)) rejectRows.add(row);
            }
            rejectRows.sort(Comparator.comparing(Row::date).reversed());
            for(ArchiveStore.Event e:store.events()) {
                Row r=new Row(e.time(),new Object[]{format(e.time()),e.type(),e.barcode(),e.description()});
                if(filter.test(r)) eventRows.add(r);
            }
            fill(cargo,cargoRows);fill(refused,rejectRows);fill(audit,eventRows);
            DefaultTableModel cityModel=(DefaultTableModel)geography.getModel();
            cityModel.setRowCount(0);
            for(City city:City.values()) {
                int i=city.ordinal();cityModel.addRow(new Object[]{city.getDisplayName(),total[i],pending[i],done[i]});
            }
            accepted.setText(Integer.toString(cargoRows.size()));queued.setText(Integer.toString(pendingCount));
            delivered.setText(Integer.toString(deliveredCount));rejected.setText(Integer.toString(rejectRows.size()));
            filtered.setText(cargoRows.size()+" kargo • "+rejectRows.size()+" ret • "+eventRows.size()
                    +" işlem | Kargo tarih filtresi kabul zamanına göre");
        } catch(DateTimeParseException ex) {
            JOptionPane.showMessageDialog(this,"Tarih biçimi YYYY-AA-GG olmalı. Örn. 2026-12-19.",
                    "Geçersiz tarih",JOptionPane.WARNING_MESSAGE);
        } catch(IllegalArgumentException | StorageException ex) {
            JOptionPane.showMessageDialog(this,ex.getMessage(),"Filtre hatası",JOptionPane.WARNING_MESSAGE);
        }
    }

    private static LocalDate parseDate(String v){return v.isBlank()?null:LocalDate.parse(v.strip());}
    private static String normalize(String v) {
        return v.strip().replace('İ','i').replace('I','i').replace('ı','i').toLowerCase(Locale.ROOT);
    }
    private String format(Instant i){return i==null?"—":timeFormat.format(i.atZone(zone));}
    private static JLabel valueLabel(){return UiTheme.label("0",24,Font.BOLD,UiTheme.INK);}
    private JPanel metric(String name,JLabel value,Color color) {
        JPanel p=new JPanel(new GridLayout(2,1,0,1));p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(8,12,8,12));
        p.add(UiTheme.label(name,12,Font.PLAIN,UiTheme.MUTED));value.setForeground(color);p.add(value);
        return p;
    }
    private static JTable table(String... cols) {
        JTable t=new JTable(new DefaultTableModel(cols,0) {
            @Override public boolean isCellEditable(int row,int col){return false;}
            @Override public Class<?> getColumnClass(int col) {
                for(int row=0;row<getRowCount();row++) if(getValueAt(row,col)!=null)return getValueAt(row,col).getClass();
                return Object.class;
            }
        });
        t.setAutoCreateRowSorter(true);t.setRowHeight(29);
        t.setShowVerticalLines(false);t.setShowHorizontalLines(true);t.setGridColor(UiTheme.LINE);
        t.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
        t.setFillsViewportHeight(true);t.getTableHeader().setReorderingAllowed(false);
        if(cols.length==8) {
            int[] sizes={42,105,92,85,150,145,145,100};
            for(int i=0;i<sizes.length;i++)t.getColumnModel().getColumn(i).setPreferredWidth(sizes[i]);
        } else if(cols.length==4) {
            t.getColumnModel().getColumn(3).setPreferredWidth(300);
        }
        return t;
    }
    private static JScrollPane scroll(JTable table) {
        JScrollPane s=new JScrollPane(table);
        s.setColumnHeaderView(table.getTableHeader());
        return s;
    }
    private static void fill(JTable t,List<Row> rows) {
        DefaultTableModel m=(DefaultTableModel)t.getModel();m.setRowCount(0);
        for(Row row:rows)m.addRow(row.cells());
    }

    private void exportCurrent() {
        JTable selected=switch(tabs.getSelectedIndex()){case 1->refused;case 2->audit;case 3->geography;default->cargo;};
        JFileChooser chooser=new JFileChooser();
        chooser.setSelectedFile(new java.io.File("kargo-rapor-"+LocalDate.now(zone)+".csv"));
        if(chooser.showSaveDialog(this)!=JFileChooser.APPROVE_OPTION)return;
        Path path=chooser.getSelectedFile().toPath();
        if(!path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".csv"))
            path=path.resolveSibling(path.getFileName()+".csv");
        if(Files.exists(path) && JOptionPane.showConfirmDialog(this,"Dosyanın üzerine yazılsın mı?",
                "CSV",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return;
        StringBuilder csv=new StringBuilder("\uFEFF");
        for(int c=0;c<selected.getColumnCount();c++) {
            if(c>0)csv.append(';');csv.append(escape(selected.getColumnName(c)));
        }
        csv.append("\r\n");
        for(int r=0;r<selected.getRowCount();r++) {
            for(int c=0;c<selected.getColumnCount();c++) {
                if(c>0)csv.append(';');csv.append(escape(String.valueOf(selected.getValueAt(r,c))));
            }
            csv.append("\r\n");
        }
        try {
            Files.writeString(path,csv.toString(),StandardCharsets.UTF_8);
            JOptionPane.showMessageDialog(this,"CSV kaydedildi: "+path);
        }catch(IOException ex){JOptionPane.showMessageDialog(this,"CSV kaydedilemedi: "+ex.getMessage(),"Hata",JOptionPane.ERROR_MESSAGE);}
    }

    private static String escape(String v) {
        // Excel'in kullanıcı tarafından girilmiş barkodları formül olarak yürütmesini önle.
        String trimmed=v.stripLeading();
        if(!trimmed.isEmpty() && "=+-@\t\r".indexOf(trimmed.charAt(0))>=0)v="'"+v;
        return "\""+v.replace("\"","\"\"")+"\"";
    }
}
