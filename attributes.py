"""Readable database stats. Individual random rolls are not simulated."""
import re
from collections import Counter

def skill_paths(db):
    return {v.lower().replace("/", "\\") for f in db.values() for k,v in f.items()
            if k.startswith(("augmentSkillName","augmentMasteryName","itemSkillName","petBonusName"))
            and isinstance(v,str) and v}

def words(key):
    return re.sub(r"(?<=[a-z])(?=[A-Z])"," ",key).replace("_"," ").strip().title()

def pet_stats(fields,tags,db,level=1):
    path=fields.get("petBonusName","").lower().replace("/", "\\")
    return [s for s in stats(db.get(path,{}),tags,db,level) if not s.startswith("Requires ")] if path else []

def granted_stats(fields,tags,db,level=1):
    path=fields.get("itemSkillName","").lower().replace("/", "\\")
    if not path or path not in db:
        return []
    levels=fields.get("itemSkillLevel",(1,))
    skill_level=max(1,int(levels[min(level,len(levels))-1]))
    return ["Skill level "+str(skill_level)]+stats(db[path],tags,db,skill_level)

def stats(fields,tags,db,level=1):
    def value(k):
        seq=fields.get(k,(0,))
        return seq[min(max(level,1),len(seq))-1]
    def skill(k):
        path=fields.get(k,"").lower().replace("/", "\\")
        target=db.get(path,{})
        name=tags.get(target.get("skillDisplayName","").lower())
        return name or words(path.split("\\")[-1].split(".")[0]).replace("Studyprey","Study Prey")
    lines=[]
    for k,seq in fields.items():
        if k=="itemSkillName" and seq:
            lines.append("Grants skill · "+skill(k))
        if not isinstance(seq,tuple) or not value(k):
            continue
        n=value(k)
        if k.startswith("augment"):
            target="All Skills" if k=="augmentAllLevel" else skill(k.replace("Level","Name"))
            if target:
                lines.append(f"+{n:g} to "+target+(" Mastery" if "Mastery" in k and "mastery" not in target.lower() else ""))
            continue
        if k.endswith("Requirement"):
            lines.append("Requires "+words(k[:-11])+f" {n:g}")
            continue
        if not k.startswith(("character","defensive","offensive","retaliation","block","racialBonus","bonus","skillCooldown","skillMana","projectile")):
            continue
        if k.endswith("Max") and value(k[:-3]+"Min"):
            continue
        num=f"{n:.4g}"
        if k.endswith("Min"):
            high=value(k[:-3]+"Max")
            if high and high!=n:
                num+=f"–{high:.4g}"
            k=k[:-3]
        tag=k.lower().replace("defensive","defense",1) if k.startswith("defensive") else k.lower()
        if k.startswith(("offensive","retaliation")):
            tag=re.sub("^offensive","damage",tag).replace("slow","duration",1)
            if tag.endswith("modifier"):
                tag=re.sub("^(damage|retaliation)(duration)?(.*)modifier$",r"\1\2modifier\3",tag)
        if k=="defensiveProtection":
            lines.append(num+" Armor")
            continue
        if tag=="damagepierceratio":
            tag="damagebasepierceratio"
        if k.endswith("Chance"):
            lines.append(num+"% chance: "+words(k[:-6]))
            continue
        if k.endswith("Duration") and k.startswith("offensive"):
            lines.append(num+" s "+words(k[9:-8])+" duration")
            continue
        if k=="offensiveTotalDamageModifier":
            tag="xtagdamagemodifiertotaldamage"
        template=tags.get(tag,"")
        if template and template.count("{")==1 and "{%" in template:
            lines.append(re.sub(r"\{%[^}]+\}",lambda m:("+" if "+" in m[0] and n>0 else "")+num,template))
        elif template and "{" not in template:
            lines.append(num+("" if template.startswith("%") else " ")+template)
        else:
            lines.append(num+" "+words(k.removeprefix("character")))
    return lines

def duplicates(rows):
    # Ignore rolls and socket contents, preserve magical affixes.
    counts=Counter()
    for r in rows:
        counts[tuple(r[9])] += r[3]
    ids={key:i for i,key in enumerate(counts)}
    for r in rows:
        key=tuple(r[9])
        r[9]=counts[key]
        r.append(ids[key])
def attribute_count(fields):
    groups=set()
    for k,v in fields.items():
        if k in ("itemSkillName","petBonusName","skillName"):
            groups.add(k)
            continue
        if not isinstance(v,tuple) or "Chance" in k or "Duration" in k:
            continue
        if k.startswith(("offensiveBase","defensiveAbsorption","offensiveTotalDamageGlobal","offensiveTotalDamageXOR")) or k in (
                "characterBaseAttackSpeed","offensivePhysicalMin","offensivePhysicalMax","defensiveProtection","defensiveBlock"):
            continue
        if k.endswith("DamageQualifier"):
            groups.add("qualifier")
        elif k.startswith(("offensive","retaliation")):
            groups.add(re.sub(r"(DrainMin|DrainMax|Min|Max|DamageRatio|Global|XOR)$","",k))
        elif k.startswith(("character","defensive","augment","racialBonus","skillCooldown","skillMana")) or k in ("skillProjectileSpeedModifier","attributeScalePercent"):
            groups.add(k)
    return len(groups)

def level_data(f,db):
    slot=f.get("Class","").split("_")[-1]
    if slot=="RangedOneHand":
        slot="Bow"
    cost=db.get(f.get("itemCostName","").lower().replace("/",chr(92)),db.get("records\\game\\itemcost.dbr",{}))
    level=int(f.get("itemLevel",(0,))[0])
    eq=cost.get(slot[:1].lower()+slot[1:]+"LevelEquation","") if level and not f.get("levelRequirement") else ""
    return attribute_count(f),level,eq

def derived_level(count,level,eq):
    import math
    expr=eq.replace(" ","")
    if expr=="itemLevel-1":
        return max(0,level-1)
    if expr=="((itemLevel-4)+(totalAttCount/2))*0.9":
        return max(0,math.ceil((2*(level-4)+count)*9/20))
    if expr=="21+(((itemLevel-30)*0.5)+(totalAttCount*0.75))":
        return math.ceil(21+(level-30)*0.5+count*0.75)
    if expr in ("25+(((itemLevel-30)*0.4)+(totalAttCount*0.75)))","25+(((itemLevel-30)*0.4)+(totalAttCount*0.75))"):
        return math.ceil(25+(level-30)*0.4+count*0.75)
    return 0
