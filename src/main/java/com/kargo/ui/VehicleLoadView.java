package com.kargo.ui;

import com.kargo.shipping.Vehicle;
import javax.swing.*;
import java.awt.*;

final class VehicleLoadView extends JPanel {
    private Vehicle vehicle;
    private int previous;
    private long animStart;
    private final Timer timer=new Timer(30,e->{repaint();if(System.nanoTime()-animStart>900_000_000L)((Timer)e.getSource()).stop();});
    VehicleLoadView(){setBackground(UiTheme.WHITE);setPreferredSize(new Dimension(280,170));}
    void reflect(Vehicle next){
        if(next!=null&&vehicle!=null&&next.id()==vehicle.id()&&next.loaded()>vehicle.loaded()){previous=vehicle.loaded();animStart=System.nanoTime();timer.restart();}
        else if(next==null||vehicle==null||next.id()!=vehicle.id()){timer.stop();previous=next==null?0:next.loaded();}
        vehicle=next;repaint();
    }
    @Override public void removeNotify(){timer.stop();super.removeNotify();}
    @Override protected void paintComponent(Graphics g){
        super.paintComponent(g);Graphics2D d=(Graphics2D)g.create();d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        double scale=Math.min(getWidth()/320.0,getHeight()/175.0);d.translate((getWidth()-320*scale)/2,(getHeight()-175*scale)/2);d.scale(scale,scale);
        d.setColor(UiTheme.INK);d.setFont(new Font("SansSerif",Font.BOLD,14));d.drawString("Seçili araç",12,18);
        if(vehicle==null){d.setColor(UiTheme.MUTED);d.setFont(new Font("SansSerif",Font.PLAIN,13));d.drawString("Yük görünümü için araç seçin.",12,49);d.dispose();return;}
        d.setFont(new Font("SansSerif",Font.PLAIN,12));d.setColor(UiTheme.MUTED);d.drawString(vehicle.plate()+" / "+vehicle.city().getDisplayName(),12,37);
        d.setColor(new Color(47,69,81));d.fillRoundRect(16,48,215,64,7,7);
        d.setColor(new Color(110,139,153));d.drawRoundRect(16,48,215,64,7,7);
        d.setColor(new Color(62,120,148));d.fillRoundRect(230,65,62,47,8,8);d.setColor(new Color(173,209,221));d.fillRoundRect(254,69,27,19,4,4);
        d.setColor(new Color(35,42,49));for(int x:new int[]{44,210,269}){d.fillOval(x,101,24,24);d.setColor(new Color(134,155,165));d.fillOval(x+7,108,10,10);d.setColor(new Color(35,42,49));}
        int shown=vehicle.capacity()<=20?vehicle.loaded():(int)Math.ceil(vehicle.loaded()*20.0/vehicle.capacity());
        for(int i=0;i<shown;i++)WorkflowDiagram.carton(d,23+(i%10)*20,85-(i/10)*24,17,19);
        if(timer.isRunning()&&vehicle.loaded()>previous){double f=Math.min(1,(System.nanoTime()-animStart)/850_000_000.0);WorkflowDiagram.carton(d,4+f*28,76-f*16,18,19);}
        d.setColor(UiTheme.LINE);d.fillRoundRect(14,132,285,9,7,7);d.setColor(vehicle.loaded()>=vehicle.capacity()?UiTheme.GREEN:UiTheme.BLUE);d.fillRoundRect(14,132,285*vehicle.loaded()/vehicle.capacity(),9,7,7);
        d.setFont(new Font("SansSerif",Font.BOLD,14));d.setColor(UiTheme.INK);d.drawString(vehicle.loaded()+" / "+vehicle.capacity()+" koli",14,158);
        d.setFont(new Font("SansSerif",Font.PLAIN,11));d.setColor(UiTheme.MUTED);String state=vehicle.dispatchedAt()!=null?"Sevk edildi":vehicle.loaded()>=vehicle.capacity()?"Sevke hazır":"Yükleniyor";d.drawString(state,218,158);if(vehicle.capacity()>20){d.setColor(UiTheme.MUTED);d.drawString("Yük temsili (20 simge)",12,171);}
        d.dispose();
    }
}
