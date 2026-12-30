package com.kargo.ui;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** İnternetsiz paket için Code 128-B ve QR 12-L (UTF-8, ECI 26). */
final class OfflineLabel {
    private OfflineLabel() {}

    // Code 128 sembol genişlikleri. Her sayı çubuk veya boşluğun modül sayısıdır.
    private static final String[] PATTERNS = (
        "212222 222122 222221 121223 121322 131222 122213 122312 132212 221213 221312 231212 "+
        "112232 122132 122231 113222 123122 123221 223211 221132 221231 213212 223112 312131 "+
        "311222 321122 321221 312212 322112 322211 212123 212321 232121 111323 131123 131321 "+
        "112313 132113 132311 211313 231113 231311 112133 112331 132131 113123 113321 133121 "+
        "313121 211331 231131 213113 213311 213131 311123 311321 331121 312113 312311 332111 "+
        "314111 221411 431111 111224 111422 121124 121421 141122 141221 112214 112412 122114 "+
        "122411 142112 142211 241211 221114 413111 241112 134111 111242 121142 121241 114212 "+
        "124112 124211 411212 421112 421211 212141 214121 412121 111143 111341 131141 114113 "+
        "114311 411113 411311 113141 114131 311141 411131 211412 211214 211232 2331112").split(" ");

    static boolean[][] code128(String data) {
        int[] codes = new int[data.length()+3];
        int check = codes[0] = 104;
        for (int i=0;i<data.length();i++) {
            codes[i+1]=data.charAt(i)-32;
            check+=(i+1)*codes[i+1];
        }
        codes[codes.length-2]=check%103;
        codes[codes.length-1]=106;
        int modules=11*codes.length+2+24;
        int scale=Math.max(2,620/modules);
        boolean[] row=new boolean[modules*scale];
        int x=12*scale;
        for(int symbol:codes) {
            String pattern=PATTERNS[symbol];
            for(int j=0;j<pattern.length();j++) {
                int next=x+(pattern.charAt(j)-'0')*scale;
                if(j%2==0)Arrays.fill(row,x,next,true);
                x=next;
            }
        }
        boolean[][] bars=new boolean[115][];
        Arrays.fill(bars,row);
        return bars;
    }

    static boolean[][] qr(String text) {
        return new QR().draw(text.getBytes(StandardCharsets.UTF_8));
    }

    /** Sabit boyut, tek bayt modu ve maske 0. Giriş formu en çok 100 UTF-16 birimi alır. */
    private static final class QR {
        static final int N=65;
        final boolean[][] fixed=new boolean[N][N];
        final boolean[][] dark=new boolean[N][N];

        void put(int x,int y,boolean color) {
            if(x<0||x>=N||y<0||y>=N)return;
            fixed[y][x]=true;
            dark[y][x]=color;
        }

        void marker(int cx,int cy,boolean large) {
            int radius=large?4:2;
            for(int y=-radius;y<=radius;y++)for(int x=-radius;x<=radius;x++){
                int d=Math.max(Math.abs(x),Math.abs(y));
                put(cx+x,cy+y,large ? d==3||d<=1 : d!=1);
            }
        }

        void layout() {
            for(int i=0;i<N;i++){put(6,i,i%2==0);put(i,6,i%2==0);}
            marker(3,3,true);marker(N-4,3,true);marker(3,N-4,true);
            int[] pos={6,32,58};
            for(int x:pos)for(int y:pos)
                if(!((x==6 && y!=32)||(y==6 && x==58)))marker(x,y,false);
            int version=12<<12;
            int rem=version;
            for(int i=17;i>=12;i--)if((rem&(1<<i))!=0)rem^=0x1F25<<(i-12);
            for(int i=0;i<18;i++) {
                boolean bit=(((version|rem)>>>i)&1)!=0;
                put(N-11+i%3,i/3,bit);put(i/3,N-11+i%3,bit);
            }
            int format=0x77C4; // düzeltme düzeyi L ve maske 0
            for(int i=0;i<15;i++) {
                boolean bit=((format>>>i)&1)!=0;
                if(i<8)put(8,i<6?i:i+1,bit);else put(i==8?7:14-i,8,bit);
                if(i<8)put(N-1-i,8,bit);else put(8,N-15+i,bit);
            }
            put(8,N-8,true);
        }

        static int product(int a,int b) {
            int value=0;
            while(b>0){
                if((b&1)!=0)value^=a;
                a<<=1;
                if(a>=256)a^=0x11D;
                b>>>=1;
            }
            return value;
        }

        static int[] parity(int[] block) {
            int[] generator=new int[25];
            generator[0]=1;
            int root=1;
            for(int i=1;i<=24;i++){
                for(int j=i;j>0;j--)generator[j]^=product(root,generator[j-1]);
                root=product(root,2);
            }
            int[] work=Arrays.copyOf(block,block.length+24);
            for(int i=0;i<block.length;i++){
                int factor=work[i];
                for(int j=0;j<=24;j++)work[i+j]^=product(factor,generator[j]);
            }
            return Arrays.copyOfRange(work,block.length,work.length);
        }

        static int[] encode(byte[] utf) {
            if(utf.length>365)throw new IllegalArgumentException("QR verisi çok uzun.");
            int[] data=new int[370];
            data[0]=0x71; data[1]=0xA4;
            data[2]=utf.length>>>8; data[3]=utf.length&255;
            int n=4;
            for(byte b:utf)data[n++]=b&255;
            data[n++]=0;
            for(int i=n;i<data.length;i++)data[i]=(i-n)%2==0?236:17;
            int[][] blocks=new int[4][],ecc=new int[4][];
            int cursor=0;
            for(int i=0;i<4;i++) {
                int len=i<2?92:93;
                blocks[i]=Arrays.copyOfRange(data,cursor,cursor+len);
                cursor+=len;ecc[i]=parity(blocks[i]);
            }
            int[] out=new int[466];
            int offset=0;
            for(int j=0;j<93;j++)for(var block:blocks)if(j<block.length)out[offset++]=block[j];
            for(int j=0;j<24;j++)for(var block:ecc)out[offset++]=block[j];
            return out;
        }

        boolean[][] draw(byte[] utf) {
            layout();
            int[] bytes=encode(utf);
            int index=0;
            boolean upward=true;
            for(int right=N-1;right>=1;right-=2) {
                if(right==6)right--;
                for(int i=0;i<N;i++)for(int x=right;x>=right-1;x--) {
                    int y=upward?N-1-i:i;
                    if(fixed[y][x])continue;
                    boolean bit=((bytes[index/8]>>>(7-index%8))&1)==1;
                    dark[y][x]=bit^((x+y)%2==0);
                    index++;
                }
                upward=!upward;
            }
            int size=(N+8)*3;
            boolean[][] pixels=new boolean[size][size];
            for(int y=12;y<size-12;y++)for(int x=12;x<size-12;x++)
                pixels[y][x]=dark[y/3-4][x/3-4];
            return pixels;
        }
    }
}
