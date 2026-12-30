package com.kargo.ui;

import com.kargo.model.City;
import com.kargo.storage.*;
import javax.swing.*;
import java.awt.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

final class V3AdminDialog extends JDialog {
    private final CargoStore store;private final String username;
    private final JTable operators=V3Ui.table("Kullanıcı","Durum","Oluşturma");
    private final JTable shifts=V3Ui.table("ID","Kullanıcı","Rol","Başlangıç","Bitiş","Giriş");
    private final JComboBox<String> period=new JComboBox<>(new String[]{"Bugün","Son 7 gün","Bu ay","Tüm zamanlar"});
    private final JLabel summary=UiTheme.title(" "),duration=UiTheme.label(" ",12,Font.PLAIN,UiTheme.MUTED);
    private final JLabel fleetInfo=UiTheme.title(" ");
    private final Bars gateBars=new Bars("Kapı doluluğu"),fleetBars=new Bars("Sevkiyat durumu");
    private final Bars timeBars=new Bars("Ayrıştırılan koli"),cityBars=new Bars("Şehir dağılımı");
    V3AdminDialog(Window owner,CargoStore store,String username){
        super(owner,"Yönetim merkezi",ModalityType.APPLICATION_MODAL);this.store=store;this.username=username;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        JPanel root=new JPanel(new BorderLayout(0,8));root.setBackground(UiTheme.BG);root.setBorder(BorderFactory.createEmptyBorder(12,12,12,12));
        JPanel top=new JPanel(new BorderLayout());top.setBackground(UiTheme.NAVY);top.setBorder(BorderFactory.createEmptyBorder(10,12,10,12));
        top.add(UiTheme.label("Yönetim ve performans",19,Font.BOLD,Color.WHITE),BorderLayout.WEST);
        JPanel buttons=new JPanel(new FlowLayout(FlowLayout.RIGHT,6,0));buttons.setOpaque(false);
        JButton archive=new JButton("Kargo arşivi / CSV");archive.addActionListener(e->new AdminDialog(this,store.archive(),username).setVisible(true));
        JButton password=new JButton("Parola değiştir");password.addActionListener(e->AdminAccess.changePassword(this,store.archive(),username));
        buttons.add(archive);if(store.archive().hasAdministrator())buttons.add(password);top.add(buttons,BorderLayout.EAST);root.add(top,BorderLayout.NORTH);
        JTabbedPane tabs=new JTabbedPane();tabs.addTab("Performans",stats());tabs.addTab("Kapasite ve sevkiyat",fleet());tabs.addTab("Ücretler ve gönderiler",new ChargesPanel(store));tabs.addTab("Operatörler",operatorPanel());tabs.addTab("Vardiyalar",shiftPanel());root.add(tabs,BorderLayout.CENTER);
        setContentPane(root);Rectangle r=GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();setSize(Math.min(1080,r.width-30),Math.min(700,r.height-30));setLocationRelativeTo(owner);
        reload();
    }
    private JPanel stats(){
        JPanel p=new JPanel(new BorderLayout(8,8));p.setOpaque(false);p.setBorder(BorderFactory.createEmptyBorder(8,4,4,4));
        JPanel top=UiTheme.surface(new BorderLayout(4,5));top.setBorder(BorderFactory.createEmptyBorder(10,10,10,10));
        JPanel header=new JPanel(new FlowLayout(FlowLayout.LEFT));header.setOpaque(false);header.add(new JLabel("Dönem"));header.add(period);period.addActionListener(e->V3Ui.run(this,this::statsRefresh));
        top.add(header,BorderLayout.NORTH);top.add(summary,BorderLayout.CENTER);top.add(duration,BorderLayout.SOUTH);p.add(top,BorderLayout.NORTH);
        JPanel charts=new JPanel(new GridLayout(2,1,8,8));charts.setOpaque(false);charts.add(timeBars);charts.add(cityBars);p.add(charts,BorderLayout.CENTER);return p;
    }
    private JPanel fleet(){
        JPanel p=new JPanel(new BorderLayout(8,8));p.setOpaque(false);p.setBorder(BorderFactory.createEmptyBorder(8,4,4,4));
        p.add(fleetInfo,BorderLayout.NORTH);JPanel charts=new JPanel(new GridLayout(2,1,8,8));charts.setOpaque(false);charts.add(gateBars);charts.add(fleetBars);p.add(charts,BorderLayout.CENTER);return p;
    }
    private void fleetRefresh(){
        int[] gates=new int[City.values().length];
        for(var r:store.archive().load().parcels())if(r.deliveredAt()==null)gates[r.parcel().getCity().ordinal()]++;
        int loaded=0,shipped=0,open=0,dispatched=0;
        for(var v:store.vehicles()){if(v.dispatchedAt()==null){open++;loaded+=v.loaded();}else{dispatched++;shipped+=v.loaded();}}
        gateBars.data("Anlık kapı yükü (koli)",Arrays.stream(City.values()).map(City::getDisplayName).toArray(String[]::new),gates,10);
        fleetBars.data("Araç yükleri (tüm zamanlar, koli)",new String[]{"Araçta","Sevk edilen"},new int[]{loaded,shipped});
        fleetInfo.setText("Açık araç: "+open+"     Sevk edilen araç: "+dispatched+"     Kapılarda: "+Arrays.stream(gates).sum()+" / 50");
    }
    private JPanel operatorPanel(){
        JPanel p=new JPanel(new BorderLayout(7,7));p.setBorder(BorderFactory.createEmptyBorder(8,8,8,8));p.setBackground(UiTheme.WHITE);
        JPanel form=new JPanel(new FlowLayout(FlowLayout.LEFT,7,5));JTextField name=new JTextField(12);JPasswordField pass=new JPasswordField(12);JButton add=UiTheme.primary("Operatör oluştur");
        form.add(new JLabel("Kullanıcı"));form.add(name);form.add(new JLabel("Parola (en az 10)"));form.add(pass);form.add(add);
        add.addActionListener(e->V3Ui.run(this,()->{char[] secret=pass.getPassword();try{store.operatorAdd(name.getText(),secret);name.setText("");reload();}finally{Arrays.fill(secret,'\0');pass.setText("");}}));
        p.add(form,BorderLayout.NORTH);p.add(V3Ui.scroll(operators),BorderLayout.CENTER);
        JPanel actions=new JPanel(new FlowLayout(FlowLayout.LEFT));JButton toggle=new JButton("Aktif / pasif değiştir");toggle.addActionListener(e->V3Ui.run(this,()->{
            int row=operators.getSelectedRow();if(row<0)throw new IllegalArgumentException("Operatör seçin.");String u=(String)operators.getValueAt(row,0);
            boolean on=operators.getValueAt(row,1).equals("Aktif");store.operatorEnable(u,!on);reload();
        }));actions.add(toggle);p.add(actions,BorderLayout.SOUTH);return p;
    }
    private JPanel shiftPanel(){
        JPanel p=new JPanel(new BorderLayout(0,8));p.setBorder(BorderFactory.createEmptyBorder(8,8,8,8));p.add(V3Ui.scroll(shifts),BorderLayout.CENTER);
        JButton export=new JButton("Vardiyaları CSV aktar");export.addActionListener(e->{
            List<String[]> rows=new ArrayList<>();rows.add(new String[]{"ID","Kullanıcı","Rol","Başlangıç","Bitiş","Giriş"});
            for(var s:store.shifts())rows.add(new String[]{""+s.id(),s.username(),s.role(),V3Ui.time(s.start()),s.end()==null?"Açık":V3Ui.time(s.end()),""+s.submitted()});
            V3Ui.export(this,"vardiyalar.csv",rows);
        });p.add(export,BorderLayout.SOUTH);return p;
    }
    private void reload(){
        List<Object[]> o=new ArrayList<>();for(var r:store.operators())o.add(new Object[]{r.username(),r.active()?"Aktif":"Pasif",V3Ui.time(r.createdAt())});V3Ui.rows(operators,o);
        List<Object[]> s=new ArrayList<>();for(var r:store.shifts())s.add(new Object[]{r.id(),r.username(),r.role(),V3Ui.time(r.start()),r.end()==null?"Açık":V3Ui.time(r.end()),r.submitted()});V3Ui.rows(shifts,s);
        statsRefresh();fleetRefresh();
    }
    private void statsRefresh(){
        ZoneId zone=ZoneId.systemDefault();LocalDate today=LocalDate.now(zone);
        LocalDate start=switch(period.getSelectedIndex()){case 0->today;case 1->today.minusDays(6);case 2->today.withDayOfMonth(1);default->LocalDate.of(1970,1,1);};
        var snap=store.archive().load();long ok=0,no=0,loaded=0;int[] city=new int[City.values().length];
        LinkedHashMap<String,Integer> timeline=new LinkedHashMap<>();
        boolean hourly=period.getSelectedIndex()==0;
        if(hourly)for(int i=0;i<24;i++)timeline.put(String.format(Locale.ROOT,"%02d",i),0);
        else if(period.getSelectedIndex()!=3)for(LocalDate d=start;!d.isAfter(today);d=d.plusDays(1))timeline.put(d.format(DateTimeFormatter.ofPattern("dd.MM")),0);
        for(var r:snap.parcels()){
            var date=r.acceptedAt().atZone(zone);if(date.toLocalDate().isBefore(start))continue;
            ok++;city[r.parcel().getCity().ordinal()]++;if(r.deliveredAt()!=null)loaded++;
            String k=hourly?String.format(Locale.ROOT,"%02d",date.getHour()):period.getSelectedIndex()==3?date.format(DateTimeFormatter.ofPattern("yyyy-MM")):date.format(DateTimeFormatter.ofPattern("dd.MM"));
            timeline.merge(k,1,Integer::sum);
        }
        for(var r:snap.rejections())if(!r.time().atZone(zone).toLocalDate().isBefore(start))no++;
        double rate=ok+no==0?0:100.0*ok/(ok+no);
        summary.setText(String.format(Locale.ROOT,"Ayrıştırılan: %d    ·    Ret: %d    ·    Kapıdan alınan: %d    ·    Kabul oranı: %.1f%%",ok,no,loaded,rate));
        var durations=store.processingMillis();double avg=durations.stream().mapToLong(Long::longValue).average().orElse(0)/1000;
        duration.setText(String.format(Locale.ROOT,"Tüm zamanlar · ortalama girişten ayrıştırmaya geçen süre: %.1f sn (beklemeler dahil, yalnızca V3 kayıtları)",avg));
        List<String> labels=new ArrayList<>(timeline.keySet());if(period.getSelectedIndex()==3){Collections.sort(labels);if(labels.size()>12)labels=labels.subList(labels.size()-12,labels.size());}
        int[] counts=labels.stream().mapToInt(timeline::get).toArray();timeBars.data(hourly?"Saatlik ayrıştırma":period.getSelectedIndex()==3?"Aylık ayrıştırma · son 12 kayıt ayı":"Günlük ayrıştırma",labels.toArray(String[]::new),counts);
        cityBars.data("Şehir dağılımı",Arrays.stream(City.values()).map(City::getDisplayName).toArray(String[]::new),city);
    }
    private static final class Bars extends JPanel{
        int fixedMax=0;String title;String[] labels=new String[0];int[] values=new int[0];
        Bars(String title){this.title=title;setBackground(UiTheme.WHITE);setBorder(BorderFactory.createLineBorder(UiTheme.LINE));}
        void data(String t,String[] l,int[] v){data(t,l,v,0);}
        void data(String t,String[] l,int[] v,int max){title=t;labels=l;values=v;fixedMax=max;repaint();}
        @Override protected void paintComponent(Graphics g){
            super.paintComponent(g);Graphics2D d=(Graphics2D)g.create();d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);int w=getWidth(),h=getHeight();
            d.setFont(d.getFont().deriveFont(Font.BOLD,14));d.setColor(UiTheme.INK);d.drawString(title,14,21);
            if(values.length==0){d.setFont(d.getFont().deriveFont(Font.PLAIN,12));d.drawString("Kayıt yok",14,45);d.dispose();return;}
            int max=Math.max(Math.max(1,fixedMax),Arrays.stream(values).max().orElse(1)), bottom=h-24,top=33;
            double width=(w-40)/(double)values.length;
            d.setColor(UiTheme.LINE);for(int i=0;i<=3;i++){int y=bottom-(bottom-top)*i/3;d.drawLine(22,y,w-12,y);}
            d.setFont(d.getFont().deriveFont(Font.PLAIN,10));for(int i=0;i<values.length;i++){
                int x=(int)(25+i*width),bw=Math.max(2,(int)(width*.65)),bh=(int)((bottom-top-12)*values[i]/(double)max);
                d.setColor(fixedMax>0?UiTheme.loadColor(values[i],fixedMax):UiTheme.BLUE);d.fillRoundRect(x,bottom-bh,bw,bh,3,3);
                d.setColor(UiTheme.INK);if(values[i]>0)d.drawString(""+values[i],x,bottom-bh-3);
                if(values.length<=15||i%3==0)d.drawString(labels[i],x,bottom+14);
            }d.dispose();
        }
    }
}
