package local.tq.catalog;

import java.util.*;
import org.json.*;

public class LedgerTest {
    @org.junit.Test
    public void petDamageIsSeparate(){
        Map<String,Double> values=new HashMap<>();
        StatFilter.add(values,"+50% Physical Damage");
        StatFilter.add(values,"+15% Physical Damage",true);
        StatFilter.add(values,"+5% Physical Damage",true);
        StatFilter.add(values,"40 Physical Damage",true);
        StatFilter.add(values,"+12% Attack Speed",true);
        assert new StatFilter("pet damage >= 20%, pet speed >= 12%").matches(values);
        assert !new StatFilter("pet damage > 20%").matches(values);
        assert new StatFilter("damage = 50%, pets physical damage = 40").matches(values);
        assert !new StatFilter("speed > 0").matches(values);
    }
    @org.junit.Test
    public void masteryPaths(){
        assert CharacterLedger.mastery("Records/Skills/Stealth/StealthMastery.dbr").equals("Rogue");
        assert CharacterLedger.mastery("Records/XPack2/Skills/RuneMaster/RuneMaster_Mastery.dbr").equals("Rune");
        assert CharacterLedger.mastery("Records/XPack4/Skills/Neidan/neidanmastery.dbr").equals("Neidan");
        assert CharacterLedger.mastery("Records/Skills/Stealth/Poison.dbr").isEmpty();
    }
    @org.junit.Test
    public void equipmentTypes() throws Exception {
        assert ItemFilter.type("WeaponMelee_Sword").equals("Weapons");
        assert ItemFilter.type("WeaponArmor_Shield").equals("Armor");
        assert ItemFilter.type("ArmorProtective_Head").equals("Armor");
        assert ItemFilter.type("ArmorJewelry_Ring").equals("Rings");
        assert ItemFilter.type("ArmorJewelry_Amulet").equals("Amulets");
        assert ItemFilter.type("ItemEquipment").equals("Other equipment");
        Set<String> picks=new HashSet<>(Arrays.asList("Rings","Weapons"));
        assert ItemFilter.matches(picks,"Anywhere",row("ring",1,1).put(5,"ArmorJewelry_Ring"));
        assert ItemFilter.matches(picks,"Anywhere",row("sword",1,1).put(5,"WeaponMelee_Sword"));
        assert !ItemFilter.matches(picks,"Anywhere",row("shield",1,1).put(5,"WeaponArmor_Shield"));
    }
    @org.junit.Test
    public void finderRequirements(){
        assert Gear.calculate("50+((itemLevel-1)*4.75)",2)==55;
        assert Gear.calculate("117 + ( (itemLevel-31) * 1.5)",32)==119;
        assert !Gear.fits(new int[]{120,60,0},new int[]{119,0,0});
        assert Gear.fits(new int[]{120,60,0},new int[]{120,0,0});
        assert !Gear.fits(new int[]{-1,0,0},new int[]{150,0,0});
        assert Gear.relevant("+1 to Earth Mastery +2 to Onslaught",Collections.singleton("onslaught"));
        assert !Gear.relevant("+1 to Warfare Mastery",Collections.singleton("earth mastery"));
    }
    @org.junit.Test
    public void estimatedAttributes(){
        Attributes a=new Attributes();
        a.base[0]=100;
        GameCatalog.Fields mastery=new GameCatalog.Fields();
        mastery.put("characterStrength",new double[]{1.5,3});
        a.add(mastery,2,a.mastery);
        GameCatalog.Fields gear=new GameCatalog.Fields();
        gear.put("characterStrength",new double[]{7});
        gear.put("characterStrengthModifier",new double[]{10});
        a.add(gear,1,a.equipment);
        a.passive[0]=5;
        assert a.total(0)==126;
        assert a.total(1)==0;
    }
    static JSONArray row(String id,int n,int level) throws JSONException {
        return new JSONArray().put("Item").put("Hero").put("Bag 1").put(n)
            .put(7,id).put(12,level);
    }
    @org.junit.Test
    public void verifyModel() throws JSONException {
        JSONArray relic=row("relic",3,1).put(4,"Common").put(5,"ItemRelic");
        JSONArray potion=row("potion",8,1).put(5,"OneShot_PotionMana");
        JSONArray helmet=row("helmet",1,1).put(4,"Epic").put(5,"ArmorProtective_Head").put(2,"Equipped");
        Set<String> picks=new HashSet<>(Arrays.asList("Relics","Potions","Epic"));
        assert ItemFilter.matches(picks,"Bags",relic);
        assert ItemFilter.matches(picks,"Anywhere",potion);
        assert ItemFilter.matches(picks,"Equipped",helmet);
        assert !ItemFilter.matches(picks,"Bags",helmet);
        assert !ItemFilter.matches(picks,"Anywhere",row("sword",1,1).put(4,"Rare").put(5,"WeaponMelee_Sword"));
        JSONArray secondBag=row("relic",2,1).put(2,"Bag 2");
        assert ItemFilter.badge(Arrays.asList(relic,secondBag)).isEmpty();
        assert ItemFilter.badge(Arrays.asList(relic,secondBag,row("relic",1,1).put(1,"Another"))).equals("6 copies on 2 characters");
        Map<String,Double> stats=new HashMap<>();
        StatFilter.add(stats,"+20% Fire Resistance");
        StatFilter.add(stats,"10% Fire Resistance");
        StatFilter.add(stats,"+2 to All Skills");
        StatFilter.add(stats,"-15% Recharge");
        assert new StatFilter("fire resistance >= 30%, all skills = 2, recharge < 0").matches(stats);
        assert !new StatFilter("fire resistance > 30").matches(stats);
        assert !new StatFilter("all skills >= 2%").matches(stats);
        assert !new StatFilter("armor <= 10").matches(stats);
        JSONObject data=new JSONObject("{names:{a:A,b:B,x:X,y:Y,f:F,g:G},pieces:{a:3},"
            +"sets:[[Set,[a,b]]],grail:[[b,Epic,Weapon]],recipes:[[f,x,[a,y],100],[g,y,[a,b],10]]}");
        Book book=new Book(data);
        List<JSONArray> rows=new ArrayList<>();
        for(String id:new String[]{"f","g","b"})rows.add(row(id,1,1));
        rows.add(row("a",1,3));
        JSONArray shared=row("a",1,3).put(1,"Components").put(2,"Page 2");
        assert ItemFilter.matches(Collections.emptySet(),"Components",shared);
        assert !ItemFilter.matches(Collections.emptySet(),"Bank",shared);
        rows.add(shared);
        book.load(rows,Collections.singleton("Components"));
        assert book.stock.get("a")==3 && book.stock.size()==1;
        book.load(rows,Collections.singleton("Hero"));
        assert book.recipes.stream().filter(e->e.have==0).count()==1;
        assert book.sets.get(0).have==2;
        assert book.grail.get(0).have==1;
        rows.add(row("a",3,1));
        book.load(rows,Collections.singleton("Hero"));
        assert book.recipes.stream().filter(e->e.have==0).count()==2;
        book.load(rows,Collections.singleton("Other"));
        assert book.grail.get(0).have==0;
        assert book.recipes.stream().noneMatch(e->e.have==0);
        System.out.println("Ledger model checks passed");
    }
}
