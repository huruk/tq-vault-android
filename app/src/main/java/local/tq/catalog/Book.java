package local.tq.catalog;

import java.util.*;
import org.json.*;

final class Book {
    static final class Entry {
        final String name, info, details, type;
        final int have, total;
        Entry(String name,String info,String details,String type,int have,int total){
            this.name=name; this.info=info; this.details=details; this.type=type;
            this.have=have; this.total=total;
        }
    }
    final JSONObject data, names, pieces;
    final Map<String,JSONArray> plans=new HashMap<>();
    final Map<String,Integer> stock=new HashMap<>();
    final Map<String,String> where=new HashMap<>();
    final List<Entry> recipes=new ArrayList<>(), sets=new ArrayList<>(), grail=new ArrayList<>();
    Book(JSONObject data){
        this.data=data;
        names=data.optJSONObject("names");
        pieces=data.optJSONObject("pieces");
    }
    String name(String id){return names.optString(id,id);}
    int needed(String id){return Math.max(1,pieces.optInt(id,1));}
    String location(String id){return where.getOrDefault(id,"Missing");}

    // Each candidate gets an independent stock ledger, shared by its entire recipe tree.
    int plan(JSONArray recipe,Map<String,Integer> left,StringBuilder out,String indent,Set<String> path){
        if(!path.add(recipe.optString(1)))return 1;
        int missing=0;
        JSONArray inputs=recipe.optJSONArray(2);
        for(int i=-1;i<inputs.length();i++){
            String id=i<0?recipe.optString(0):inputs.optString(i);
            int available=left.getOrDefault(id,0), cost=needed(id);
            left.put(id,Math.max(0,available-cost));
            boolean enough=available>=cost;
            out.append("\n\n").append(indent).append(enough?"✓  ":"○  ").append(name(id));
            if(cost>1)out.append("  ·  ").append(Math.min(cost,available)).append("/").append(cost).append(" pieces");
            out.append("\n").append(indent).append(available>0?location(id):stock.containsKey(id)?"Already allocated":"Missing");
            if(!enough){
                JSONArray child=plans.get(id);
                if(child==null)missing++;
                else{
                    out.append("\n").append(indent).append("Craft from");
                    missing+=plan(child,left,out,indent+"    ",path);
                }
            }
        }
        path.remove(recipe.optString(1));
        return missing;
    }
    void load(List<JSONArray> items,Set<String> selected){
        stock.clear(); where.clear(); recipes.clear(); sets.clear(); grail.clear();
        if(names==null)return;
        Map<String,Map<String,Integer>> grouped=new HashMap<>();
        for(JSONArray r:items){
            if(!selected.contains(r.optString(1)))continue;
            String id=r.optString(7);
            if(!names.has(id))continue;
            int n=r.optInt(3)*(needed(id)>1?Math.min(needed(id),Math.max(1,r.optInt(12))):1);
            stock.merge(id,n,Integer::sum);
            String place=r.optString(1)+" · "+r.optString(2);
            grouped.computeIfAbsent(id,k->new LinkedHashMap<>()).merge(place,n,Integer::sum);
        }
        grouped.forEach((id,places)->{
            StringJoiner lines=new StringJoiner("\n");
            places.forEach((place,n)->lines.add(place+(n>1?" ×"+n:"")));
            where.put(id,lines.toString());
        });
        JSONArray formulas=data.optJSONArray("recipes");
        for(int i=0;i<formulas.length();i++){
            JSONArray f=formulas.optJSONArray(i);
            plans.put(f.optString(1),f);
        }
        for(int i=0;i<formulas.length();i++){
            JSONArray f=formulas.optJSONArray(i);
            StringBuilder text=new StringBuilder("Base fee  ·  "+String.format(Locale.US,"%,d",f.optInt(3))+" gold\nCombine fragments and craft nested recipes first. Gold is not checked.");
            int missing=plan(f,new HashMap<>(stock),text,"",new HashSet<>());
            String status=missing==0?"Ready":missing==1?"Missing 1":"Missing "+missing;
            boolean owned=stock.containsKey(f.optString(0));
            boolean quest=f.optString(1).contains("\\quests\\");
            String title=name(f.optString(1))+(quest?"  ·  Quest":"");
            recipes.add(new Entry(title,status+(owned?"  ·  Formula owned":"  ·  No formula"),text.toString(),"ItemArtifact",missing,owned?1:0));
        }
        recipes.sort(Comparator.comparingInt((Entry e)->e.have).thenComparingInt(e->-e.total).thenComparing(e->e.name));
        JSONArray groups=data.optJSONArray("sets");
        for(int i=0;i<groups.length();i++){
            JSONArray set=groups.optJSONArray(i),members=set.optJSONArray(1);
            int have=0;
            StringBuilder text=new StringBuilder();
            Map<String,Integer> used=new HashMap<>();
            for(int j=0;j<members.length();j++){
                String id=members.optString(j);
                boolean got=stock.getOrDefault(id,0)>=used.merge(id,1,Integer::sum);
                if(got)have++;
                text.append(got?"✓  ":"○  ").append(name(id)).append("\n").append(got?location(id):"Missing").append("\n\n");
            }
            int n=members.length();
            sets.add(new Entry(set.optString(0),have+" / "+n+" pieces"+(have==n?"  ·  Complete":""),text.toString().trim(),"UpperBody",have,n));
        }
        sets.sort(Comparator.comparingDouble((Entry e)->-(double)e.have/e.total).thenComparing(e->e.name));
        JSONArray gear=data.optJSONArray("grail");
        for(int i=0;i<gear.length();i++){
            JSONArray g=gear.optJSONArray(i);
            String id=g.optString(0),type=g.optString(2);
            boolean got=stock.containsKey(id);
            String slot=type.substring(type.lastIndexOf('_')+1).replace("RangedOneHand","Throwing").replace("UpperBody","Torso").replace("LowerBody","Legs");
            String info=g.optString(1)+"  ·  "+slot+(got?"  ·  Owned":"  ·  Missing");
            grail.add(new Entry(name(id),info,location(id)+"\n\n"+id,type,got?1:0,1));
        }
        grail.sort(Comparator.comparingInt((Entry e)->-e.have).thenComparing(e->e.name));
    }
}
