package com.kargo.ui;

import com.kargo.storage.CargoStore;
import javax.swing.*;
import java.awt.*;
import java.util.Arrays;

final class V3Login {
    record Session(String username,boolean admin){}
    static Session request(CargoStore store){
        JDialog dialog=new JDialog((Frame)null,"Kargo Aktarma Merkezi",true);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        JPanel root=new JPanel(new BorderLayout());root.setBackground(UiTheme.WHITE);
        JPanel side=new JPanel(){
            @Override protected void paintComponent(Graphics graphics){
                super.paintComponent(graphics);
                Graphics2D g=(Graphics2D)graphics.create();g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new Color(18,41,59));g.fillRect(0,0,getWidth(),getHeight());
                g.setColor(new Color(40,65,82));for(int x=10;x<getWidth();x+=20)g.drawLine(x,0,x,getHeight());
                int y=getHeight()-130;
                g.setColor(new Color(79,104,119));g.fillRoundRect(20,y,getWidth()-40,45,8,8);
                g.setColor(new Color(139,165,181));for(int x=24;x<getWidth()-24;x+=13)g.drawLine(x,y+4,x,y+40);
                WorkflowDiagram.carton(g,35,y-20,49,44);WorkflowDiagram.carton(g,102,y-31,58,55);WorkflowDiagram.carton(g,178,y-15,45,39);
                g.setColor(Color.WHITE);g.setFont(new Font("Segoe UI",Font.BOLD,26));g.drawString("Kargo",24,64);g.drawString("Aktarma Merkezi",24,98);
                g.setColor(new Color(173,203,217));g.setFont(new Font("Segoe UI",Font.PLAIN,13));g.drawString("Operasyon ve sevkiyat sistemi",24,126);g.dispose();
            }
        };
        side.setPreferredSize(new Dimension(285,320));root.add(side,BorderLayout.WEST);
        JTextField name=new JTextField("admin",20);JPasswordField pass=new JPasswordField(20);
        JComboBox<String> role=new JComboBox<>(new String[]{"Yönetici","Operatör"});
        JPanel form=new JPanel();form.setLayout(new BoxLayout(form,BoxLayout.Y_AXIS));form.setOpaque(false);form.setBorder(BorderFactory.createEmptyBorder(25,24,22,24));
        JLabel title=UiTheme.label("Oturum aç",24,Font.BOLD,UiTheme.INK);title.setAlignmentX(Component.LEFT_ALIGNMENT);form.add(title);form.add(Box.createVerticalStrut(18));
        for(JPanel field:new JPanel[]{V3Ui.field("Yetki",role),V3Ui.field("Kullanıcı adı",name),V3Ui.field("Parola",pass)}){field.setAlignmentX(Component.LEFT_ALIGNMENT);field.setMaximumSize(new Dimension(Integer.MAX_VALUE,51));form.add(field);form.add(Box.createVerticalStrut(8));}
        JLabel error=UiTheme.label(" ",12,Font.PLAIN,UiTheme.RED);error.setAlignmentX(Component.LEFT_ALIGNMENT);form.add(error);form.add(Box.createVerticalStrut(8));
        JButton login=UiTheme.primary("Giriş yap");login.setAlignmentX(Component.LEFT_ALIGNMENT);login.setMaximumSize(new Dimension(Integer.MAX_VALUE,36));form.add(login);root.add(form,BorderLayout.CENTER);
        Session[] result={null};
        login.addActionListener(e->{char[] secret=pass.getPassword();
            try{boolean admin=role.getSelectedIndex()==0;
                if(admin?store.archive().authenticate(name.getText(),secret):store.operatorLogin(name.getText(),secret)){result[0]=new Session(name.getText().strip(),admin);dialog.dispose();}
                else{error.setText("Kullanıcı adı, parola veya yetki hatalı.");pass.requestFocusInWindow();}
            }catch(RuntimeException ex){V3Ui.dialog(dialog,ex);}finally{Arrays.fill(secret,'\0');pass.setText("");}
        });
        dialog.getRootPane().setDefaultButton(login);dialog.setContentPane(root);dialog.pack();dialog.setResizable(false);dialog.setLocationRelativeTo(null);SwingUtilities.invokeLater(pass::requestFocusInWindow);dialog.setVisible(true);return result[0];
    }
}
