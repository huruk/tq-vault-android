from attributes import stats, pet_stats, granted_stats, skill_paths, duplicates, level_data, derived_level, attribute_count
from catalog import catalog
import base64, gzip, io, json, re, shutil, struct, subprocess, tempfile, zipfile, zlib
from pathlib import Path
from collections import Counter

ADB = shutil.which("adb") or str(Path(tempfile.gettempdir())/"platform-tools/adb.exe")
APP = "local.tq.catalog"
ROOT = "/sdcard/Android/data/com.dotemu.titanquest/files/Preferences/SaveData/Main"

def adb(*args, **kw):
    return subprocess.check_output([ADB,*args], **kw)

def uint(data, pos):
    return struct.unpack_from("<I", data, pos)[0]

def string(data, pos):
    size = uint(data,pos)
    return data[pos+4:pos+4+size].decode("latin1"), pos+4+size

def translations(data):
    _,_,count,_,parts,names,start = struct.unpack_from("<7I",data)
    tags = {}
    for i in range(count):
        entry = start+parts+names+44*i
        chunks, first = struct.unpack_from("<II",data,entry+28)
        buf = bytearray()
        for j in range(first, first+chunks):
            offset,size,raw = struct.unpack_from("<III",data,start+j*12)
            piece = data[offset:offset+size]
            buf.extend(piece if size==raw else zlib.decompress(piece))
        for line in buf.decode("utf-16-le",errors="replace").splitlines():
            key,sep,value = line.lstrip("\ufeff").partition("=")
            if sep:
                tags[key.strip().lower()] = value.strip()
    return tags

def records(data, wanted, include_items=True):
    table,_,count,pos = struct.unpack_from("<4I",data,4)
    strings = []
    n = uint(data,pos)
    pos += 4
    for _ in range(n):
        s,pos = string(data,pos)
        strings.append(s)
    for _ in range(count):
        name = strings[uint(data,table)].lower()
        kind,table = string(data,table+4)
        off,size = struct.unpack_from("<II",data,table)
        table += 16
        if name not in wanted and (not include_items or ("\\item" not in name and "\\sets\\" not in name)):
            continue
        blob = zlib.decompress(data[24+off:24+off+size])
        p, fields = 0, {}
        while p < len(blob):
            typ,num,key = struct.unpack_from("<HHI",blob,p)
            if typ==2 and num:
                if strings[key]=="setMembers":
                    fields["setMembers"]=[strings[i] for i in struct.unpack_from("<"+str(num)+"I",blob,p+8)]
                else:
                    fields[strings[key]] = strings[uint(blob,p+8)]
            elif typ in (0,1) and num:
                vals = struct.unpack_from("<"+str(num)+("i" if typ==0 else "f"),blob,p+8)
                if any(vals):
                    fields[strings[key]] = vals
            p += 8+4*num
        yield name,fields

def inventory(data,hero=None,bank=None,attached=None):
    if bank is None:
        start = data.index(b"myPlayerName")+12
        hero = data[start+4:start+4+4*uint(data,start)].decode("utf-32-le").strip("\0")
    elif not hero:
        raise ValueError("A bank must belong to a character")
    bag = 0
    rows = []
    if bank is not None:
        def keyed_int(key):
            for m in re.finditer(re.escape(key),data):
                if m.start()>=4 and uint(data,m.start()-4)==len(key) and m.end()+4<=len(data):
                    yield uint(data,m.end())
        groups=list(keyed_int(b"numItems")); stacks=list(keyed_int(b"stackCount"))
        if not groups or len(groups)!=1 or groups[0]!=len(stacks) or any(n>10000 for n in stacks) or b"stashVersion" not in data or b"sackHeight" not in data or b"end_block" not in data:
            raise ValueError("Invalid bank save. Previous inventory retained.")
        expected=sum(n+1 for n in stacks)
    pattern=rb"baseName" if bank is not None else rb"tempBool|equipmentCtrlIOStreamVersion|baseName"
    for m in re.finditer(pattern,data):
        if uint(data,m.start()-4)!=len(m[0]):
            continue
        if m[0]==b"tempBool":
            bag += 1
        elif m[0].startswith(b"equipment"):
            bag = 0
        else:
            base,p = string(data,m.end())
            if not base:
                continue
            ids = [base.lower()]
            for field in (b"prefixName", b"suffixName", b"relicName"):
                assert data[p+4:p+4+len(field)]==field
                val,p = string(data,p+4+len(field))
                ids.append(val.lower())
            extra = ["","",""]
            levels = [1,1]
            for field in ("relicBonus","seed","var1","relicName2","relicBonus2","var2"):
                if data[p+4:p+4+len(field)]!=field.encode():
                    break
                p += 4+len(field)
                if field in ("seed","var1","var2"):
                    if field!="seed":
                        levels[int(field[-1])-1]=max(1,uint(data,p))
                    p += 4
                else:
                    val,p = string(data,p)
                    extra[("relicBonus","relicName2","relicBonus2").index(field)]=val.lower()
            ids.extend(extra)
            if attached is not None and not bag and data[p+4:p+13]==b"end_block" and data[p+21:p+33]==b"itemAttached" and uint(data,p+33)==1:
                attached.append([x.replace("/",chr(92)) for x in ids]+[levels[0] if ids[3] else 1,levels[1] if ids[5] else 1])
            place="Bank "+str(bank+1) if bank is not None else ("Equipped" if not bag else "Bag "+str(bag))
            rows.append([hero, place, *[x.replace("/", chr(92)) for x in ids],*levels])
    if bank is not None and len(rows)!=expected:
        raise ValueError("Incomplete bank save. Previous inventory retained.")
    return rows

def character_info(data):
    text=data.decode("latin1")
    def field(marker):
        match=re.search(marker,text)
        if not match or match.start()<4 or uint(data,match.start()-4)!=len(marker): return 0
        return uint(data,match.end())
    pos=text.index("myPlayerName")+12
    length=uint(data,pos)
    name=data[pos+4:pos+4+4*length].decode("utf-32le").rstrip("\0")
    paths={"warfare":"Warfare","defensive":"Defense","hunting":"Hunting","stealth":"Rogue","earth":"Earth","storm":"Storm","nature":"Nature","spirit":"Spirit","dream":"Dream","runemaster":"Rune","neidan":"Neidan"}
    masteries=set()
    skill_levels={}
    for m in re.finditer("skillName",text):
        if m.start()<4 or uint(data,m.start()-4)!=9 or m.end()+4>len(data): continue
        n=uint(data,m.end()); start=m.end()+4
        if n<1 or n>512 or start+n+18>len(data): continue
        path=data[start:start+n].decode("latin1").lower().replace("/",chr(92))
        folder=path.split(chr(92))[-2] if chr(92) in path else ""
        filename=path.split(chr(92))[-1]
        tail=start+n
        if uint(data,tail)==10 and data[tail+4:tail+14]==b"skillLevel":
            level=uint(data,tail+14)
            if not 0<level<1000:continue
            skill_levels[path]=level
            if folder in paths and filename in (folder+"mastery.dbr","runemaster_mastery.dbr"):
                masteries.add(paths[folder])
    result={"name":name,"level":field("playerLevel"),"masteries":sorted(masteries),"skills":skill_levels}
    anchor=data.find(b"modifierPoints")
    block=re.search(rb"(?:\x04\0\0\0temp.{4}){5}",data[anchor:anchor+256],re.S)
    if anchor>=0 and block:
        base=[struct.unpack_from("<f",block[0],12*i+8)[0] for i in range(5)]
        if all(0<x<100000 for x in base):result["baseStats"]=base
    return result

def shared_inventory():
    folder=ROOT.rsplit("/",1)[0]+"/Sys"
    files=set(adb("shell","if test -d "+folder+"; then ls "+folder+"; fi").decode().splitlines())
    result=[]
    for slot,filename in enumerate(("winsys.dxg","0miscsys.dxg","1miscsys.dxg","2miscsys.dxg")):
        if filename not in files:
            continue
        data=adb("exec-out","cat",folder+"/"+filename)
        for row in inventory(data,"Components" if slot else "Shared stash",0):
            row[1]="Page "+str(slot) if slot else "Transfer"
            result.append(row)
    return result

if __name__=="__main__":
    files = adb("shell", "ls "+ROOT+"/*/Player.chr").decode().splitlines()
    rows = []
    characters = []
    bank_files=set(adb("shell","find "+ROOT+" -maxdepth 2 -name '*winsys.dxg' -type f").decode().splitlines())
    for path in files:
        save=adb("exec-out","cat",path)
        character=character_info(save)
        character["attached"]=[]
        rows.extend(inventory(save,attached=character["attached"]))
        characters.append(character)
        folder=path.rsplit("/",1)[0]
        for slot in range(3):
            bank_path=folder+"/"+str(slot)+"winsys.dxg"
            if bank_path in bank_files:
                rows.extend(inventory(adb("exec-out","cat",bank_path),character["name"],slot))
    rows.extend(shared_inventory())
    print(len(files),len(rows),Counter(r[0] for r in rows))
    wanted = {x for r in rows for x in r[2:-2] if x}

    packages = adb("shell","pm path com.dotemu.titanquest").decode().splitlines()
    def asset(split, name):
        remote = next(p[8:] for p in packages if p.endswith("/split_AP_"+split+".apk"))
        with tempfile.TemporaryDirectory() as folder:
            apk = Path(folder)/"part.apk"
            adb("pull",remote,str(apk))
            with zipfile.ZipFile(apk) as archive:
                return archive.read("assets/"+name)

    tags = translations(asset("translations","text_en.arc"))
    data = asset("database","database/database.arz")
    db = dict(records(data,wanted))
    cost_ids={f.get("itemCostName","").lower().replace("/",chr(92)) for f in db.values()}
    db.update(records(data,cost_ids|{"records\\game\\itemcost.dbr"},False))
    book=catalog(db,tags)
    print("Catalog", {k:len(v) for k,v in book.items()})
    game_items={k:v for k,v in db.items() if k in wanted or
                v.get("Class","").startswith(("Weapon","Armor","Item","QuestItem","LootRandomizer","OneShot"))}
    costs=db
    def product_level(f):
        product=f.get("artifactName","").lower().replace("/",chr(92))
        return int(costs.get(product,{}).get("levelRequirement",(0,))[0])
    db=game_items
    db.update(records(data,skill_paths(game_items),False))

    def label(key):
        f = db.get(key,{})
        def tag(field):
            return tags.get(f.get(field,"").lower(),"")
        name = tag("itemNameTag") or tag("lootRandomizerName") or tag("description")
        if not name and key:
            name = f.get("FileDescription") or key.split(chr(92))[-1][:-4]

        return re.sub(r"\{\^.*?\}", "", " ".join(filter(None,[tag("itemQualityTag"),tag("itemStyleTag"),name]))).strip()

    # The phone reads only entries referenced by current saves.
    cache=io.BytesIO()
    with gzip.GzipFile(fileobj=cache,mode="wb") as stream:
        for k,f in db.items():
            cls=f.get("Class","")
            if cls.startswith("Skill") and k not in wanted:
                continue
            depth=min(10,int(f.get("completedRelicLevel",(1,))[0])) if cls in ("ItemRelic","ItemCharm") else 1
            levels=[]
            for level in range(1,max(1,depth)+1):
                req=f.get("levelRequirement",(0,))
                levels.append([max(product_level(f),int(req[min(level,len(req))-1])),stats(f,tags,db,level),pet_stats(f,tags,db,level),granted_stats(f,tags,db,level)])
            record=[label(k),cls,f.get("itemClassification",""),levels,*level_data(f,costs)]
            stream.write((k+"\t"+json.dumps(record,ensure_ascii=True)+"\n").encode("utf8"))
    labels = {k:label(k) for k in wanted|{""}}
    for row in rows:
        if not row[5] and db.get(row[2],{}).get("Class") not in ("ItemRelic","ItemCharm"):
            row[-2]=1
        if not row[7]:
            row[-1]=1
    result = []
    requirements = []
    for (hero,bag,base,pre,suf,relic,bonus,second,bonus2,lvl,lvl2),qty in Counter(map(tuple,rows)).items():
        f = db.get(base,{})
        title = " ".join(labels[k] for k in (pre,base,suf) if k)
        quality = f.get("itemClassification","")
        if quality in ("Common","Normal","Magical",""):
            for k in (pre,suf):
                if db.get(k,{}).get("itemClassification")=="Rare":
                    quality="Rare"
        sections = {}
        required = product_level(f)
        for key,source,level in [(base,"Base",lvl if f.get("Class") in ("ItemRelic","ItemCharm") else 1),(pre,"Prefix",1),(suf,"Suffix",1),
                                 (relic,"Relic",lvl),(bonus,"Completion",1),
                                 (second,"Second relic",lvl2),(bonus2,"Second completion",1)]:
            if key:
                values=db.get(key,{}).get("levelRequirement",(0,))
                required=max(required,int(values[min(level,len(values))-1]))
                lines=stats(db.get(key,{}),tags,db,level)
                title_source=source if "Completion" in source else source+" · "+labels[key]
                if lines:
                    sections[title_source]=lines
                effects=granted_stats(db.get(key,{}),tags,db,level)
                if effects:
                    sections["Granted skill effects ? "+title_source]=effects
                pets=pet_stats(db.get(key,{}),tags,db,level)
                if pets:
                    sections["Bonus to All Pets · "+title_source]=pets
        sockets=" / ".join(labels[k] for k in (relic,second) if k)
        count,ilvl,eq=level_data(f,costs)
        count+=sum(attribute_count(db.get(k,{})) for k in (pre,suf))
        derived=derived_level(count,ilvl,eq)
        requirements.append((max(required,derived),lvl,derived>required))
        result.append([title,hero,bag,qty,quality,f.get("Class",""),sockets,base,sections,[base,pre,suf]])
    duplicates(result)
    for row,required in zip(result,requirements):
        row.extend(required)
    if not result:
        raise ValueError("Empty inventory")
    result.sort(key=lambda r:(r[0].lower(),r[1],r[2]))
    print(len(result),"groups",Counter(r[4] for r in result))
    # The installed catalog supplies the mastery layout for both import paths.
    tree_names=["Warfare","Defense","Earth","Storm","Rogue","Hunting","Spirit","Nature","Dream","Rune","Neidan"]
    strings=[]
    pos=uint(data,16); count=uint(data,pos); pos+=4
    for _ in range(count):
        value,pos=string(data,pos); strings.append(value.lower())
    tree_paths=[]
    for i in range(1,12):
        root=("records\\ingameui\\player skills\\" if i<=8 else
              "records\\xpack\\ui\\skills\\" if i==9 else
              "records\\xpack"+("2" if i==10 else "4")+"\\ui\\skills\\")
        tree_paths.append(root+"mastery "+str(i)+"\\")
    wanted_ui={x for x in strings if any(re.fullmatch(re.escape(root)+r"skill[0-9]+\.dbr",x) for root in tree_paths)}
    ui=dict(records(data,wanted_ui,False))
    skill_ids={f.get("skillName","").lower().replace("/",chr(92)) for f in ui.values()}
    definitions=dict(records(data,skill_ids,False))
    trees={name:[] for name in tree_names}
    for path,node in ui.items():
        index=next((i for i,root in enumerate(tree_paths) if path.startswith(root)),None)
        skill_id=node.get("skillName","").lower().replace("/",chr(92))
        if index is None or skill_id not in definitions:continue
        definition=definitions[skill_id]
        title=tags.get(definition.get("skillDisplayName","").lower(),"") or skill_id.split(chr(92))[-1].removesuffix(".dbr")
        trees[tree_names[index]].append({"id":skill_id,"name":title,"x":int(node.get("bitmapPositionX",(0,))[0]),"y":int(node.get("bitmapPositionY",(0,))[0]),"max":int(definition.get("skillMaxLevel",(0,))[0])})
    book["skillTrees"]=trees
    book["items"]=result
    book["characters"]=characters
    payload = json.dumps(book).encode()
    adb("shell","am","force-stop",APP)
    adb("shell","-T","run-as",APP,"sh","-c","'base64 -d > records.tmp'",input=base64.b64encode(cache.getvalue()))
    if adb("exec-out","run-as",APP,"cat","records.tmp")!=cache.getvalue():
        raise IOError("Catalog transfer failed")
    adb("shell","run-as",APP,"mv","records.tmp","records.gz")
    adb("shell","-T","run-as",APP,"tee","incoming",input=payload)
    if adb("exec-out","run-as",APP,"cat","incoming")!=payload:
        raise IOError("Transfer failed")
    adb("shell","run-as",APP,"mv","incoming","items.json")
    adb("shell","am","start","-n",APP+"/.Main")


