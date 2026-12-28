"""Catalog from the local game version. Only include named records."""
import re

def path(s):
    return s.lower().replace("/", "\\")

def catalog(db, tags):
    names, grail, recipes, sets = {}, [], [], []
    for key,f in db.items():
        for field in ("itemNameTag","description","setName"):
            text=tags.get(f.get(field,"").lower(),"")
            if text and "placeholder" not in text.lower():
                names[key]=re.sub(r"\{\^.*?\}","",text).strip()
                break
    used=set()
    for key,name in names.items():
        f=db[key]
        cls=f.get("Class","")
        rarity=f.get("itemClassification")
        if cls.startswith(("Armor","Weapon")) and rarity in ("Epic","Legendary"):
            grail.append([key,rarity,cls])
            used.add(key)
        if "setMembers" in f and "setName" in f:
            members=[path(k) for k in f["setMembers"]]
            if len(members)>1:
                sets.append([name,members])
                used.update(members)
        if cls=="ItemArtifactFormula" and "artifactName" in f:
            product=path(f["artifactName"])
            ingredients=[path(f["reagent%dBaseName"%i]) for i in range(1,4)]
            recipes.append([key,product,ingredients,int(f.get("artifactCreationCost",(0,))[0])])
            used.update([key,product,*ingredients])
    return dict(names={k:names.get(k) or db.get(k,{}).get("FileDescription") or k.split("\\")[-1][:-4] for k in used},
                grail=sorted(grail),recipes=sorted(recipes),sets=sorted(sets),
                pieces={k:int(db[k]["completedRelicLevel"][0]) for k in used if "completedRelicLevel" in db.get(k,{})})
