package local.tq.catalog;

import java.util.*;
import org.json.*;

final class Attributes {
    final double[] base=new double[3], mastery=new double[3], passive=new double[3],
        equipment=new double[3], percent=new double[3];

    void add(GameCatalog.Fields f,int rank,double[] target){
        for(int i=0;i<3;i++){
            String key="character"+Gear.ATTR[i];
            target[i]+=f.value(key,rank);
            percent[i]+=f.value(key+"Modifier",rank);
        }
    }
    int total(int i){
        return (int)Math.max(0,(base[i]+mastery[i]+passive[i]+equipment[i])*(100+percent[i])/100);
    }
    String summary(){
        return "STR "+total(0)+"     DEX "+total(1)+"     INT "+total(2);
    }
    String breakdown(){
        StringBuilder out=new StringBuilder();
        for(int i=0;i<3;i++){
            if(i>0)out.append("\n\n");
            out.append(Gear.ATTR[i]).append("  ").append(total(i))
               .append("\nBase ").append(GameCatalog.number(base[i]))
               .append("   Mastery ").append(GameCatalog.number(mastery[i]))
               .append("\nPassive ").append(GameCatalog.number(passive[i]))
               .append("   Gear ").append(GameCatalog.number(equipment[i]))
               .append("   Modifier ").append(GameCatalog.number(percent[i])).append("%");
        }
        return out.toString();
    }
    static Map<String,Attributes> read(GameCatalog db,JSONArray heroes)throws Exception{
        Map<String,Attributes> result=new HashMap<>();
        List<GameCatalog.Fields> sets=new ArrayList<>();
        for(String id:db.offsets.keySet())if(id.contains("\\sets\\")){
            GameCatalog.Fields f=db.read(id);
            if(f.containsKey("setMembers"))sets.add(f);
        }
        for(int h=0;heroes!=null&&h<heroes.length();h++){
            JSONObject hero=heroes.getJSONObject(h);
            JSONArray base=hero.optJSONArray("baseStats"),items=hero.optJSONArray("attached");
            JSONObject skills=hero.optJSONObject("skills");
            if(base==null||items==null||skills==null)continue;
            Attributes a=new Attributes();
            for(int i=0;i<3;i++)a.base[i]=base.getDouble(i);
            for(Iterator<String> keys=skills.keys();keys.hasNext();){
                String key=keys.next();
                GameCatalog.Fields f=db.read(key);
                int rank=skills.optInt(key);
                if(rank<1)continue;
                if(f.text("Class").equals("Skill_Mastery"))a.add(f,rank,a.mastery);
                else if(f.text("Class").equals("Skill_Passive"))a.add(f,rank,a.passive);
            }
            Set<String> worn=new HashSet<>();
            for(int n=0;n<items.length();n++){
                JSONArray item=items.getJSONArray(n);
                worn.add(item.getString(0));
                for(int j=0;j<7;j++){
                    String id=item.getString(j);
                    if(id.isEmpty())continue;
                    int rank=j==3?item.optInt(7):j==5?item.optInt(8):1;
                    a.add(db.read(id),Math.max(1,rank),a.equipment);
                }
            }
            for(GameCatalog.Fields set:sets){
                int count=0;
                for(Object id:(List<?>)set.get("setMembers"))if(worn.contains(id))count++;
                if(count>=2)a.add(set,count,a.equipment);
            }
            result.put(hero.getString("name"),a);
        }
        return result;
    }
}
