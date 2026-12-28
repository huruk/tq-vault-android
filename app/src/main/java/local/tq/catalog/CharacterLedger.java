package local.tq.catalog;
import java.util.*;
import java.util.regex.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

final class CharacterLedger {
    static final String[] NAMES={"Warfare","Defense","Hunting","Rogue","Earth","Storm","Nature","Spirit","Dream","Rune","Neidan"};
    static String mastery(String path){
        String p=path.toLowerCase(Locale.ROOT).replace('/','\\');
        if(p.matches(".*\\\\skills\\\\warfare\\\\warfaremastery\\.dbr"))return "Warfare";
        if(p.endsWith("\\defensive\\defensivemastery.dbr"))return "Defense";
        if(p.endsWith("\\hunting\\huntingmastery.dbr"))return "Hunting";
        if(p.endsWith("\\stealth\\stealthmastery.dbr"))return "Rogue";
        if(p.endsWith("\\earth\\earthmastery.dbr"))return "Earth";
        if(p.endsWith("\\storm\\stormmastery.dbr"))return "Storm";
        if(p.endsWith("\\nature\\naturemastery.dbr"))return "Nature";
        if(p.endsWith("\\spirit\\spiritmastery.dbr"))return "Spirit";
        if(p.endsWith("\\dream\\dreammastery.dbr"))return "Dream";
        if(p.endsWith("\\runemaster\\runemaster_mastery.dbr"))return "Rune";
        if(p.endsWith("\\neidan\\neidanmastery.dbr"))return "Neidan";
        return "";
    }
    static JSONObject parse(String name,byte[] data)throws Exception{
        String text=new String(data,StandardCharsets.ISO_8859_1);
        ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int level=0; Matcher lm=Pattern.compile("playerLevel").matcher(text);
        if(lm.find()&&lm.start()>=4&&b.getInt(lm.start()-4)==11&&lm.end()+4<=data.length){
            int n=b.getInt(lm.end()); if(n>0&&n<1000)level=n;
        }
        JSONObject skillLevels=new JSONObject();
        Set<String> found=new TreeSet<>(); Matcher m=Pattern.compile("skillName").matcher(text);
        while(m.find()){
            if(m.start()<4||b.getInt(m.start()-4)!=9||m.end()+4>data.length)continue;
            int n=b.getInt(m.end()); int start=m.end()+4;
            if(n<1||n>512||start+n+4>data.length)continue;
            String path=new String(data,start,n,StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT).replace('/','\\');
            String mastery=mastery(path);
            b.position(start+n);
            try { SaveReader.expect(b,"skillLevel"); int points=b.getInt();
                if(points>0&&points<1000){skillLevels.put(path,points);if(!mastery.isEmpty())found.add(mastery);}
            }
            catch(Exception ignored){}
        }
        return new JSONObject().put("name",name).put("level",level).put("masteries",new JSONArray(found)).put("skills",skillLevels);
    }
}
