package com.kargo.ui;

import javax.swing.*;
import java.awt.*;
import java.util.HashMap;
import java.util.Map;
import java.util.prefs.Preferences;

final class UiTheme {
    static final Color NAVY = new Color(18, 41, 59);
    static Color BG, WHITE, INK, MUTED, LINE, GREEN, AMBER, RED, BLUE;
    static final Color ACCENT = new Color(14, 116, 144);
    private static boolean dark;
    static { palette(false); }

    private UiTheme() {}
    static boolean dark(){return dark;}
    static boolean savedDark(){
        try{return Preferences.userNodeForPackage(UiTheme.class).getBoolean("dark",false);}
        catch(RuntimeException ex){return false;}
    }
    private static void palette(boolean d){
        dark=d;
        BG=d?new Color(21,30,39):new Color(235,241,245);
        WHITE=d?new Color(32,45,56):Color.WHITE;
        INK=d?new Color(230,237,243):new Color(23,42,58);
        MUTED=d?new Color(165,183,195):new Color(87,108,124);
        LINE=d?new Color(58,73,85):new Color(211,222,230);
        GREEN=d?new Color(110,218,157):new Color(23,120,78);
        AMBER=d?new Color(255,194,110):new Color(165,92,16);
        RED=d?new Color(255,136,132):new Color(181,52,55);
        BLUE=d?new Color(105,191,231):new Color(32,103,153);
    }
    static void install(boolean d){
        palette(d);
        try {
            UIManager.setLookAndFeel("com.formdev.flatlaf."+(d?"FlatDarkLaf":"FlatLightLaf"));
        } catch(Exception noFlatLaf) {
            // Çevrimdışı dağıtımda standart Swing temasıyla da çalışır.
            try { UIManager.setLookAndFeel(new javax.swing.plaf.metal.MetalLookAndFeel()); }
            catch(UnsupportedLookAndFeelException e) { throw new IllegalStateException(e); }
            for (String key:new String[]{"Panel","Label","Button","CheckBox","TextField","PasswordField",
                    "ComboBox","Table","TableHeader","Viewport","TabbedPane","ScrollPane","OptionPane",
                    "TextArea","Spinner","FormattedTextField","RadioButton","List","ToggleButton","ToolTip"}) {
                UIManager.put(key+".font",new javax.swing.plaf.FontUIResource("Segoe UI",Font.PLAIN,13));
                UIManager.put(key+".foreground",new javax.swing.plaf.ColorUIResource(INK));
                UIManager.put(key+".background",new javax.swing.plaf.ColorUIResource(
                    key.equals("Button")||key.equals("TableHeader")||key.equals("TabbedPane")?BG:WHITE));
            }
            for(String key:new String[]{"Button.gradient","CheckBox.gradient","ToggleButton.gradient"})
                UIManager.getLookAndFeelDefaults().remove(key);
            for(String key:new String[]{"Table","List","ComboBox","TextField","PasswordField","TextArea"}) {
                UIManager.put(key+".selectionBackground",new javax.swing.plaf.ColorUIResource(ACCENT));
                UIManager.put(key+".selectionForeground",new javax.swing.plaf.ColorUIResource(Color.WHITE));
            }
            UIManager.put("TabbedPane.unselectedBackground",BG);
            UIManager.put("TabbedPane.selected",WHITE);
            UIManager.put("ProgressBar.selectionForeground",d ? NAVY : Color.WHITE);
            UIManager.put("ProgressBar.selectionBackground",INK);
            UIManager.put("Table.focusCellForeground",INK);
            UIManager.put("ScrollPane.background",BG);
            UIManager.put("Viewport.background",WHITE);
            UIManager.put("TabbedPane.contentAreaColor",WHITE);
            UIManager.put("OptionPane.messageForeground",INK);
            UIManager.put("TextField.caretForeground",INK);
            UIManager.put("Button.margin",new javax.swing.plaf.InsetsUIResource(4,9,4,9));
            UIManager.put("TableHeader.cellBorder",BorderFactory.createEmptyBorder(5,4,5,4));
        }
        UIManager.put("defaultFont",new Font("Segoe UI",Font.PLAIN,13));
        UIManager.put("Button.arc",8);UIManager.put("Component.arc",8);
        UIManager.put("TextComponent.arc",8);UIManager.put("Component.focusWidth",1);
        UIManager.put("Table.rowHeight",29);
    }
    // Existing Swing components keep their state; theme changes only presentation.
    static void toggle(Window window){
        Color[] before={BG,WHITE,INK,MUTED,LINE,GREEN,AMBER,RED,BLUE};
        boolean next=!dark;install(next);
        Color[] after={BG,WHITE,INK,MUTED,LINE,GREEN,AMBER,RED,BLUE};
        Map<Color,Color> map=new HashMap<>();
        for(int i=0;i<before.length;i++)map.put(before[i],after[i]);
        recolor(window,map,before[1]);
        SwingUtilities.updateComponentTreeUI(window);
        window.invalidate();window.validate();window.repaint();
        try{Preferences.userNodeForPackage(UiTheme.class).putBoolean("dark",next);}catch(RuntimeException ignored){}
    }
    private static void recolor(Component c,Map<Color,Color> map,Color oldSurface){
        Color b=c.getBackground(),f=c.getForeground();
        if(b!=null&&map.containsKey(b)&&!(b instanceof javax.swing.plaf.UIResource))c.setBackground(map.get(b));
        if(f!=null&&map.containsKey(f)&&!f.equals(Color.WHITE)&&!(f instanceof javax.swing.plaf.UIResource))c.setForeground(map.get(f));
        if(c instanceof JComponent jc){
            var border=jc.getBorder();
            if(border instanceof javax.swing.border.LineBorder lb&&map.containsKey(lb.getLineColor()))jc.setBorder(BorderFactory.createLineBorder(map.get(lb.getLineColor()),lb.getThickness()));
            else if(border instanceof javax.swing.border.CompoundBorder cb&&cb.getOutsideBorder() instanceof javax.swing.border.LineBorder lb&&map.containsKey(lb.getLineColor()))
                jc.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(map.get(lb.getLineColor()),lb.getThickness()),cb.getInsideBorder()));
        }
        if(c instanceof Container p)for(Component child:p.getComponents())recolor(child,map,oldSurface);
    }
    static JPanel surface(LayoutManager layout) {
        JPanel p=new JPanel(layout);p.setBackground(WHITE);p.setBorder(BorderFactory.createLineBorder(LINE));return p;
    }
    static JLabel label(String text,int size,int style,Color color){
        JLabel l=new JLabel(text);l.setFont(l.getFont().deriveFont(style,(float)size));l.setForeground(color);return l;
    }
    static JLabel title(String text){return label(text,16,Font.BOLD,INK);}
    static JButton primary(String text){
        JButton b=new JButton(text);b.setBackground(ACCENT);b.setForeground(Color.WHITE);
        b.setFont(b.getFont().deriveFont(Font.BOLD));b.setFocusPainted(false);return b;
    }
    static Color loadColor(int size,int capacity){
        if(size<=0)return MUTED;if(size>=capacity)return RED;if(size>=capacity*.8)return AMBER;return GREEN;
    }
}
