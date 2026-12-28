package local.tq.catalog;

import java.util.*;
import org.json.JSONArray;

final class ItemFilter {
    static final String[] TYPES={"Relics","Potions","Charms","Equipment","Artifacts","Formulas","Scrolls","Quest items","Other"};
    static final String[] RARITIES={"Legendary","Epic","Rare","Magical","Common","Quest","Unrated"};
    static String type(String cls){
        if(cls.startsWith("OneShot_Potion"))return "Potions";
        if(cls.startsWith("Armor")||cls.startsWith("Weapon")||cls.equals("ItemEquipment"))return "Equipment";
        if(cls.startsWith("OneShot_Scroll"))return "Scrolls";
        switch(cls){
            case "ItemRelic":return "Relics";
            case "ItemCharm":return "Charms";
            case "ItemArtifact":return "Artifacts";
            case "ItemArtifactFormula":return "Formulas";
            case "QuestItem":return "Quest items";
            default:return "Other";
        }
    }
    static String rarity(String name){
        return name.isEmpty()?"Unrated":name.equals("Normal")?"Common":name;
    }
    static boolean matches(Set<String> picks,String location,JSONArray row){
        if(location.equals("Equipped")&&!row.optString(2).equals("Equipped"))return false;
        if(location.equals("Bags")&&!row.optString(2).startsWith("Bag"))return false;
        return picks.isEmpty()||picks.contains(type(row.optString(5)))||picks.contains(rarity(row.optString(4)));
    }
    static String label(Set<String> picks){
        if(picks.isEmpty()||picks.containsAll(Arrays.asList(TYPES)))return "All items";
        if(picks.size()==1)return picks.iterator().next();
        if(picks.size()==TYPES.length-1&&!picks.contains("Potions")&&Arrays.asList(TYPES).containsAll(picks))return "No potions";
        return picks.size()+" selected";
    }
    static String badge(List<JSONArray> locations){
        Set<String> owners=new HashSet<>();
        int qty=0;
        for(JSONArray r:locations){
            owners.add(r.optString(1));
            qty+=r.optInt(3);
        }
        return owners.size()>1?qty+" copies on "+owners.size()+" characters":"";
    }
}
