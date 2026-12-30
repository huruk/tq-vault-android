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
    String parse(byte[] data)throws Exception{
        String text=new String(data,StandardCharsets.ISO_8859_1);
        ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int pos=text.indexOf("myPlayerName");
        if(pos<0||!text.contains("numberOfSacks")||!text.contains("equipmentCtrlIOStreamVersion"))
            throw new Invalid("Incomplete character save");
        b.position(pos+12);
        int n=b.getInt();
        if(n<1||n>256)throw new Invalid("Invalid character name");
        String hero=new String(data,b.position(),4*n,"UTF-32LE").replace("\0","");
        JSONObject character=CharacterLedger.parse(hero,data);
        characterDetails.put(character);
        JSONArray attached=new JSONArray();
        character.put("attached",attached);
        int anchor=text.indexOf("modifierPoints");
        if(anchor>=0){
            int start=text.indexOf("temp",anchor);
            if(start>=4&&start-anchor<200&&start+56<=data.length){
                JSONArray base=new JSONArray();
                for(int i=0;i<5;i++){
                    int at=start+12*i;
                    float value=b.getFloat(at+4);
                    if(b.getInt(at-4)!=4||!text.startsWith("temp",at)||!(value>0&&value<100000))break;
                    base.put((double)value);
                }
                if(base.length()==5)character.put("baseStats",base);
            }
        }
        int bag=0;
        Matcher marker=MARKERS.matcher(text);
        while(marker.find()){
            if(marker.start()<4||b.getInt(marker.start()-4)!=marker.group().length())continue;
            if(marker.group().equals("tempBool")){bag++;continue;}
            if(marker.group().startsWith("equipment")){bag=0;continue;}
            b.position(marker.start()-4);
            int before=items.size();
            parseItem(b,hero,bag==0?"Equipped":"Bag "+bag);
            int end=b.position();
            if(bag==0&&items.size()>before&&end+37<=data.length&&text.startsWith("end_block",end+4)
                    &&text.startsWith("itemAttached",end+21)&&b.getInt(end+33)==1){
                Item it=items.get(before);
                attached.put(new JSONArray(Arrays.asList(it.ids)).put(it.ids[3].isEmpty()?1:it.first).put(it.ids[5].isEmpty()?1:it.second));
            }
        }
        characters++;
        return hero;
    }
    void parseItem(ByteBuffer b,String hero,String location)throws Exception{
        Item item=new Item();item.hero=hero;item.bag=location;
        item.ids[0]=id(b,"baseName");
        if(item.ids[0].isEmpty())return;
        item.ids[1]=id(b,"prefixName");item.ids[2]=id(b,"suffixName");
        item.ids[3]=id(b,"relicName");item.ids[4]=id(b,"relicBonus");
        expect(b,"seed");b.getInt();expect(b,"var1");item.first=Math.max(1,b.getInt());
        item.ids[5]=id(b,"relicName2");item.ids[6]=id(b,"relicBonus2");
        expect(b,"var2");item.second=Math.max(1,b.getInt());
        Collections.addAll(wanted,item.ids);items.add(item);
    }
    void parseBank(byte[] data,String hero,int bank)throws Exception{
        parseStash(data,hero,"Bank "+(bank+1));
    }
    void parseStash(byte[] data,String hero,String location)throws Exception{
        String text=new String(data,StandardCharsets.ISO_8859_1);
        ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        int header=text.indexOf("stashVersion"),countAt=text.indexOf("numItems");
        if(header<4||countAt<4||b.getInt(header-4)!=12||b.getInt(countAt-4)!=8||countAt+12>data.length||!text.contains("sackHeight"))
            throw new Invalid("Invalid bank save. Previous inventory retained.");
        int groups=b.getInt(countAt+8);if(groups<0||groups>100000)throw new Invalid("Invalid bank item count");
        Matcher marker=Pattern.compile("stackCount|baseName").matcher(text);int stacks=0,expected=0,seen=0;
        while(marker.find()){
            if(marker.start()<4||b.getInt(marker.start()-4)!=marker.group().length())continue;
            if(marker.group().equals("stackCount")){
                if(marker.end()+4>data.length)throw new Invalid("Incomplete bank stack");
                int extra=b.getInt(marker.end());if(extra<0||extra>10000)throw new Invalid("Invalid bank stack");
                stacks++;expected+=extra+1;
            }else{
                b.position(marker.start()-4);int before=items.size();
                parseItem(b,hero,location);
                if(items.size()==before)throw new Invalid("Empty stash record");
                seen++;
            }
        }
        if(stacks!=groups||seen!=expected||!text.contains("end_block"))throw new Invalid("Incomplete bank save. Previous inventory retained.");
    }
    void read(byte[] dump)throws Exception{
        DataInputStream in=new DataInputStream(new ByteArrayInputStream(dump));
        String hero=null;int nextBank=-1,nextShared=0;
        for(;;){
            StringBuilder s=new StringBuilder();int c;
            while((c=in.read())!='\n'){
                if(c<0||s.length()>16)throw new Invalid("Incomplete transfer. Save and exit the game first.");
                s.append((char)c);
            }
            String head=s.toString();
            if(head.equals("END")){
                if(nextBank>=0&&nextShared!=4)throw new Invalid("Incomplete shared stash transfer");
                if(nextBank>=0&&nextBank!=3)throw new Invalid("Incomplete bank transfer");
                break;
            }
            int colon=head.indexOf(':');String type=colon<0?"legacy":head.substring(0,colon);
            int n;
            try{n=Integer.parseInt(colon<0?head:head.substring(colon+1));}catch(NumberFormatException e){throw new Invalid("Invalid transfer header");}
            if(n<0||n>8388608||n==0&&(type.equals("C")||type.equals("legacy")))throw new Invalid("Unexpected save length");
            byte[] data=new byte[n];in.readFully(data);
            if(type.startsWith("S")){
                if(nextBank!=3||nextShared>=4||!type.equals("S"+nextShared))throw new Invalid("Unexpected shared stash frame");
                if(n>0)parseStash(data,nextShared==0?"Shared stash":"Components",
                    nextShared==0?"Transfer":"Page "+nextShared);
                nextShared++;
                continue;
            }
            if(nextShared!=0)throw new Invalid("Unexpected character after shared stash");
            if(type.equals("legacy")){if(nextBank>=0)throw new Invalid("Unexpected save frame");parse(data);}
            else if(type.equals("C")){
                if(nextBank>=0&&nextBank!=3)throw new Invalid("Incomplete bank transfer");
                hero=parse(data);nextBank=0;
            }else if(type.equals("B0")||type.equals("B1")||type.equals("B2")){
                int slot=type.charAt(1)-'0';
                if(hero==null||slot!=nextBank)throw new Invalid("Unexpected bank frame");
                if(n>0)parseBank(data,hero,slot);nextBank++;
            }else throw new Invalid("Unknown save frame");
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
