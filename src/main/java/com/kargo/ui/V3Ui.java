package com.kargo.ui;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

final class V3Ui {
    private V3Ui(){}
    static String dec(java.math.BigDecimal n) { return n.stripTrailingZeros().toPlainString().replace('.', ','); }
    static String money(java.math.BigDecimal n) {
        return n==null ? "—" : String.format(Locale.forLanguageTag("tr-TR"),"%,.2f TL",n);
    }
    static JTable table(String... cols){
        JTable t=new JTable(new DefaultTableModel(cols,0){@Override public boolean isCellEditable(int r,int c){return false;}});
        t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);t.setRowHeight(28);t.setShowVerticalLines(false);
        t.setGridColor(UiTheme.LINE);t.setFillsViewportHeight(true);t.getTableHeader().setReorderingAllowed(false);
        return t;
    }
    static void rows(JTable table,List<Object[]> data){
        Object old=table.getSelectedRow()<0?null:table.getValueAt(table.getSelectedRow(),0);
        DefaultTableModel m=(DefaultTableModel)table.getModel();m.setRowCount(0);
        int selected=-1;for(Object[] row:data){if(Objects.equals(row[0],old))selected=m.getRowCount();m.addRow(row);}
        if(selected>=0)table.setRowSelectionInterval(selected,selected);
    }
    static JScrollPane scroll(JTable t){JScrollPane s=new JScrollPane(t);s.setColumnHeaderView(t.getTableHeader());return s;}
    static long selectedId(JTable table){int r=table.getSelectedRow();if(r<0)throw new IllegalArgumentException("Önce bir satır seçin.");return ((Number)table.getValueAt(r,0)).longValue();}
    static String time(long ms){return DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()));}
    static void dialog(Component owner,Throwable e){JOptionPane.showMessageDialog(owner,e.getMessage(),"İşlem yapılamadı",JOptionPane.WARNING_MESSAGE);}
    static void run(Component owner,Runnable a){try{a.run();}catch(RuntimeException e){dialog(owner,e);}}
    static JPanel field(String text,JComponent c){JPanel p=new JPanel(new BorderLayout(0,4));p.setOpaque(false);p.add(UiTheme.label(text,12,Font.BOLD,UiTheme.INK),BorderLayout.NORTH);p.add(c,BorderLayout.CENTER);return p;}
    static String escape(String v){String t=v.stripLeading();if(!t.isEmpty()&&"=+-@\t\r".indexOf(t.charAt(0))>=0)v="'"+v;return "\""+v.replace("\"","\"\"")+"\"";}
    static void export(Component owner,String filename,List<String[]> rows){
        JFileChooser chooser=new JFileChooser();chooser.setSelectedFile(new java.io.File(filename));
        if(chooser.showSaveDialog(owner)!=JFileChooser.APPROVE_OPTION)return;
        Path path=chooser.getSelectedFile().toPath();if(!path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".csv"))path=path.resolveSibling(path.getFileName()+".csv");
        if(Files.exists(path)&&JOptionPane.showConfirmDialog(owner,"Dosyanın üzerine yazılsın mı?","CSV",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return;
        try{
            StringBuilder b=new StringBuilder("\uFEFF");
            for(String[] row:rows){for(int i=0;i<row.length;i++){if(i>0)b.append(';');b.append(escape(row[i]));}b.append("\r\n");}
            Files.writeString(path,b.toString(),StandardCharsets.UTF_8);JOptionPane.showMessageDialog(owner,"CSV kaydedildi.");
        }catch(IOException e){dialog(owner,e);}
    }
    static List<String> parseLine(String raw,char separator){
        List<String> out=new ArrayList<>();StringBuilder cell=new StringBuilder();boolean quoted=false;
        for(int i=0;i<raw.length();i++){char c=raw.charAt(i);if(c=='"'){if(quoted&&i+1<raw.length()&&raw.charAt(i+1)=='"'){cell.append('"');i++;}else quoted=!quoted;}
            else if(c==separator&&!quoted){out.add(cell.toString());cell.setLength(0);}else cell.append(c);}
        if(quoted)throw new IllegalArgumentException("Tırnaklı alan kapanmamış.");out.add(cell.toString());return out;
    }
}
