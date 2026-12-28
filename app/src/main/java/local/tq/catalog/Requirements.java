package local.tq.catalog;

import java.util.*;
import org.json.JSONArray;

final class Requirements {
    static String equationKey(String cls){
        String slot=cls.substring(cls.lastIndexOf('_')+1);
        if(slot.equals("RangedOneHand"))slot="Bow";
        if(slot.isEmpty())return "";
        return Character.toLowerCase(slot.charAt(0))+slot.substring(1)+"LevelEquation";
    }
    // Recognize only equations present in the installed game. Never evaluate arbitrary strings.
    static int calculate(String expression,int item,int attributes){
        if(item<=0||expression.isEmpty())return 0;
        switch(expression.replace(" ","")){
            case "itemLevel-1":return Math.max(0,item-1);
            case "((itemLevel-4)+(totalAttCount/2))*0.9":
                return Math.max(0,(int)Math.ceil((2*(item-4)+attributes)*9/20.0));
            case "21+(((itemLevel-30)*0.5)+(totalAttCount*0.75))":
                return (int)Math.ceil(21+(item-30)*0.5+attributes*0.75);
            case "25+(((itemLevel-30)*0.4)+(totalAttCount*0.75)))":
            case "25+(((itemLevel-30)*0.4)+(totalAttCount*0.75))":
                return (int)Math.ceil(25+(item-30)*0.4+attributes*0.75);
            default:return 0;
        }
    }
    static int attributes(Map<String,Object> fields){
        Set<String> groups=new HashSet<>();
        for(String k:fields.keySet()){
            if(k.equals("itemSkillName")||k.equals("petBonusName")||k.equals("skillName")){
                groups.add(k);
                continue;
            }
            if(!(fields.get(k) instanceof double[])||k.contains("Chance")||k.contains("Duration"))continue;
            if(k.startsWith("offensiveBase")||k.equals("characterBaseAttackSpeed")||
                k.equals("offensivePhysicalMin")||k.equals("offensivePhysicalMax")||
                k.equals("defensiveProtection")||k.equals("defensiveBlock")||
                k.startsWith("defensiveAbsorption")||k.startsWith("offensiveTotalDamageGlobal")||
                k.startsWith("offensiveTotalDamageXOR"))continue;
            if(k.endsWith("DamageQualifier"))groups.add("qualifier");
            else if(k.startsWith("offensive")||k.startsWith("retaliation"))
                groups.add(k.replaceFirst("(DrainMin|DrainMax|Min|Max|DamageRatio|Global|XOR)$",""));
            else if(k.startsWith("character")||k.startsWith("defensive")||k.startsWith("augment")||
                k.startsWith("racialBonus")||k.startsWith("skillCooldown")||k.startsWith("skillMana")||
                k.equals("skillProjectileSpeedModifier")||k.equals("attributeScalePercent"))groups.add(k);
        }
        return groups.size();
    }
    static int derived(JSONArray base,int count){
        return calculate(base.optString(6),base.optInt(5),count);
    }
}
