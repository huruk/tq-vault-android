package local.tq.catalog;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import java.util.regex.*;
import java.math.*;
import org.json.*;

/** Read the English ARC and ARZ directly from the installed game. No save access. */
final class GameCatalog {
    final Map<String,String> tags=new HashMap<>(),names=new HashMap<>(),fallbacks=new HashMap<>();
    final Map<String,Long> offsets=new LinkedHashMap<>();
    final Map<String,String> skills=new HashMap<>();
    final Map<String,Integer> pieces=new HashMap<>();
    final Set<String> used=new TreeSet<>();
    final List<JSONArray> gear=new ArrayList<>(),sets=new ArrayList<>(),recipes=new ArrayList<>();
    final Inflater inflater=new Inflater();
    final byte[] scratch=new byte[16384];
    String[] strings;
    byte[] data;
    static String lower(String s){return s.toLowerCase(Locale.ROOT);}
    static String path(String s){return lower(s).replace('/','\\');}
    static String filename(String s){return s.substring(s.lastIndexOf('\\')+1).replaceFirst("(?i)\\.dbr$","");}
    static ByteBuffer buffer(byte[] b){return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);}
    static String string(ByteBuffer b)throws IOException{
        int n=b.getInt();
        if(n<0||n>b.remaining())throw new IOException("Bad database string");
        String s=new String(b.array(),b.position(),n,StandardCharsets.ISO_8859_1);
        b.position(b.position()+n);
        return s;
    }
    static byte[] asset(List<String> files,String name,int max)throws IOException{
        for(String file:files){
            try(ZipFile zip=new ZipFile(file)){
                ZipEntry e=zip.getEntry("assets/"+name);
                if(e==null)continue;
                if(e.getSize()<=0||e.getSize()>max)throw new IOException("Unexpected size for "+name);
                byte[] b=new byte[(int)e.getSize()];
                try(DataInputStream in=new DataInputStream(new BufferedInputStream(zip.getInputStream(e)))){
                    in.readFully(b);
                }
                return b;
            }
        }
        throw new IOException("Missing "+name+" in the installed game");
    }
    byte[] inflate(byte[] source,int off,int len)throws Exception{
        inflater.reset();
        inflater.setInput(source,off,len);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        while(!inflater.finished()){
            int count=inflater.inflate(scratch);
            if(count==0||out.size()+count>8*1024*1024)throw new IOException("Invalid compressed game record");
            out.write(scratch,0,count);
        }
        return out.toByteArray();
    }
    void translations(byte[] arc)throws Exception{
        ByteBuffer b=buffer(arc);
        int count=b.getInt(8),start=b.getInt(24),entries=start+b.getInt(16)+b.getInt(20);
        for(int i=0;i<count;i++){
            int at=entries+44*i, chunks=b.getInt(at+28),first=b.getInt(at+32);
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            for(int j=0;j<chunks;j++){
                int p=start+(first+j)*12,off=b.getInt(p),size=b.getInt(p+4),raw=b.getInt(p+8);
                if(raw==size)out.write(arc,off,size);
                else out.write(inflate(arc,off,size));
            }
            try(BufferedReader in=new BufferedReader(new StringReader(new String(out.toByteArray(),StandardCharsets.UTF_16LE)))){
                String line;
                while((line=in.readLine())!=null){
                    if(line.startsWith("\ufeff"))line=line.substring(1);
                    int eq=line.indexOf('=');
                    if(eq>=0)tags.put(lower(line.substring(0,eq).trim()),line.substring(eq+1).trim());
                }
            }
        }
    }
    void index()throws Exception{
        ByteBuffer b=buffer(data);
        int table=b.getInt(4),count=b.getInt(12);
        b.position(b.getInt(16));
        int n=b.getInt();
        if(n<1||n>1000000)throw new IOException("Unsupported database");
        strings=new String[n];
        for(int i=0;i<n;i++)strings[i]=string(b);
        b.position(table);
        for(int i=0;i<count;i++){
            String id=lower(strings[b.getInt()]);
            int len=b.getInt();
            b.position(b.position()+len);
            int off=b.getInt(),size=b.getInt();
            b.getLong();
            offsets.put(id,((long)(24+off)<<32)|(size&0xffffffffL));
        }
    }
    static class Fields extends LinkedHashMap<String,Object>{
        String text(String key){Object o=get(key);return o instanceof String?(String)o:"";}
        double value(String key,int level){
            Object o=get(key);
            if(!(o instanceof double[]))return 0;
            double[] values=(double[])o;
            return values[Math.min(level,values.length)-1];
        }
    }
    Fields read(String key)throws Exception{
        Fields f=new Fields();
        Long position=offsets.get(key);
        if(position==null)return f;
        ByteBuffer b=buffer(inflate(data,(int)(position>>>32),position.intValue()));
        while(b.hasRemaining()){
            int type=b.getShort()&65535,n=b.getShort()&65535;
            String k=strings[b.getInt()];
            if(n==0)continue;
            if(type==2&&k.equals("setMembers")){
                List<String> members=new ArrayList<>();
                for(int i=0;i<n;i++)members.add(path(strings[b.getInt()]));
                f.put(k,members);
            }else if(type==2){
                f.put(k,strings[b.getInt()]);
                b.position(b.position()+4*(n-1));
            }else if(type==0||type==1){
                double[] values=new double[n];
                boolean any=false;
                for(int i=0;i<n;i++){
                    values[i]=type==0?(double)b.getInt():b.getFloat();
                    any|=values[i]!=0;
                }
                if(any)f.put(k,values);
            }else b.position(b.position()+4*n);
        }
        return f;
    }
    static final Pattern COLOR=Pattern.compile("\\{\\^.*?\\}");
    String tag(Fields f,String k){return tags.getOrDefault(lower(f.text(k)),"");}
    String label(Fields f,String id){
        String text=tag(f,"itemNameTag");
        if(text.isEmpty())text=tag(f,"lootRandomizerName");
        if(text.isEmpty())text=tag(f,"description");
        if(text.isEmpty())text=f.text("FileDescription");
        if(text.isEmpty())text=filename(id);
        return COLOR.matcher((tag(f,"itemQualityTag")+" "+tag(f,"itemStyleTag")).trim()+" "+text).replaceAll("").trim();
    }
    static String words(String key){
        String s=key.replaceAll("(?<=[a-z])(?=[A-Z])"," ").replace('_',' ').trim();
        StringBuilder out=new StringBuilder();
        boolean cap=true;
        for(char c:s.toCharArray()){
            out.append(cap?Character.toUpperCase(c):Character.toLowerCase(c));
            cap=!Character.isLetter(c);
        }
        return out.toString();
    }
    String skill(String id)throws Exception{
        if(id.isEmpty())return "";
        id=path(id);
        if(!skills.containsKey(id)){
            String name=tag(read(id),"skillDisplayName");
            if(name.isEmpty())name=words(filename(id)).replace("Studyprey","Study Prey");
            skills.put(id,name);
        }
        return skills.get(id);
    }
    static String number(double v){
        if(v==(int)v&&Math.abs(v)<10000)return Integer.toString((int)v);
        BigDecimal d=new BigDecimal(v,new MathContext(4,RoundingMode.HALF_EVEN)).stripTrailingZeros();
        int exponent=d.precision()-d.scale()-1;
        if(exponent>=4||exponent< -4)return d.movePointLeft(exponent).stripTrailingZeros().toPlainString()+String.format(Locale.ROOT,"e%+03d",exponent);
        return d.toPlainString();
    }
    static final Pattern STAT=Pattern.compile("^(character|defensive|offensive|retaliation|block|racialBonus|bonus|skillCooldown|skillMana|projectile)");
    static final Pattern TOKEN=Pattern.compile("\\{%[^}]+\\}");
    JSONArray stats(Fields f,int level)throws Exception{
        JSONArray lines=new JSONArray();
        for(String k:f.keySet()){
            if(k.equals("itemSkillName")&&!f.text(k).isEmpty())lines.put("Grants skill · "+skill(f.text(k)));
            double v=f.value(k,level);
            if(v==0)continue;
            if(k.startsWith("augment")){
                String target=k.equals("augmentAllLevel")?"All Skills":skill(f.text(k.replace("Level","Name")));
                if(!target.isEmpty())lines.put("+"+number(v)+" to "+target+(k.contains("Mastery")&&!lower(target).contains("mastery")?" Mastery":""));
                continue;
            }
            if(k.endsWith("Requirement")){
                lines.put("Requires "+words(k.substring(0,k.length()-11))+" "+number(v));
                continue;
            }
            if(!STAT.matcher(k).find())continue;
            if(k.endsWith("Max")&&f.value(k.substring(0,k.length()-3)+"Min",level)!=0)continue;
            String num=number(v);
            if(k.endsWith("Min")){
                k=k.substring(0,k.length()-3);
                double max=f.value(k+"Max",level);
                if(max!=0&&max!=v)num+="–"+number(max);
            }
            String tag=lower(k).replaceFirst("^defensive","defense");
            if(k.startsWith("offensive")||k.startsWith("retaliation")){
                tag=tag.replaceFirst("^offensive","damage").replaceFirst("slow","duration");
                if(tag.endsWith("modifier"))tag=tag.replaceFirst("^(damage|retaliation)(duration)?(.*)modifier$","$1$2modifier$3");
            }
            if(tag.equals("damagepierceratio"))tag="damagebasepierceratio";
            if(k.equals("offensiveTotalDamageModifier"))tag="xtagdamagemodifiertotaldamage";
            String template=tags.getOrDefault(tag,"");
            if(k.equals("defensiveProtection"))lines.put(num+" Armor");
            else if(k.endsWith("Chance"))lines.put(num+"% chance: "+words(k.substring(0,k.length()-6)));
            else if(k.startsWith("offensive")&&k.endsWith("Duration"))lines.put(num+" s "+words(k.substring(9,k.length()-8))+" duration");
            else if(template.contains("{%")&&template.indexOf('{')==template.lastIndexOf('{')){
                Matcher m=TOKEN.matcher(template);
                if(m.find())lines.put(m.replaceFirst((m.group().contains("+")&&v>0?"+":"")+num));
            }else if(!template.isEmpty()&&!template.contains("{"))lines.put(num+(template.startsWith("%")?"":" ")+template);
            else lines.put(num+" "+words(k.replaceFirst("^character","")));
        }
        return lines;
    }
    @SuppressWarnings("unchecked")
    void collect(String id,Fields f,String cls,String rarity)throws Exception{
        if(!f.text("FileDescription").isEmpty())fallbacks.put(id,f.text("FileDescription"));
        if(f.containsKey("completedRelicLevel"))pieces.put(id,(int)f.value("completedRelicLevel",1));
        String name="";
        for(String key:new String[]{"itemNameTag","description","setName"}){
            String value=tag(f,key);
            if(!value.isEmpty()&&!lower(value).contains("placeholder")){
                name=COLOR.matcher(value).replaceAll("").trim();
                break;
            }
        }
        if(name.isEmpty())return;
        names.put(id,name);
        if((cls.startsWith("Armor")||cls.startsWith("Weapon"))&&(rarity.equals("Epic")||rarity.equals("Legendary"))){
            gear.add(new JSONArray().put(id).put(rarity).put(cls));
            used.add(id);
        }
        if(f.containsKey("setMembers")&&f.containsKey("setName")){
            List<String> members=(List<String>)f.get("setMembers");
            if(members.size()>1){
                sets.add(new JSONArray().put(name).put(new JSONArray(members)));
                used.addAll(members);
            }
        }
        if(cls.equals("ItemArtifactFormula")&&f.containsKey("artifactName")){
            String product=path(f.text("artifactName"));
            JSONArray ingredients=new JSONArray();
            for(int i=1;i<=3;i++){
                String s=path(f.text("reagent"+i+"BaseName"));
                if(s.isEmpty())throw new IOException("Invalid formula");
                ingredients.put(s);used.add(s);
            }
            recipes.add(new JSONArray().put(id).put(product).put(ingredients).put((int)f.value("artifactCreationCost",1)));
            used.add(id);used.add(product);
        }
    }
    static final Pattern ITEM=Pattern.compile("^(Weapon|Armor|Item|QuestItem|LootRandomizer|OneShot)");
    final Map<String,Fields> costs=new HashMap<>();
    String equation(Fields f)throws Exception{
        if(f.value("levelRequirement",1)>0||f.value("itemLevel",1)<=0)return "";
        String cost=path(f.text("itemCostName"));
        if(!offsets.containsKey(cost))cost="records\\game\\itemcost.dbr";
        if(!costs.containsKey(cost))costs.put(cost,read(cost));
        return costs.get(cost).text(Requirements.equationKey(f.text("Class")));
    }
    int records;
    void generate(List<String> files,File dir)throws Exception{
        try{
            translations(asset(files,"text_en.arc",32<<20));
            data=asset(files,"database/database.arz",110<<20);
            index();
            try(BufferedWriter out=new BufferedWriter(new OutputStreamWriter(new GZIPOutputStream(
                    new BufferedOutputStream(new FileOutputStream(new File(dir,"records.gz")))),StandardCharsets.UTF_8))){
                for(String id:offsets.keySet()){
                    if(!id.contains("\\item")&&!id.contains("\\sets\\"))continue;
                    Fields f=read(id);
                    String cls=f.text("Class"),rarity=f.text("itemClassification");
                    collect(id,f,cls,rarity);
                    if(!ITEM.matcher(cls).find())continue;
                    int depth=cls.equals("ItemRelic")||cls.equals("ItemCharm")?
                            Math.max(1,Math.min(10,(int)f.value("completedRelicLevel",1))):1;
                    int product=cls.equals("ItemArtifactFormula")?
                            (int)read(path(f.text("artifactName"))).value("levelRequirement",1):0;
                    JSONArray levels=new JSONArray();
                    String skillId=path(f.text("itemSkillName"));
                    Fields granted=skillId.isEmpty()?null:read(skillId);
                    String petId=path(f.text("petBonusName"));
                    Fields pet=petId.isEmpty()?null:read(petId);
                    for(int i=1;i<=depth;i++){
                        JSONArray info=new JSONArray().put(Math.max(product,(int)f.value("levelRequirement",i))).put(stats(f,i));
                        if(pet!=null){
                            JSONArray bonuses=stats(pet,i);
                            for(int n=bonuses.length()-1;n>=0;n--)
                                if(bonuses.optString(n).startsWith("Requires "))bonuses.remove(n);
                            info.put(bonuses);
                        }
                        if(granted!=null){
                            int skillLevel=Math.max(1,(int)f.value("itemSkillLevel",i));
                            JSONArray effects=stats(granted,skillLevel);
                            JSONArray details=new JSONArray().put("Skill level "+skillLevel);
                            for(int n=0;n<effects.length();n++)details.put(effects.getString(n));
                            info.put(3,details);
                        }
                        levels.put(info);
                    }
                    out.write(id);out.write('\t');
                    out.write(new JSONArray().put(label(f,id)).put(cls).put(rarity).put(levels)
                            .put(Requirements.attributes(f)).put((int)f.value("itemLevel",1)).put(equation(f)).toString());
                    out.write('\n');
                    records++;
                }
            }
            if(tags.isEmpty()||gear.isEmpty()||sets.isEmpty()||recipes.isEmpty())throw new IOException("Incomplete game database");
            JSONObject labels=new JSONObject(),counts=new JSONObject();
            for(String id:used){
                labels.put(id,names.getOrDefault(id,fallbacks.getOrDefault(id,id.endsWith(".dbr")?filename(id):"")));
                if(pieces.containsKey(id))counts.put(id,pieces.get(id));
            }
            Comparator<JSONArray> order=Comparator.comparing((JSONArray a)->a.optString(0)).thenComparing(a->a.optString(1));
            gear.sort(order);sets.sort(order);recipes.sort(order);
            JSONObject trees=new JSONObject();
            String[] treeNames={"Warfare","Defense","Earth","Storm","Rogue","Hunting","Spirit","Nature","Dream","Rune","Neidan"};
            for(int tree=1;tree<=treeNames.length;tree++){
                String base=tree<=8?"records\\ingameui\\player skills\\mastery "+tree+"\\":
                    tree==9?"records\\xpack\\ui\\skills\\mastery 9\\":
                    "records\\xpack"+(tree==10?"2":"4")+"\\ui\\skills\\mastery "+tree+"\\";
                JSONArray nodes=new JSONArray();
                for(String id:offsets.keySet()){
                    if(!id.startsWith(base)||!id.substring(base.length()).matches("skill[0-9]+\\.dbr"))continue;
                    Fields node=read(id);
                    String skillId=path(node.text("skillName"));
                    if(skillId.isEmpty()||!offsets.containsKey(skillId))continue;
                    Fields definition=read(skillId);
                    nodes.put(new JSONObject().put("id",skillId).put("name",skill(skillId))
                        .put("x",(int)node.value("bitmapPositionX",1)).put("y",(int)node.value("bitmapPositionY",1))
                        .put("max",(int)definition.value("skillMaxLevel",1)));
                }
                trees.put(treeNames[tree-1],nodes);
            }
            JSONObject book=new JSONObject().put("skillTrees",trees).put("names",labels).put("pieces",counts)
                    .put("grail",new JSONArray(gear)).put("recipes",new JSONArray(recipes)).put("sets",new JSONArray(sets));
            java.nio.file.Files.write(new File(dir,"book.json").toPath(),book.toString().getBytes(StandardCharsets.UTF_8));
        }finally{inflater.end();}
    }
}
