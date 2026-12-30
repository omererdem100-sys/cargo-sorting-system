package com.kargo.ui;

import com.kargo.storage.CargoStore;
import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;

final class BarcodeLabel {
    static BufferedImage create(CargoStore.Tracking tracking){
        String data=tracking.barcode();boolean qr=!data.matches("[\\x20-\\x7E]{1,80}");
        boolean[][] matrix=qr?OfflineLabel.qr(data):OfflineLabel.code128(data);
        int canvasWidth=Math.max(680,matrix[0].length+48);
        BufferedImage out=new BufferedImage(canvasWidth,360,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=out.createGraphics();g.setColor(Color.WHITE);g.fillRect(0,0,canvasWidth,360);g.setColor(Color.BLACK);
        g.setFont(new Font("SansSerif",Font.BOLD,24));g.drawString("AKTARMA MERKEZİ",24,34);
        g.setFont(new Font("SansSerif",Font.PLAIN,18));g.drawString("Varış: "+tracking.city(),24,62);
        int x=(canvasWidth-matrix[0].length)/2,y=78;
        for(int j=0;j<matrix.length;j++)for(int i=0;i<matrix[0].length;i++)if(matrix[j][i])out.setRGB(x+i,y+j,0xff000000);
        g.setFont(new Font("Monospaced",Font.BOLD,16));
        String shown=data.length()>60?data.substring(0,57)+"...":data;g.drawString(shown,24,315);
        g.setFont(new Font("SansSerif",Font.PLAIN,13));g.drawString(qr?"QR kod": "CODE 128",24,339);g.dispose();return out;
    }
    static void save(Component owner,CargoStore.Tracking item){
        try{
            BufferedImage image=create(item);JFileChooser f=new JFileChooser();f.setSelectedFile(new java.io.File("kargo-etiket.png"));
            if(f.showSaveDialog(owner)!=JFileChooser.APPROVE_OPTION)return;
            Path p=f.getSelectedFile().toPath();if(!p.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".png"))p=p.resolveSibling(p.getFileName()+".png");
            if(Files.exists(p)&&JOptionPane.showConfirmDialog(owner,"Dosya üzerine yazılsın mı?","Etiket",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return;
            ImageIO.write(image,"png",p.toFile());JOptionPane.showMessageDialog(owner,"Etiket kaydedildi: "+p);
        }catch(IOException|IllegalArgumentException e){V3Ui.dialog(owner,e);}
    }
}
