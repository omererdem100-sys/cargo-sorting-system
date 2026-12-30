package com.kargo.ui;

import com.kargo.model.*;
import com.kargo.model.WorkflowJob.Stage;
import com.kargo.service.SimulationEngine;
import com.kargo.storage.*;
import javax.swing.*;
import java.awt.*;
import java.util.*;
import java.util.List;

final class V3Console extends JPanel {
    private final CargoStore store;private final V3Login.Session session;private final SimulationEngine engine;
    private final WorkflowDiagram diagram;private final V3DispatchPanel dispatch;
    private final V3TrackPanel tracking;
    private final JTable jobs=V3Ui.table("ID","Barkod","Hedef","Aşama","Neden");
    private final JLabel[] metricValues=new JLabel[7];
    private final JCheckBox sound=new JCheckBox("Sesli alarm");
    private int lastFull=-1,lastReview=-1;
    private final JLabel status=UiTheme.label("Hazır · Başlat düğmesiyle hattı çalıştırın",12,Font.PLAIN,UiTheme.MUTED);
    private final JLabel alarms=UiTheme.label(" ",12,Font.BOLD,UiTheme.AMBER);
    private final JButton run=UiTheme.primary("Başlat");
    private final javax.swing.Timer timer;private long last;
    V3Console(CargoStore store,V3Login.Session session,long shift,Runnable logout){
        super(new BorderLayout(0,0));this.store=store;this.session=session;setBackground(UiTheme.BG);
        engine=new SimulationEngine(store,10);diagram=new WorkflowDiagram(engine);diagram.selection(this::showParcel);dispatch=new V3DispatchPanel(store,this::refresh,this::message);
        JPanel header=new JPanel(new BorderLayout(5,0));header.setBackground(UiTheme.NAVY);header.setBorder(BorderFactory.createEmptyBorder(10,14,10,14));
        JPanel titles=new JPanel(new GridLayout(2,1,0,1));titles.setOpaque(false);titles.add(UiTheme.label("Kargo Aktarma Merkezi",23,Font.BOLD,Color.WHITE));
        titles.add(UiTheme.label(session.username()+"  ·  "+(session.admin()?"Yönetici":"Operatör")+"  ·  Vardiya #"+shift,12,Font.PLAIN,new Color(200,218,228)));header.add(titles,BorderLayout.CENTER);
        JPanel actions=new JPanel(new FlowLayout(FlowLayout.RIGHT,6,3));actions.setOpaque(false);
        if(session.admin()){JButton admin=new JButton("Yönetim");admin.addActionListener(e->{pause();V3Ui.run(this,()->new V3AdminDialog(SwingUtilities.getWindowAncestor(this),store,session.username()).setVisible(true));refresh();});actions.add(admin);}
        JButton theme=new JButton(UiTheme.dark()?"Açık tema":"Koyu tema");theme.addActionListener(e->{UiTheme.toggle(SwingUtilities.getWindowAncestor(this));theme.setText(UiTheme.dark()?"Açık tema":"Koyu tema");refresh();});actions.add(theme);
        JButton end=new JButton("Vardiyayı bitir ve çık");end.addActionListener(e->logout.run());actions.add(end);header.add(actions,BorderLayout.EAST);add(header,BorderLayout.NORTH);
        JPanel content=new JPanel(new BorderLayout(0,8));content.setOpaque(false);content.setBorder(BorderFactory.createEmptyBorder(10,12,8,12));
        JPanel strip=UiTheme.surface(new BorderLayout(8,3));strip.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UiTheme.LINE),BorderFactory.createEmptyBorder(8,10,8,10)));
        String[] titlesText={"İşlemde","Ayrıştırılan","Kapılarda","Araçta","Sevk","Ret","Eski kapı çıkışı"};
        JPanel metrics=new JPanel(new GridLayout(1,titlesText.length,8,0));metrics.setOpaque(false);
        for(int i=0;i<titlesText.length;i++){
            JPanel card=UiTheme.surface(new BorderLayout(0,3));
            card.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UiTheme.LINE),BorderFactory.createEmptyBorder(7,9,7,9)));
            card.add(UiTheme.label(titlesText[i],11,Font.PLAIN,UiTheme.MUTED),BorderLayout.NORTH);
            metricValues[i]=UiTheme.label("0",25,Font.BOLD,UiTheme.INK);card.add(metricValues[i],BorderLayout.CENTER);metrics.add(card);
        }
        JPanel alarmRow=new JPanel(new BorderLayout());alarmRow.setOpaque(false);alarmRow.add(alarms,BorderLayout.CENTER);sound.setOpaque(false);sound.setToolTipText("Yeni dolu kapı veya inceleme durumunda uyarı sesi");alarmRow.add(sound,BorderLayout.EAST);
        strip.add(metrics,BorderLayout.CENTER);strip.add(alarmRow,BorderLayout.SOUTH);content.add(strip,BorderLayout.NORTH);
        JTabbedPane tabs=new JTabbedPane();tabs.addTab("Operasyon",operation());JScrollPane fleetScroll=new JScrollPane(dispatch);
        fleetScroll.setBorder(null);
        fleetScroll.getVerticalScrollBar().setUnitIncrement(18);
        tabs.addTab("Kapılar ve sevkiyat",fleetScroll);tracking = new V3TrackPanel(store);
        tabs.addTab("Kargo takip ve etiket", tracking);
        tabs.addChangeListener(e -> {
            if (tabs.getSelectedComponent() == tracking) V3Ui.run(tracking, tracking::refresh);
        });
        content.add(tabs,BorderLayout.CENTER);add(content,BorderLayout.CENTER);
        JPanel foot=UiTheme.surface(new BorderLayout());foot.setBorder(BorderFactory.createEmptyBorder(8,14,8,14));foot.add(status,BorderLayout.CENTER);
        foot.add(UiTheme.label("JSON · FIFO · Yerel simülasyon",12,Font.PLAIN,UiTheme.MUTED),BorderLayout.EAST);add(foot,BorderLayout.SOUTH);
        timer=new javax.swing.Timer(33,e->onTick());last=System.nanoTime();refresh();timer.start();
    }
    void startDemo() {
        run.doClick(0);
        message("Geçici demo • Hat çalışıyor. 4 koli kapılara ulaşınca Kapılar ve sevkiyat sekmesine geçin.");
    }
    void stop(){timer.stop();engine.pause();}
    private JPanel operation(){
        JPanel p=new JPanel(new BorderLayout(10,0));p.setOpaque(false);p.setBorder(BorderFactory.createEmptyBorder(8,0,0,0));
        V3EntryPanel entry=new V3EntryPanel(store,this::refresh,this::message);JScrollPane scroll=new JScrollPane(entry);scroll.getVerticalScrollBar().setUnitIncrement(16);scroll.setBorder(null);scroll.setPreferredSize(new Dimension(280,0));scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);p.add(scroll,BorderLayout.WEST);
        JPanel center=new JPanel(new BorderLayout(0,8));center.setOpaque(false);
        JPanel scene=UiTheme.surface(new BorderLayout());scene.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UiTheme.LINE),BorderFactory.createEmptyBorder(7,10,7,10)));
        JPanel controls=new JPanel(new BorderLayout());controls.setOpaque(false);controls.add(UiTheme.title("Canlı ayrıştırma hattı"),BorderLayout.WEST);
        JPanel buttons=new JPanel(new FlowLayout(FlowLayout.RIGHT,6,0));buttons.setOpaque(false);
        run.addActionListener(e->{if(engine.running())pause();else{engine.start();run.setText("Duraklat");message("Hat çalışıyor.");}});
        JComboBox<String> speed=new JComboBox<>(new String[]{"0.5×","1×","1.5×","2×","3×"});speed.setSelectedIndex(1);speed.addActionListener(e->engine.setSpeed(new double[]{.5,1,1.5,2,3}[speed.getSelectedIndex()]));
        buttons.add(run);buttons.add(new JLabel("Hız"));buttons.add(speed);controls.add(buttons,BorderLayout.EAST);scene.add(controls,BorderLayout.NORTH);scene.add(diagram,BorderLayout.CENTER);center.add(scene,BorderLayout.CENTER);
        JPanel queue=UiTheme.surface(new BorderLayout(0,6));queue.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UiTheme.LINE),BorderFactory.createEmptyBorder(8,10,8,10)));
        JPanel head=new JPanel(new BorderLayout());head.setOpaque(false);head.add(UiTheme.title("Giriş ve işlem kuyruğu"),BorderLayout.WEST);
        JPanel qbuttons=new JPanel(new FlowLayout(FlowLayout.RIGHT,6,0));qbuttons.setOpaque(false);
        JButton review=new JButton("İncelemeye al");review.addActionListener(e->V3Ui.run(this,()->{
            pause();long id=V3Ui.selectedId(jobs);String reason=JOptionPane.showInputDialog(this,"İnceleme nedeni (ör. hasar / barkod):");if(reason==null)return;
            store.review(id,reason);message("Koli manuel incelemede.");refresh();
        }));
        JButton retry=new JButton("Yeniden dene");retry.addActionListener(e->V3Ui.run(this,()->{store.retry(V3Ui.selectedId(jobs));refresh();message("Koli giriş kuyruğuna döndü.");}));
        JButton cancel=new JButton("Ret kaydı");cancel.addActionListener(e->V3Ui.run(this,()->{long id=V3Ui.selectedId(jobs);if(JOptionPane.showConfirmDialog(this,"İncelemedeki koli reddedilsin mi?","Ret",JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION){store.cancel(id);refresh();message("Ret kaydı oluşturuldu.");}}));
        JButton detail=new JButton("Detay");detail.addActionListener(e->V3Ui.run(this,()->{
            long id=V3Ui.selectedId(jobs);engine.jobs().stream().filter(j->j.id()==id).findFirst().ifPresent(this::showParcel);
        }));qbuttons.add(detail);qbuttons.add(review);qbuttons.add(retry);qbuttons.add(cancel);head.add(qbuttons,BorderLayout.EAST);queue.add(head,BorderLayout.NORTH);queue.add(V3Ui.scroll(jobs),BorderLayout.CENTER);queue.setPreferredSize(new Dimension(0,164));center.add(queue,BorderLayout.SOUTH);
        p.add(center,BorderLayout.CENTER);return p;
    }
    private void showParcel(WorkflowJob j){
        JPanel panel=new JPanel(new GridLayout(0,2,12,8));
        String[][] rows={{"Barkod",j.barcode()},{"Hedef",j.city().getDisplayName()},{"Kapı",j.city().getGateId()},{"Hizmet ve ücret",store.quote(j.id()).description()},{"Ağırlık",j.weight()+" kg"},{"En × Yükseklik × Boy",j.width()+" × "+j.height()+" × "+j.length()+" cm"},{"Aşama",j.stage().toString()},{"Giriş saati",V3Ui.time(j.submittedAt())},{"Operatör",j.operator()},{"Neden",j.reason().isBlank()?"—":j.reason()}};
        for(String[] row:rows){panel.add(UiTheme.label(row[0],12,Font.BOLD,UiTheme.MUTED));panel.add(new JLabel(row[1]));}
        JOptionPane.showMessageDialog(this,panel,"Koli ayrıntıları",JOptionPane.PLAIN_MESSAGE);
    }
    private void onTick(){
        long now=System.nanoTime();double elapsed=(now-last)/1_000_000.0;last=now;
        try{if(engine.tick(elapsed))refresh();else if(engine.running())diagram.repaint();}
        catch(RuntimeException ex){pause();message("Hata: "+ex.getMessage());V3Ui.dialog(this,ex);}
    }
    private void pause(){engine.pause();run.setText("Başlat");diagram.repaint();}
    private void message(String text){status.setText(text);status.setToolTipText(text);}
    private void refresh(){
        engine.reload();var snap=store.archive().load();var vs=store.vehicles();
        int[] count=new int[City.values().length];int taken=0,shipped=0,loaded=0;
        for(var r:snap.parcels())if(r.deliveredAt()==null)count[r.parcel().getCity().ordinal()]++;else taken++;
        for(var v:vs){if(v.dispatchedAt()!=null)shipped+=v.loaded();else loaded+=v.loaded();}
        int active=engine.jobs().size(),review=(int)engine.jobs().stream().filter(j->j.stage()==Stage.REVIEW).count(),blocked=(int)engine.jobs().stream().filter(j->j.stage()==Stage.WAIT_GATE).count();
        int[] values={active,snap.parcels().size(),Arrays.stream(count).sum(),loaded,shipped,snap.rejections().size(),Math.max(0,taken-loaded-shipped)};
        for(int i=0;i<values.length;i++)metricValues[i].setText(Integer.toString(values[i]));
        metricValues[4].setForeground(UiTheme.GREEN);metricValues[5].setForeground(UiTheme.RED);
        int full=(int)Arrays.stream(count).filter(n->n>=10).count(),critical=(int)Arrays.stream(count).filter(n->n>=8&&n<10).count();
        if(full+critical+review+blocked==0){alarms.setForeground(UiTheme.GREEN);alarms.setText("Alarm yok");}
        else{alarms.setForeground(full+review>0?UiTheme.RED:UiTheme.AMBER);alarms.setText("Uyarı · Dolu kapı "+full+" | Kritik kapı "+critical+" | Kapı bekleyen "+blocked+" | İnceleme "+review);}
        if(sound.isSelected()&&lastFull>=0&&(full>lastFull||review>lastReview))Toolkit.getDefaultToolkit().beep();lastFull=full;lastReview=review;
        diagram.counts(count,review);List<Object[]> list=new ArrayList<>();
        for(WorkflowJob j:engine.jobs())list.add(new Object[]{j.id(),j.barcode(),j.city().getDisplayName(),j.stage(),j.reason()});V3Ui.rows(jobs,list);dispatch.refresh(snap,vs);
        if (tracking.isVisible()) tracking.refresh();
    }
}
