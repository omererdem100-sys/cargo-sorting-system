package com.kargo.ui;

import com.kargo.storage.ArchiveStore;
import com.kargo.storage.StorageException;
import javax.swing.*;
import java.awt.*;
import java.util.Arrays;

final class AdminAccess {
    private AdminAccess() {}

    static boolean initialize(Component owner, ArchiveStore store) {
        if (store.hasAdministrator()) return true;
        while (true) {
            JTextField name = new JTextField("admin", 20);
            JPasswordField password = new JPasswordField(20);
            JPasswordField confirm = new JPasswordField(20);
            JPanel fields = form();
            fields.add(new JLabel("İlk kullanım: yerel yönetici hesabı oluşturun."));
            fields.add(new JLabel("Kullanıcı adı")); fields.add(name);
            fields.add(new JLabel("Parola (en az 10 karakter)")); fields.add(password);
            fields.add(new JLabel("Parola tekrar")); fields.add(confirm);
            int result = JOptionPane.showConfirmDialog(owner, fields, "Yönetici hesabı oluştur",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            char[] p = password.getPassword(), c = confirm.getPassword();
            try {
                if (result != JOptionPane.OK_OPTION) return false;
                if (!Arrays.equals(p,c)) {
                    JOptionPane.showMessageDialog(owner,"Parolalar eşleşmiyor.","Hesap",JOptionPane.WARNING_MESSAGE);
                    continue;
                }
                store.createAdministrator(name.getText(),p);
                return true;
            } catch (IllegalArgumentException ex) {
                JOptionPane.showMessageDialog(owner,ex.getMessage(),"Hesap oluşturulamadı",JOptionPane.WARNING_MESSAGE);
            } finally {
                Arrays.fill(p,'\0'); Arrays.fill(c,'\0'); password.setText(""); confirm.setText("");
            }
        }
    }

    static void open(Component owner, ArchiveStore store) {
        try {
            String username = login(owner,store);
            if (username == null) return;
            store.audit("Yönetici girişi",username);
            try { new AdminDialog(SwingUtilities.getWindowAncestor(owner),store,username).setVisible(true); }
            finally { store.audit("Yönetici çıkışı",username); }
        } catch (StorageException ex) {
            JOptionPane.showMessageDialog(owner,ex.getMessage(),"Kayıt hatası",JOptionPane.ERROR_MESSAGE);
        }
    }

    private static String login(Component owner, ArchiveStore store) {
        for (int i=0;i<3;i++) {
            JTextField name = new JTextField(20);
            JPasswordField password = new JPasswordField(20);
            JPanel fields=form();
            fields.add(new JLabel("Kullanıcı adı")); fields.add(name);
            fields.add(new JLabel("Parola")); fields.add(password);
            int result=JOptionPane.showConfirmDialog(owner,fields,"Yönetici girişi",
                    JOptionPane.OK_CANCEL_OPTION,JOptionPane.PLAIN_MESSAGE);
            char[] chars=password.getPassword();
            try {
                if (result != JOptionPane.OK_OPTION) return null;
                if (store.authenticate(name.getText(),chars)) return name.getText().strip();
                JOptionPane.showMessageDialog(owner,"Kullanıcı adı veya parola yanlış.","Giriş başarısız",JOptionPane.WARNING_MESSAGE);
            } finally { Arrays.fill(chars,'\0'); password.setText(""); }
        }
        return null;
    }

    static void changePassword(Component owner, ArchiveStore store, String username) {
        JPasswordField old = new JPasswordField(20);
        JPasswordField next = new JPasswordField(20);
        JPasswordField confirmation = new JPasswordField(20);
        JPanel fields=form();
        fields.add(new JLabel("Mevcut parola")); fields.add(old);
        fields.add(new JLabel("Yeni parola (en az 10 karakter)")); fields.add(next);
        fields.add(new JLabel("Yeni parola tekrar")); fields.add(confirmation);
        int ans=JOptionPane.showConfirmDialog(owner,fields,"Parola değiştir",JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE);
        char[] a=old.getPassword(), b=next.getPassword(), c=confirmation.getPassword();
        try {
            if(ans != JOptionPane.OK_OPTION) return;
            if(!Arrays.equals(b,c)) throw new IllegalArgumentException("Yeni parolalar eşleşmiyor.");
            if(!store.changePassword(username,a,b)) throw new IllegalArgumentException("Mevcut parola doğru değil.");
            JOptionPane.showMessageDialog(owner,"Parola güncellendi.");
        } catch (IllegalArgumentException | StorageException ex) {
            JOptionPane.showMessageDialog(owner,ex.getMessage(),"Parola değiştirilemedi",JOptionPane.WARNING_MESSAGE);
        } finally {
            Arrays.fill(a,'\0'); Arrays.fill(b,'\0'); Arrays.fill(c,'\0');
            old.setText(""); next.setText(""); confirmation.setText("");
        }
    }

    private static JPanel form() {
        JPanel p=new JPanel(new GridLayout(0,1,0,5));
        p.setBorder(BorderFactory.createEmptyBorder(5,5,5,5));
        return p;
    }
}
