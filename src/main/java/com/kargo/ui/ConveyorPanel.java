package com.kargo.ui;

import com.kargo.model.City;
import com.kargo.service.QueueManager;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.IntSupplier;

/** Kayıt sonucu oluşan güzergâhı gösteren şematik görsel simülasyon. */
public class ConveyorPanel extends JPanel {
    private static final int W = 840, H = 222;
    private static final int START_X = 32, MAIN_Y = 55, BRANCH_END = 103;
    private static final Color BELT = new Color(137, 150, 160);
    private static final Color ROLLER = new Color(180, 190, 198);
    private final QueueManager queueManager;
    private final IntSupplier rejectedCount;
    private final City[] cities = City.values();
    private final Deque<Integer> routes = new ArrayDeque<>();
    private final Timer timer;
    private Integer active;
    private long started;

    public ConveyorPanel(QueueManager queueManager) {
        this(queueManager, () -> 0);
    }

    public ConveyorPanel(QueueManager queueManager, IntSupplier rejectedCount) {
        this.queueManager = queueManager;
        this.rejectedCount = rejectedCount;
        setOpaque(true);
        setBackground(new Color(250, 251, 252));
        setPreferredSize(new Dimension(790, 242));
        setMinimumSize(new Dimension(460, 170));
        timer = new Timer(16, e -> tick());
    }

    public void animateAccepted(City city) { enqueue(city.ordinal()); }
    public void animateRejected() { enqueue(cities.length); }

    private void enqueue(int branch) {
        routes.offer(branch);
        if (active == null) startNext();
    }

    private void startNext() {
        active = routes.poll();
        started = System.nanoTime();
        if (active == null) timer.stop();
        else if (!timer.isRunning()) timer.start();
        repaint();
    }

    private void tick() {
        if (active == null) { timer.stop(); return; }
        if (elapsed() >= 1.0) startNext();
        else repaint();
    }

    private double elapsed() {
        return Math.min(1.0, (System.nanoTime() - started) / 1_250_000_000.0);
    }

    public void resetAnimation() {
        timer.stop();
        routes.clear();
        active = null;
        repaint();
    }

    private int bx(int i) { return 150 + i * (W - 220) / cities.length; }

    @Override protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D d = (Graphics2D) g.create();
        try {
            d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            double scale = Math.min(getWidth() / (double) W, getHeight() / (double) H);
            d.translate((getWidth() - W * scale) / 2, (getHeight() - H * scale) / 2);
            d.scale(scale, scale);
            d.setColor(new Color(236, 240, 243));
            for (int x = 12; x < W; x += 20)
                for (int y = 12; y < H; y += 20) d.fillOval(x, y, 2, 2);

            // Ana hat ve tarama noktasının basit üstten görünüşü.
            horizontalBelt(d, START_X, bx(cities.length), MAIN_Y);
            for (int i = 0; i <= cities.length; i++) verticalBelt(d, bx(i), MAIN_Y, BRANCH_END);

            d.setColor(UiTheme.INK);
            d.setFont(d.getFont().deriveFont(Font.BOLD, 13f));
            d.drawString("Giriş", START_X, 23);
            d.drawString("Barkod", 80, 23);
            d.setColor(UiTheme.BLUE);
            d.setStroke(new BasicStroke(2f));
            d.draw(new RoundRectangle2D.Double(82, 33, 33, 45, 4, 4));
            d.draw(new Line2D.Double(98, 35, 98, 76));

            for (int i = 0; i <= cities.length; i++) drawExit(d, i);
            if (active != null) {
                int destX = bx(active);
                Color route = active == cities.length ? UiTheme.AMBER : UiTheme.GREEN;
                d.setColor(route);
                d.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                d.draw(new Line2D.Double(START_X, MAIN_Y, destX, MAIN_Y));
                d.draw(new Line2D.Double(destX, MAIN_Y, destX, BRANCH_END));
                double horizontal = destX - START_X;
                double vertical = BRANCH_END + (active == cities.length ? 0 : 18) - MAIN_Y;
                double distance = Math.min(1.0, elapsed() / 0.88) * (horizontal + vertical);
                double x = START_X + Math.min(distance, horizontal);
                double y = MAIN_Y + Math.max(0, distance - horizontal);
                if (elapsed() < 0.88) drawParcel(d, x - 9, y - 7, 18, 14);
            }
            d.setColor(UiTheme.MUTED);
            d.setFont(d.getFont().deriveFont(Font.PLAIN, 11f));
            String hint = active == null ? "Kutular anlık FIFO kuyruklarını gösterir."
                    : active == cities.length ? "Ret kaydı · görsel yönlendirme"
                    : "Görsel aktarım: " + cities[active].getDisplayName();
            d.drawString(hint, 15, H - 11);
        } finally { d.dispose(); }
    }

    private void horizontalBelt(Graphics2D d, int x1, int x2, int y) {
        d.setColor(BELT);
        d.fillRoundRect(x1 - 9, y - 15, x2 - x1 + 24, 30, 6, 6);
        d.setColor(ROLLER);
        d.setStroke(new BasicStroke(1.5f));
        for (int x = x1; x <= x2; x += 9) d.drawLine(x, y - 12, x, y + 12);
        d.setColor(new Color(105, 119, 130));
        d.drawLine(x1, y - 15, x2 + 10, y - 15);
        d.drawLine(x1, y + 15, x2 + 10, y + 15);
    }

    private void verticalBelt(Graphics2D d, int x, int y1, int y2) {
        d.setColor(BELT);
        d.fillRoundRect(x - 12, y1, 24, y2 - y1, 4, 4);
        d.setColor(ROLLER);
        for (int y = y1 + 6; y < y2; y += 8) d.drawLine(x - 10, y, x + 10, y);
    }

    private void drawExit(Graphics2D d, int i) {
        int x = bx(i), y = BRANCH_END;
        boolean reject = i == cities.length;
        int n = reject ? 0 : queueManager.size(cities[i]);
        int max = queueManager.getCapacityPerGate();
        Color state = reject ? UiTheme.AMBER : UiTheme.loadColor(n, max);
        d.setColor(Color.WHITE);
        d.fillRoundRect(x - 54, y, 108, 98, 5, 5);
        d.setColor(UiTheme.LINE);
        d.setStroke(new BasicStroke(1));
        d.drawRoundRect(x - 54, y, 108, 98, 5, 5);
        d.setColor(state);
        d.fillRect(x - 54, y, 108, 3);
        d.setFont(d.getFont().deriveFont(Font.BOLD, 12f));
        d.setColor(UiTheme.INK);
        if (reject) {
            centered(d,"Ret kaydı",x,y+17);
            d.setFont(d.getFont().deriveFont(Font.PLAIN,11f));
            d.setColor(UiTheme.MUTED);
            centered(d,"İstisna arşivi",x,y+30);
            d.setColor(new Color(249, 242, 231));
            d.fillRoundRect(x - 46, y + 38, 92, 35, 4, 4);
            d.setColor(UiTheme.AMBER);
            d.setFont(d.getFont().deriveFont(Font.BOLD, 17f));
            centered(d,Integer.toString(rejectedCount.getAsInt()),x,y+61);
            d.setFont(d.getFont().deriveFont(Font.PLAIN, 10f));
            centered(d,"Toplam ret",x,y+88);
            return;
        }

        // Kutu içi gerçek kuyruk sayısıyla eşleşir. Hareket halindeki kayıt çizime
        // vardığında eklenir; FIFO tesliminde ise sayı ve görsel yığın azalır.
        int inTransit = 0;
        if (active != null && active == i && elapsed() < 0.88) inTransit++;
        for (int destination : routes) if (destination == i) inTransit++;
        int visible = Math.max(0,n-inTransit);
        int show = Math.min(visible,10);
        int left=x-46, top=y+7;
        d.setColor(new Color(226,231,234));
        d.fillRoundRect(left,top,92,40,4,4);
        d.setColor(new Color(148,160,166));
        d.drawRoundRect(left,top,92,40,4,4);
        d.setColor(new Color(197,207,213));
        d.fillRect(left+2,top+34,88,4);
        for(int j=0;j<show;j++) {
            int col=j%5, row=j/5;
            drawParcel(d,left+4+col*17,top+20-row*15,15,13);
        }
        if(visible>10) {
            d.setColor(UiTheme.NAVY);d.setFont(d.getFont().deriveFont(Font.BOLD,9f));
            d.drawString("+"+(visible-10),left+68,top+11);
        }
        d.setColor(UiTheme.INK);
        d.setFont(d.getFont().deriveFont(Font.BOLD,12f));
        centered(d,cities[i].getDisplayName(),x,y+61);
        d.setColor(UiTheme.MUTED);
        d.setFont(d.getFont().deriveFont(Font.PLAIN,10f));
        centered(d,cities[i].getGateId()+" / "+cities[i].getBeltId(),x,y+74);
        d.setColor(state);
        d.setFont(d.getFont().deriveFont(Font.BOLD,12f));
        centered(d,n+" / "+max,x,y+91);
    }

    private void drawParcel(Graphics2D d,double x,double y,int w,int h) {
        d.setColor(new Color(191,145,94));
        d.fill(new RoundRectangle2D.Double(x,y,w,h,2,2));
        d.setColor(new Color(111,82,50));
        d.setStroke(new BasicStroke(0.8f));
        d.draw(new RoundRectangle2D.Double(x,y,w,h,2,2));
        d.setColor(new Color(232,205,168));
        d.fill(new java.awt.geom.Rectangle2D.Double(x+w*0.42,y+0.5,w*0.16,h-1));
        d.setColor(new Color(244,240,229));
        d.fill(new java.awt.geom.Rectangle2D.Double(x+w*0.65,y+h*0.22,w*0.23,h*0.24));
    }

    private void centered(Graphics2D d, String text, int x, int y) {
        d.drawString(text, x - d.getFontMetrics().stringWidth(text) / 2, y);
    }
}
