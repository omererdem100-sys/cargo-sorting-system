package com.kargo.ui;

import com.kargo.model.City;
import com.kargo.model.WorkflowJob;
import com.kargo.model.WorkflowJob.Stage;
import com.kargo.service.SimulationEngine;
import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.util.*;
import java.util.List;
import java.util.function.Consumer;

/** Animasyon, kayıtlı koli aşamalarını temsil eder; çizim iş kurallarını değiştirmez. */
final class WorkflowDiagram extends JPanel {
    private final SimulationEngine engine;
    private int[] counts=new int[City.values().length];
    private int review;
    private static final int W=900,H=382,MAIN=114,END=215;
    private final Map<Shape,WorkflowJob> hit=new LinkedHashMap<>();
    private double scale=1,offsetX,offsetY,phase=0;
    private long lastPaint=System.nanoTime();
    private Consumer<WorkflowJob> onSelect=j->{};
    WorkflowDiagram(SimulationEngine engine){
        this.engine=engine;setBackground(UiTheme.WHITE);setPreferredSize(new Dimension(900,382));
        setToolTipText("");
        addMouseListener(new MouseAdapter(){@Override public void mouseClicked(MouseEvent e){WorkflowJob j=at(e);if(j!=null)onSelect.accept(j);}});
        addMouseMotionListener(new MouseMotionAdapter(){@Override public void mouseMoved(MouseEvent e){setCursor(Cursor.getPredefinedCursor(at(e)==null?Cursor.DEFAULT_CURSOR:Cursor.HAND_CURSOR));}});
    }
    void selection(Consumer<WorkflowJob> listener){onSelect=listener;}
    void counts(int[] counts,int review){this.counts=counts.clone();this.review=review;repaint();}
    private WorkflowJob at(MouseEvent e){
        double x=(e.getX()-offsetX)/scale,y=(e.getY()-offsetY)/scale;
        WorkflowJob result=null;for(var entry:hit.entrySet())if(entry.getKey().contains(x,y))result=entry.getValue();return result;
    }
    @Override public String getToolTipText(MouseEvent e){WorkflowJob j=at(e);return j==null?null:j.barcode()+" • "+j.city().getDisplayName()+" • "+j.stage();}
    private int x(int i){return 186+i*147;}
    private static void font(Graphics2D d,int size,boolean bold){d.setFont(new Font("SansSerif",bold?Font.BOLD:Font.PLAIN,size));}
    private static void center(Graphics2D d,String text,int x,int y){d.drawString(text,x-d.getFontMetrics().stringWidth(text)/2,y);}
    @Override protected void paintComponent(Graphics g){
        super.paintComponent(g);Graphics2D d=(Graphics2D)g.create();
        d.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        scale=Math.max(.01,Math.min(getWidth()/(double)W,getHeight()/(double)H));
        offsetX=(getWidth()-W*scale)/2;offsetY=(getHeight()-H*scale)/2;
        d.translate(offsetX,offsetY);d.scale(scale,scale);hit.clear();
        long now=System.nanoTime();if(engine.running())phase=(phase+Math.min(150,(now-lastPaint)/1_000_000.0)*.045)%12;lastPaint=now;
        Color floor=UiTheme.dark()?new Color(26,38,48):new Color(240,245,248);
        d.setColor(floor);d.fillRoundRect(3,3,W-6,H-6,12,12);
        d.setColor(UiTheme.LINE);for(int i=16;i<W-8;i+=24)d.drawLine(i,46,i,H-12);for(int i=54;i<H-8;i+=24)d.drawLine(12,i,W-12,i);
        List<WorkflowJob> jobs=engine.jobs();
        int waiting=(int)jobs.stream().filter(j->j.stage()==Stage.WAITING).count(),blocked=(int)jobs.stream().filter(j->j.stage()==Stage.WAIT_GATE).count();
        font(d,14,true);d.setColor(UiTheme.INK);d.drawString("Giriş kuyruğu "+waiting+"     Kapı bekleyen "+blocked+"     İnceleme "+review,20,29);
        d.setColor(engine.running()?UiTheme.GREEN:UiTheme.AMBER);d.fillOval(736,16,10,10);d.drawString(engine.running()?"HAT ÇALIŞIYOR":"HAT DURAKLATILDI",752,27);
        for(City city:City.values()){int x=x(city.ordinal());belt(d,x-19,MAIN-5,38,END-MAIN+6,false);diverter(d,x);bin(d,x,END,city,counts[city.ordinal()]);}
        belt(d,18,MAIN-19,864,38,true);
        station(d,54,"Giriş",UiTheme.MUTED,false);
        station(d,107,"Barkod",UiTheme.BLUE,jobs.stream().anyMatch(j->j.stage()==Stage.SCANNING));
        station(d,158,"Ölçüm",UiTheme.GREEN,jobs.stream().anyMatch(j->j.stage()==Stage.MEASURING));
        for(City city:City.values()){
            int ix=x(city.ordinal());d.setColor(new Color(230,176,71));d.fillRoundRect(ix-6,MAIN+10,12,21,3,3);
            d.setColor(new Color(70,79,84));d.fillOval(ix-3,MAIN+11,6,6);
        }
        for(WorkflowJob j:jobs)if(j.stage().moving()){
            double p=engine.progress(j),xx,yy=MAIN;
            switch(j.stage()){
                case SCANNING->xx=36+p*83;
                case MEASURING->xx=119+p*55;
                case CONVEYOR->{int dest=x(j.city().ordinal());double h=dest-174,v=END-MAIN+4,dist=p*(h+v);xx=174+Math.min(dist,h);yy=MAIN+Math.max(0,dist-h);}
                default->xx=36;
            }
            Shape r=new Rectangle2D.Double(xx-17,yy-12,34,24);hit.put(r,j);
            carton(d,xx-15,yy-11,30,22);
            if(j.stage()==Stage.SCANNING){d.setColor(new Color(235,76,63));d.drawLine((int)xx-15,(int)yy,(int)xx+15,(int)yy);}
        }
        font(d,12,false);d.setColor(UiTheme.MUTED);d.drawString("Hareket eden koliye tıklayarak ayrıntılarını açabilirsiniz.",20,H-12);
        d.dispose();
    }
    private void belt(Graphics2D d,int x,int y,int w,int h,boolean horizontal){
        d.setColor(new Color(35,48,58));d.fillRoundRect(x-2,y-2,w+4,h+9,7,7);
        d.setPaint(new GradientPaint(x,y,new Color(112,132,145),x+(horizontal?0:w),y+(horizontal?h:0),new Color(65,83,96)));
        d.fillRoundRect(x,y,w,h,4,4);
        d.setStroke(new BasicStroke(1.6f));d.setColor(new Color(168,187,195));
        int o=(int)phase;
        if(horizontal){for(int i=x+5+o;i<x+w-3;i+=12)d.drawLine(i,y+3,i,y+h-3);}
        else{for(int i=y+5+o;i<y+h-3;i+=12)d.drawLine(x+3,i,x+w-3,i);}
        d.setColor(new Color(183,199,207));d.setStroke(new BasicStroke(2.5f));
        if(horizontal){d.drawLine(x,y+1,x+w,y+1);d.drawLine(x,y+h-2,x+w,y+h-2);}
        else{d.drawLine(x+1,y,x+1,y+h);d.drawLine(x+w-2,y,x+w-2,y+h);}
    }
    private void diverter(Graphics2D d,int x){d.setColor(new Color(53,68,79));d.fillRect(x-25,MAIN+23,50,10);}
    private void station(Graphics2D d,int x,String name,Color c,boolean active){
        d.setColor(new Color(51,69,81));d.setStroke(new BasicStroke(4));d.drawRoundRect(x-19,MAIN-30,38,57,5,5);
        d.setColor(c);d.fillRoundRect(x-18,MAIN-35,36,7,4,4);
        d.setColor(active?new Color(87,230,138):new Color(137,157,164));d.fillOval(x+12,MAIN-42,7,7);
        font(d,12,true);d.setColor(UiTheme.INK);center(d,name,x,MAIN-50);
    }
    private void bin(Graphics2D d,int x,int y,City city,int count){
        Color c=UiTheme.loadColor(count,10);
        d.setColor(UiTheme.WHITE);d.fillRoundRect(x-65,y,130,136,8,8);
        d.setColor(UiTheme.LINE);d.setStroke(new BasicStroke(1));d.drawRoundRect(x-65,y,130,136,8,8);
        d.setColor(c);d.fillRoundRect(x-65,y,130,5,4,4);
        font(d,14,true);d.setColor(UiTheme.INK);center(d,city.getDisplayName(),x,y+22);
        font(d,11,false);d.setColor(UiTheme.MUTED);center(d,city.getGateId()+" / "+city.getBeltId(),x,y+36);
        d.setColor(new Color(45,60,71));d.fillRoundRect(x-56,y+44,112,46,5,5);
        d.setColor(new Color(112,130,139));d.drawRoundRect(x-56,y+44,112,46,5,5);
        for(int j=0;j<Math.min(count,10);j++)carton(d,x-52+(j%5)*21,y+68-(j/5)*20,19,19);
        d.setColor(UiTheme.LINE);d.fillRoundRect(x-52,y+99,104,7,7,7);
        d.setColor(c);if(count>0)d.fillRoundRect(x-52,y+99,Math.min(104,count*104/10),7,7,7);
        font(d,15,true);center(d,count+" / 10",x,y+126);
    }
    static void carton(Graphics2D d,double x,double y,int w,int h){
        d.setColor(new Color(0,0,0,38));d.fillRoundRect((int)x+2,(int)y+3,w,h,3,3);
        d.setPaint(new GradientPaint((float)x,(float)y,new Color(221,177,114),(float)x+w,(float)y+h,new Color(161,109,56)));
        d.fillRoundRect((int)x,(int)y,w,h,3,3);
        d.setColor(new Color(99,72,42));d.setStroke(new BasicStroke(.85f));d.drawRoundRect((int)x,(int)y,w,h,3,3);
        d.setColor(new Color(247,224,176));d.fillRect((int)(x+w*.42),(int)y+1,Math.max(2,(int)(w*.20)),h-2);
        if(w>24){d.setColor(new Color(246,242,224));d.fillRect((int)x+3,(int)y+3,8,7);d.setColor(new Color(72,65,52));for(int a=0;a<6;a+=2)d.drawLine((int)x+4+a,(int)y+4,(int)x+4+a,(int)y+8);}
    }
}
