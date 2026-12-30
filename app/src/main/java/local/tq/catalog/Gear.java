package local.tq.catalog;

import java.util.*;
import java.util.regex.*;
import org.json.*;

final class Gear {
    static final String[] ATTR={"Strength","Dexterity","Intelligence"};
    static final String[] TYPES={"Weapons","Armor","Rings","Amulets","Artifacts"};
    static final Pattern LINEAR=Pattern.compile("([0-9.]+)\\+\\(\\(itemLevel-([0-9]+)\\)\\*([0-9.]+)\\)");
    static int calculate(String expr,int level){
        if(expr.isEmpty())return 0;
        Matcher m=LINEAR.matcher(expr.replace(" ",""));
        if(!m.matches()||level<1)return -1;
        return (int)Math.ceil(Double.parseDouble(m.group(1))+(level-Integer.parseInt(m.group(2)))*Double.parseDouble(m.group(3)));
    }
    static Map<String,int[]> load(List<String> files,Set<String> ids,JSONArray heroes,Map<String,Attributes> estimates)throws Exception{
        Map<String,int[]> result=new HashMap<>();
        GameCatalog db=new GameCatalog();
        try{
            db.data=GameCatalog.asset(files,"database/database.arz",110<<20);
            db.index();
            estimates.putAll(Attributes.read(db,heroes));
            for(String id:ids){
                GameCatalog.Fields f=db.read(id);
                if(f.isEmpty())continue;
                String cost=GameCatalog.path(f.text("itemCostName"));
                if(!db.offsets.containsKey(cost))cost="records\\game\\itemcost.dbr";
                if(!db.costs.containsKey(cost))db.costs.put(cost,db.read(cost));
                String prefix=Requirements.equationKey(f.text("Class")).replace("LevelEquation","");
                int[] req=new int[3];
                for(int i=0;i<3;i++){
                    req[i]=(int)f.value(GameCatalog.lower(ATTR[i])+"Requirement",1);
                    if(req[i]==0)req[i]=calculate(db.costs.get(cost).text(prefix+ATTR[i]+"Equation"),(int)f.value("itemLevel",1));
                }
                result.put(id,req);
            }
        }finally{db.inflater.end();}
        return result;
    }
    static boolean wearable(JSONArray row){
        String type=ItemFilter.type(row.optString(5));
        return Arrays.asList(TYPES).contains(type);
    }
    static boolean fits(int[] req,int[] stats){
        for(int i=0;i<3;i++)if(stats[i]>0&&(req[i]<0||req[i]>stats[i]))return false;
        return true;
    }
    static boolean relevant(String bonuses,Set<String> targets){
        for(String line:bonuses.split("\\+\\d+ to ")){
            String key=line.trim().toLowerCase(Locale.ROOT);
            if(key.equals("all skills")||targets.contains(key))return true;
        }
        return false;
    }
}
