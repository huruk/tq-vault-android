package local.tq.catalog;

import java.util.*;
import java.util.regex.*;
import java.util.zip.GZIPInputStream;
import java.nio.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.io.*;
import org.json.*;

final class SaveReader {
    static class Invalid extends IOException {Invalid(String s){super(s);}}
    static final Pattern MARKERS=Pattern.compile("tempBool|equipmentCtrlIOStreamVersion|baseName");
    static final String[] SOURCES={"Base","Prefix","Suffix","Relic","Completion","Second relic","Second completion"};
    static String string(ByteBuffer b)throws Invalid{
        int n=b.getInt();
        if(n<0 || n>4096 || n>b.remaining())throw new Invalid("Unexpected save format");
        byte[] bytes=new byte[n];b.get(bytes);
        return new String(bytes,StandardCharsets.ISO_8859_1);
    }
    static void expect(ByteBuffer b,String key)throws Invalid{
        if(!key.equals(string(b)))throw new Invalid("Unexpected save field. Previous inventory retained.");
    }
    static String id(ByteBuffer b,String field)throws Invalid{
        expect(b,field);
        return string(b).toLowerCase(Locale.ROOT).replace('/','\\');
    }
    static class Item {
        String hero,bag;
        int first,second,qty=1;
        String[] ids=new String[7];
    }
    final Set<String> wanted=new HashSet<>();
    final List<Item> items=new ArrayList<>();
    final Map<String,JSONArray> records=new HashMap<>();
    int characters=0;
    final JSONArray characterDetails=new JSONArray();
    void parse(byte[] data)throws Exception{
        String text=new String(data,StandardCharsets.ISO_8859_1);
        ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int pos=text.indexOf("myPlayerName");
        if(pos<0||!text.contains("numberOfSacks")||!text.contains("equipmentCtrlIOStreamVersion"))
            throw new Invalid("Incomplete character save");
        b.position(pos+12);
        int n=b.getInt();
        if(n<1||n>256)throw new Invalid("Invalid character name");
        String hero=new String(data,b.position(),4*n,"UTF-32LE").replace("\0","");
        characterDetails.put(CharacterLedger.parse(hero,data));
        int bag=0;
        Matcher marker=MARKERS.matcher(text);
        while(marker.find()){
            if(marker.start()<4||b.getInt(marker.start()-4)!=marker.group().length())continue;
            if(marker.group().equals("tempBool")){bag++;continue;}
            if(marker.group().startsWith("equipment")){bag=0;continue;}
            b.position(marker.start()-4);
            Item item=new Item();
            item.hero=hero;item.bag=bag==0?"Equipped":"Bag "+bag;
            item.ids[0]=id(b,"baseName");
            if(item.ids[0].isEmpty())continue;
            item.ids[1]=id(b,"prefixName");item.ids[2]=id(b,"suffixName");
            item.ids[3]=id(b,"relicName");item.ids[4]=id(b,"relicBonus");
            expect(b,"seed");b.getInt();expect(b,"var1");item.first=Math.max(1,b.getInt());
            item.ids[5]=id(b,"relicName2");item.ids[6]=id(b,"relicBonus2");
            expect(b,"var2");item.second=Math.max(1,b.getInt());
            Collections.addAll(wanted,item.ids);
            items.add(item);
        }
        characters++;
    }
    void read(byte[] dump)throws Exception{
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(dump));
        for(;;){
            StringBuilder s=new StringBuilder();
            int c;
            while((c=in.read())!='\n'){
                if(c<0||s.length()>10)throw new Invalid("Incomplete transfer. Save and exit the game first.");
                s.append((char)c);
            }
            if(s.toString().equals("END"))break;
            int n=Integer.parseInt(s.toString());
            if(n<1||n>8388608)throw new Invalid("Unexpected save length");
            byte[] data=new byte[n];in.readFully(data);
            parse(data);
        }
        if(items.isEmpty()||in.available()!=0)throw new Invalid("No valid inventory received");
    }
    JSONArray build(File cache)throws Exception{
        if(!cache.exists())throw new Invalid("Reopen Ledger to initialize the game database.");
        try(BufferedReader in=new BufferedReader(new InputStreamReader(new GZIPInputStream(new FileInputStream(cache)),"UTF-8"))){
            String line;
            while((line=in.readLine())!=null){
                int tab=line.indexOf('\t');
                String k=line.substring(0,tab);
                if(wanted.contains(k))records.put(k,new JSONArray(line.substring(tab+1)));
            }
        }
        wanted.remove("");
        if(!records.keySet().containsAll(wanted))throw new Invalid("Unknown game records. Previous inventory retained.");
        Map<List<String>,Item> groups=new LinkedHashMap<>();
        for(Item it:items){
            String cls=records.get(it.ids[0]).getString(1);
            if(it.ids[3].isEmpty()&&!cls.equals("ItemCharm")&&!cls.equals("ItemRelic"))it.first=1;
            if(it.ids[5].isEmpty())it.second=1;
            List<String> key=new ArrayList<>(Arrays.asList(it.ids));
            Collections.addAll(key,it.hero,it.bag,""+it.first,""+it.second);
            Item prior=groups.putIfAbsent(key,it);
            if(prior!=null)prior.qty++;
        }
        Map<List<String>,Integer> ids=new HashMap<>();
        Map<Integer,Integer> totals=new HashMap<>();
        List<JSONArray> result=new ArrayList<>();
        for(Item it:groups.values()){
            JSONObject sections=new JSONObject();
            String[] names={"","","","","","",""};
            JSONArray base=records.get(it.ids[0]);
            String quality=base.getString(2);
            int required=0,attributes=0;
            for(int j=0;j<7;j++){
                if(it.ids[j].isEmpty())continue;
                JSONArray record=records.get(it.ids[j]);
                names[j]=record.getString(0);
                if(j<=2)attributes+=record.optInt(4);
                if((j==1||j==2)&&record.getString(2).equals("Rare")&&Arrays.asList("Common","Normal","Magical","").contains(quality))quality="Rare";
                int level=j==0||j==3?it.first:j==5?it.second:1;
                JSONArray levels=record.getJSONArray(3);
                JSONArray info=levels.getJSONArray(Math.min(level,levels.length())-1);
                required=Math.max(required,info.getInt(0));
                JSONArray lines=info.getJSONArray(1);
                String source=SOURCES[j]+(j==4||j==6?"":" · "+names[j]);
                if(lines.length()>0)sections.put(source,lines);
                JSONArray effects=info.optJSONArray(3);
                if(effects!=null&&effects.length()>0)sections.put("Granted skill effects ? "+source,effects);
                JSONArray pets=info.optJSONArray(2);
                if(pets!=null&&pets.length()>0)sections.put("Bonus to All Pets · "+source,pets);
            }
            int derived=Requirements.derived(base,attributes);
            boolean calculated=derived>required;
            required=Math.max(derived,required);
            List<String> identity=Arrays.asList(it.ids).subList(0,3);
            int index=ids.computeIfAbsent(identity,k->ids.size());
            totals.merge(index,it.qty,Integer::sum);
            String title=(names[1]+" "+names[0]+" "+names[2]).trim();
            String sockets=names[3]+(!names[3].isEmpty()&&!names[5].isEmpty()?" / ":"")+names[5];
            result.add(new JSONArray().put(title).put(it.hero).put(it.bag).put(it.qty).put(quality)
                .put(base.getString(1)).put(sockets).put(it.ids[0]).put(sections).put(0).put(index).put(required).put(it.first).put(calculated));
        }
        result.sort(Comparator.comparing((JSONArray r)->r.optString(0).toLowerCase(Locale.ROOT)).thenComparing(r->r.optString(1)).thenComparing(r->r.optString(2)));
        JSONArray out=new JSONArray();
        for(JSONArray row:result)out.put(row.put(9,totals.get(row.getInt(10))));
        return out;
    }
    static String refresh(File dir,File catalog,byte[] dump)throws Exception{
        SaveReader reader=new SaveReader();
        reader.read(dump);
        JSONArray rows=reader.build(new File(catalog,"records.gz"));
        Path file=new File(dir,"items.json").toPath();
        JSONObject book=new JSONObject(new String(Files.readAllBytes(new File(catalog,"book.json").toPath()),StandardCharsets.UTF_8));
        book.put("items",rows);
        book.put("characters",reader.characterDetails);
        Path tmp=file.resolveSibling("wireless.tmp");
        Files.write(tmp,book.toString().getBytes(StandardCharsets.UTF_8));
        Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        return reader.characters+" characters · "+reader.items.size()+" items via wireless ADB";
    }
}
