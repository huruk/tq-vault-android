package local.tq.catalog;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.util.Log;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.zip.*;

/** Reads matching skill artwork from the user's installed game. */
final class SkillIcons {
    private static Map<String,Bitmap> cached;
    static synchronized Map<String,Bitmap> load(Context context){
        if(cached!=null)return cached;
        Map<String,Bitmap> icons=new HashMap<>();
        try{
            ApplicationInfo info=context.getPackageManager().getApplicationInfo(InstalledGame.GAME,0);
            List<String> paths=new ArrayList<>();if(info.splitSourceDirs!=null)Collections.addAll(paths,info.splitSourceDirs);paths.add(info.sourceDir);
            byte[] arc=GameCatalog.asset(paths,"ui.arc",32<<20);
            ByteBuffer b=ByteBuffer.wrap(arc).order(ByteOrder.LITTLE_ENDIAN);
            int count=b.getInt(8), parts=b.getInt(16),names=b.getInt(20),start=b.getInt(24);
            long table=(long)start+parts+names;
            if(count<0||count>100000||start<0||parts<0||names<0||table+(long)count*44>arc.length)throw new IOException("Invalid UI archive");
            for(int i=0;i<count;i++){
                int entry=(int)table+i*44, nameOffset=b.getInt(entry+40), nameLen=b.getInt(entry+36);
                long namePos=(long)start+parts+nameOffset;
                if(nameOffset<0||nameLen<0||namePos+nameLen>table)continue;
                String path=new String(arc,(int)namePos,nameLen,java.nio.charset.StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT);
                if(!path.startsWith("skillbuttons/")||!path.endsWith("up.tex"))continue;
                String key=normalize(path.substring(13,path.length()-6));
                int offset=b.getInt(entry+4),size=b.getInt(entry+8),raw=b.getInt(entry+12),chunks=b.getInt(entry+28);
                if(offset<0||size<1||raw<64||raw>2_000_000||chunks!=1||(long)offset+size>arc.length)continue;
                byte[] tex;
                if(size==raw)tex=Arrays.copyOfRange(arc,offset,offset+size);
                else try(InputStream in=new InflaterInputStream(new ByteArrayInputStream(arc,offset,size));ByteArrayOutputStream out=new ByteArrayOutputStream(raw)){
                    byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){out.write(buf,0,n);if(out.size()>raw)throw new IOException("Invalid texture");}tex=out.toByteArray();
                }
                Bitmap image=decode(tex);if(image!=null)icons.putIfAbsent(key,image);
            }
        }catch(Exception e){Log.w("LedgerIcons","Unable to load skill artwork",e);}
        cached=icons;return cached;
    }
    static String normalize(String text){return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]","");}
    static Bitmap decode(byte[] tex){
        if(tex.length<64)return null;
        ByteBuffer b=ByteBuffer.wrap(tex).order(ByteOrder.LITTLE_ENDIAN);
        if(b.getInt(0)!=0x03584554||b.getInt(12)!=0x03525650||b.getInt(20)!=0x61626772||b.getInt(24)!=0x08080808)return null;
        int h=b.getInt(36),w=b.getInt(40),metadata=b.getInt(60);long begin=64L+metadata;
        if(w<1||w>1024||h<1||h>1024||metadata<0||begin+(long)w*h*4>tex.length)return null;
        int[] pixels=new int[w*h];int p=(int)begin;
        for(int i=0;i<pixels.length;i++){int r=tex[p++]&255,g=tex[p++]&255,blue=tex[p++]&255,a=tex[p++]&255;pixels[i]=(a<<24)|(r<<16)|(g<<8)|blue;}
        return Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);
    }
}
