package com.kargo.ui;

import com.kargo.storage.*;
import com.kargo.service.GroupDemo;
import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.nio.file.Path;

public final class SwingMain {
    private SwingMain(){}
    public static void main(String[] args){
        if (java.util.List.of(args).contains("--check")) { GroupDemo.check(); return; }
        boolean demo = java.util.List.of(args).contains("--demo");
        SwingUtilities.invokeLater(()->{
            UiTheme.install(UiTheme.savedDark());
            ArchiveStore base=null;CargoStore store=null;V3Console panel=null;
            try{
                Path location=demo ? GroupDemo.scratch() : Path.of(System.getProperty("user.home"),"kargo-merkezi-data");
                JsonArchiveStore json=new JsonArchiveStore(location);
                base=json;
                if(!demo && !AdminAccess.initialize(null,base)){base.close();return;}
                store=new JsonCargoStore(json);
                V3Login.Session session=demo ? new V3Login.Session("demo",true) : V3Login.request(store);
                if(session==null){base.close();return;}
                long shift=store.startShift(session.username(),session.admin()?"Yönetici":"Operatör");
                if(demo) GroupDemo.seed(store);
                JFrame frame=new JFrame("Otomatik Kargo Ayrıştırma Merkezi   •   Grup 11"+(demo?"   /   Geçici demo":""));frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
                final ArchiveStore db=base;final CargoStore ws=store;
                Runnable close=()->frame.dispatchEvent(new WindowEvent(frame,WindowEvent.WINDOW_CLOSING));
                panel=new V3Console(store,session,shift,close);
                final V3Console console=panel;
                frame.setContentPane(console);
                if(demo) console.startDemo();
                frame.addWindowListener(new WindowAdapter(){@Override public void windowClosing(WindowEvent e){
                    console.stop();
                    try{ws.closeShift();}
                    catch(RuntimeException ex){V3Ui.dialog(frame,ex);}
                    finally{db.close();frame.dispose();}
                }});
                Rectangle r=GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
                frame.setMinimumSize(new Dimension(Math.min(1080,r.width),Math.min(690,r.height)));frame.setSize(Math.min(1420,r.width-24),Math.min(880,r.height-24));frame.setLocationRelativeTo(null);frame.setVisible(true);
            }catch(RuntimeException|LinkageError ex){
                if(panel!=null)panel.stop();
                if(store!=null)try{store.closeShift();}catch(RuntimeException ignored){}
                if(base!=null)base.close();
                JOptionPane.showMessageDialog(null,ex.getMessage(),"Başlatma hatası",JOptionPane.ERROR_MESSAGE);
            }
        });
    }
}
