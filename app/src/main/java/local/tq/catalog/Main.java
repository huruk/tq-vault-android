package local.tq.catalog;

import android.app.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import android.text.*;
import java.util.*;
import java.io.*;
import java.nio.file.Files;
import org.json.*;

public class Main extends Activity {
    final int gold=0xffffce80, muted=0xffafc4c4;
    final List<JSONArray> all=new ArrayList<>(), visible=new ArrayList<>();
    final Set<String> heroes=new TreeSet<>(), selected=new HashSet<>(), storage=new HashSet<>();
    final Map<Integer,Integer> counts=new HashMap<>();
    final Map<Integer,String> badges=new HashMap<>();
    final Set<String> itemChoices=new HashSet<>();
    String location="Anywhere";
    TextView summary, owner, category;
    EditText search;
    String scope="All";
    final Map<JSONArray,String[]> index=new IdentityHashMap<>();
    final Map<Integer,List<JSONArray>> locations=new HashMap<>();

    int minLevel, maxLevel;
    TextView levelButton;
    final Map<JSONArray,Integer> levels=new IdentityHashMap<>();

    EditText levelInput(String hint,int current){
        EditText box=new EditText(this);
        box.setHint(hint);
        box.setContentDescription(hint);
        box.setInputType(InputType.TYPE_CLASS_NUMBER);
        box.setFilters(new InputFilter[]{new InputFilter.LengthFilter(3)});
        if(current>0)box.setText(Integer.toString(current));
        box.setSelectAllOnFocus(true);
        return box;
    }
    int readLevel(EditText box){
        return box.length()==0?0:Integer.parseInt(box.getText().toString());
    }
    void chooseLevels(){
        LinearLayout fields=new LinearLayout(this);
        fields.setPadding(dp(20),dp(10),dp(20),0);
        EditText low=levelInput("Min",minLevel), high=levelInput("Max",maxLevel);
        for(EditText box:new EditText[]{low,high})
            fields.addView(box,new LinearLayout.LayoutParams(0,-2,1));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Required level")
            .setView(fields).setNegativeButton("Cancel",null)
            .setNeutralButton("Clear",(d,i)->{minLevel=maxLevel=0;refresh();})
            .setPositiveButton("Apply",null).create();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        high.requestFocus();
        dialog.show();
        Button apply=dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        apply.setOnClickListener(v->{
            int lo=readLevel(low), hi=readLevel(high);
            if(hi>0 && lo>hi){
                high.setError("Max must be at least "+lo);
                return;
            }
            minLevel=lo;
            maxLevel=hi;
            refresh();
            dialog.dismiss();
        });
        high.setOnEditorActionListener((v,id,event)->{apply.performClick();return true;});
    }
    void indexRow(JSONArray r){
        int required=r.optInt(11);
        Map<String,Double> values=new HashMap<>();
        numbers.put(r,values);
        JSONObject sections=r.optJSONObject(8);
        StringBuilder stats=new StringBuilder(), skills=new StringBuilder(), pets=new StringBuilder();
        if(sections!=null) for(Iterator<String> keys=sections.keys();keys.hasNext();){
            String section=keys.next();
            boolean pet=section.startsWith("Bonus to All Pets · ");
            JSONArray lines=sections.optJSONArray(section);
            for(int i=0;i<lines.length();i++){
                String line=lines.optString(i);
                // Support snapshots from before the numeric level field.
                if(r.length()<12 && line.matches("Requires Level [0-9]+"))
                    required=Math.max(required,Integer.parseInt(line.substring(15)));
                if(section.startsWith("Granted skill effects ? ")){
                    stats.append(line).append(" ");
                    continue;
                }
                StatFilter.add(values,line,pet);
                if(pet){
                    pets.append(line).append(" ");
                    continue;
                }
                stats.append(line).append(" ");
                if(line.matches("\\+\\d+ to .*")) skills.append(line).append(" ");
            }
        }
        if(required>0)stats.append("Requires Level ").append(required);
        String text=r.optString(0)+" "+r.optString(1)+" "+r.optString(2)+" "+r.optString(4)+" "+r.optString(5)+" "+r.optString(6)+" "+r.optString(7)+" "+stats+" "+pets;
        levels.put(r,required);
        index.put(r,new String[]{text.toLowerCase(Locale.ROOT),stats.toString().toLowerCase(Locale.ROOT),skills.toString().toLowerCase(Locale.ROOT),skills.toString().trim(),pets.toString().toLowerCase(Locale.ROOT)});

    }
    String levelLabel(JSONArray r){
        int level=levels.get(r);
        if(level==0)return "No listed level";
        String label=r.optString(5).equals("ItemArtifactFormula")?"Artifact level ":"Requires level ";
        return label+level+(r.optBoolean(13)?" (est.)":"");
    }
    final Map<JSONArray,CharSequence> previews=new IdentityHashMap<>();

    void previewGroup(SpannableStringBuilder out,String heading,List<String> values,int color){
        for(String value:values){
            if(out.length()>0)out.append("\n");
            int start=out.length();
            out.append(heading).append(value);
            out.setSpan(new android.text.style.BulletSpan(dp(5),color),start,out.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            out.setSpan(new android.text.style.ForegroundColorSpan(color),start,out.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    CharSequence gearPreview(JSONArray row,boolean includeRequirements){
        JSONObject sections=row.optJSONObject(8);
        if(sections==null)return "";
        List<String> bonuses=new ArrayList<>(),stats=new ArrayList<>(),pets=new ArrayList<>(),
            effects=new ArrayList<>(),requirements=new ArrayList<>();
        for(Iterator<String> keys=sections.keys();keys.hasNext();){
            String section=keys.next();
            JSONArray lines=sections.optJSONArray(section);
            for(int i=0;lines!=null&&i<lines.length();i++){
                String value=lines.optString(i).trim();
                if(value.isEmpty()||value.startsWith("Requires Level "))continue;
                if(section.startsWith("Bonus to All Pets"))pets.add(value);
                else if(section.startsWith("Granted skill effects"))effects.add(value);
                else if(value.startsWith("Requires ")){
                    if(includeRequirements)requirements.add(value.substring(9));
                }else if(value.matches("\\+\\d+ to .*")||value.startsWith("Grants skill"))bonuses.add(value);
                else stats.add(value);
            }
        }
        SpannableStringBuilder out=new SpannableStringBuilder();
        previewGroup(out,"",bonuses,gold);
        previewGroup(out,"",stats,0xffd2e4e4);
        previewGroup(out,"Pets · ",pets,0xff81ebc7);
        previewGroup(out,"Skill effect · ",effects,0xffcebafa);
        previewGroup(out,"Requires · ",requirements,muted);
        if(out.length()>0)out.setSpan(new android.text.style.AbsoluteSizeSpan(
            Math.round(12*getResources().getDisplayMetrics().scaledDensity)),0,out.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return new SpannedString(out);
    }

    void details(JSONArray r){
        StringBuilder msg=new StringBuilder(r.optString(1)+"  ·  "+r.optString(2)+"  ×"+r.optInt(3));
        msg.append("\n").append(levelLabel(r));
        JSONObject sections=r.optJSONObject(8);
        if(sections!=null && sections.length()>0){
            msg.append("\n\nDatabase values · individual rolls may vary");
            for(Iterator<String> keys=sections.keys();keys.hasNext();){
                String key=keys.next();
                msg.append("\n\n").append(key);
                JSONArray lines=sections.optJSONArray(key);
                for(int i=0;i<lines.length();i++) msg.append("\n•  ").append(lines.optString(i));
            }
        }else msg.append("\n\nNo indexed stats for this item.");
        if(counts.getOrDefault(r.optInt(10),0)>1){
            msg.append("\n\n").append(counts.get(r.optInt(10))).append(" copies in selection · same base and affixes\nRolls and sockets may differ.");
            for(JSONArray other:locations.get(r.optInt(10))){
                msg.append("\n").append(other.optString(1)).append("  ·  ").append(other.optString(2)).append("  ×").append(other.optInt(3));
            }
        }
        new AlertDialog.Builder(this).setTitle(r.optString(0)).setMessage(msg).setPositiveButton("Close",null).show();
    }
    int icon(String type){
        String key;
        switch(type.substring(type.lastIndexOf('_')+1)){
            case "UpperBody":key="armor";break;
            case "LowerBody":key="boots";break;
            case "Forearm":key="cuff";break;
            case "Head":key="helmet";break;
            case "RangedOneHand":key="throw";break;
            case "PotionMana":case "PotionHealth":case "Dye":key="potion";break;
            case "ItemArtifactFormula":case "QuestItem":key="scroll";break;
            case "ItemCharm":key="charm";break;
            case "ItemRelic":key="relic";break;
            default:key=type.substring(type.lastIndexOf('_')+1).toLowerCase(Locale.ROOT);
        }
        int id=getResources().getIdentifier("ic_"+key,"drawable",getPackageName());
        return id==0?getResources().getIdentifier("ic_gem","drawable",getPackageName()):id;
    }
    Book book;
    final Map<JSONArray,Map<String,Double>> numbers=new IdentityHashMap<>();
    StatFilter statFilter=new StatFilter("");
    String expression="";
    TextView statButton;
    void numeric(){
        EditText box=new EditText(this);
        box.setHint("fire resistance >= 30%");
        box.setText(expression);
        box.setSingleLine();
        box.setSelectAllOnFocus(true);
        box.setPadding(dp(20),dp(14),dp(20),dp(14));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Stat limits")
            .setMessage("Combine limits with commas. Example\narmor >= 30, pet damage >= 20%\n\nUses summed matching database lines. Add % for percentage bonuses only.")
            .setView(box).setPositiveButton("Apply",null).setNegativeButton("Cancel",null)
            .setNeutralButton("Clear",(d,i)->applyStats("")).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            try{applyStats(box.getText().toString().trim());dialog.dismiss();}
            catch(IllegalArgumentException e){box.setError("Try strength >= 10");}
        });
    }
    void applyStats(String text){
        statFilter=new StatFilter(text);
        expression=text;
        statButton.setText(text.isEmpty()?"Limits  +":"Limits  • "+statFilter.rules.size());
        statButton.setTextColor(text.isEmpty()?gold:0xff81ebc7);
        refresh();
    }

    int tab=0;
    String[] queries={"","","","",""};
    String[] modes={"All","All","All","All","Characters"};
    final String[][] options={{},{"All","Ready","Missing 1","Formula owned"},{"All","Started","Complete","Missing 1"},{"All","Owned","Missing","Epic","Legendary"},{"Characters","All combinations","Played","Missing"}};
    final String[] titles={"Items","Craft","Sets","Grail","Characters"};
    final TextView[] buttons=new TextView[5];
    TextView itemsTab;
    LinearLayout itemMenu;
    final List<Book.Entry> matches=new ArrayList<>();
    ListView list;
    LinearLayout tools;
    TextView progress,field;
    ProgressBar meter;
    LibraryRows libraryRows=new LibraryRows();

    void navigate(int next){
        queries[tab]=search.getText().toString();
        tab=next;
        for(int i=0;i<buttons.length;i++){
            buttons[i].setTextColor(i==tab?0xff102426:muted);
            buttons[i].setBackgroundColor(i==tab?gold:0xff162c31);
        }
        itemsTab.setTextColor(tab!=4?0xff102426:muted);
        itemsTab.setBackgroundColor(tab!=4?gold:0xff162c31);
        itemMenu.setVisibility(tab==4?View.GONE:View.VISIBLE);
        tools.setVisibility(tab==0?View.VISIBLE:View.GONE);
        levelButton.setVisibility(tab==0?View.VISIBLE:View.GONE);
        meter.setVisibility(tab==0?View.GONE:View.VISIBLE);
        progress.setVisibility(tab==0?View.GONE:View.VISIBLE);
        category.setText((tab==0?ItemFilter.label(itemChoices):modes[tab])+"  ▾");
        search.setHint(tab==0?"Search items, stats or skills":tab==1?"Artifact or ingredient":tab==2?"Set or piece":tab==4?"Character or mastery":"Equipment name or type");
        if(tab==0 && !scope.equals("All"))search.setHint(scope.equals("Pet bonuses")?"e.g. damage or speed":scope.equals("Stats")?"e.g. fire resistance":"e.g. Brimstone or +2");
        list.setAdapter(tab==0?adapter:libraryRows);
        search.setText(queries[tab]);
        list.setSelection(0);
        refresh();
    }
    void filterBook(){
        if(tab==4){filterCharacters();return;}
        List<Book.Entry> source=tab==1?book.recipes:tab==2?book.sets:book.grail;
        int completed=0;
        String q=search.getText().toString().toLowerCase(Locale.ROOT).trim();
        matches.clear();
        for(Book.Entry e:source){
            if(tab==1?e.have==0:e.have==e.total)completed++;
            switch(modes[tab]){
                case "Ready":if(e.have!=0)continue;break;
                case "Missing 1":if((tab==1?e.have:e.total-e.have)!=1)continue;break;
                case "Formula owned":if(e.total==0)continue;break;
                case "Started":if(e.have==0||e.have==e.total)continue;break;
                case "Complete":case "Owned":if(e.have!=e.total)continue;break;
                case "Missing":if(e.have>0)continue;break;
                case "Epic":case "Legendary":if(!e.info.startsWith(modes[tab]))continue;break;
            }
            if(!q.isEmpty()&&!(e.name+" "+e.info+" "+e.details).toLowerCase(Locale.ROOT).contains(q))continue;
            matches.add(e);
        }
        progress.setText((tab==1?"Recipes ready":tab==2?"Complete sets":"Holy Grail  ·  Epic + Legendary")+"    "+completed+" / "+source.size());
        meter.setMax(source.size());
        meter.setProgress(completed);
        summary.setText(source.isEmpty()?"Refresh via USB for the catalog":matches.size()+" results   ·   "+(tab==1?"Tap for ingredients":tab==2?"Tap for pieces":"Tap for locations"));
        libraryRows.notifyDataSetChanged();
    }
    void filterCharacters(){
        matches.clear();
        JSONArray chars=book.data.optJSONArray("characters");
        if(chars==null){
            progress.setText("Character details unavailable"); meter.setMax(1); meter.setProgress(0);
            summary.setText("Sync inventory to load character details"); libraryRows.notifyDataSetChanged(); return;
        }
        Map<String,List<String>> owners=new HashMap<>();
        List<Book.Entry> entries=new ArrayList<>();
        for(int i=0;i<chars.length();i++){
            JSONObject c=chars.optJSONObject(i); if(c==null)continue;
            String name=c.optString("name"); JSONArray a=c.optJSONArray("masteries");
            List<String> m=new ArrayList<>(); if(a!=null)for(int n=0;n<a.length();n++)m.add(a.optString(n));
            Collections.sort(m);
            String combo=m.isEmpty()?"No mastery chosen":String.join(" + ",m);
            String level=c.optInt("level")>0?"Level "+c.optInt("level"):"Level unknown";
            if(m.size()==2)owners.computeIfAbsent(combo,k->new ArrayList<>()).add(name);
            entries.add(new Book.Entry(name,level+"  ·  "+combo,combo,"character",1,1));
        }
        if(!modes[4].equals("Characters")){
            entries.clear();
            for(int i=0;i<CharacterLedger.NAMES.length;i++)for(int n=i+1;n<CharacterLedger.NAMES.length;n++){
                List<String> pair=new ArrayList<>(Arrays.asList(CharacterLedger.NAMES[i],CharacterLedger.NAMES[n]));
                Collections.sort(pair); String name=String.join(" + ",pair);
                List<String> who=owners.getOrDefault(name,Collections.emptyList());
                if(modes[4].equals("Played")&&who.isEmpty()||modes[4].equals("Missing")&&!who.isEmpty())continue;
                entries.add(new Book.Entry(name,who.isEmpty()?"Not yet played":String.join(", ",who),who.isEmpty()?"Not yet played":String.join(", ",who),"combo",who.isEmpty()?0:1,1));
            }
        }
        String q=search.getText().toString().trim().toLowerCase(Locale.ROOT);
        for(Book.Entry e:entries)if((e.name+" "+e.info).toLowerCase(Locale.ROOT).contains(q))matches.add(e);
        matches.sort(Comparator.comparing(e->e.name.toLowerCase(Locale.ROOT)));
        int total=CharacterLedger.NAMES.length*(CharacterLedger.NAMES.length-1)/2;
        progress.setText("Mastery combinations tried   "+owners.size()+" / "+total);
        meter.setMax(total); meter.setProgress(owners.size());
        summary.setText(matches.size()+" results  ·  Choose Characters to switch views");
        libraryRows.notifyDataSetChanged();
    }
    void openRow(int i){
        if(tab==0){details(visible.get(i));return;}
        Book.Entry e=matches.get(i);
        if(tab==4&&e.type.equals("character")){showCharacter(e.name);return;}
        new AlertDialog.Builder(this).setTitle(e.name).setMessage(e.info+"\n\n"+e.details).setPositiveButton("Close",null).show();
    }
    Map<String,int[]> gearRequirements;
    final Map<String,Attributes> estimates=new HashMap<>();
    static final String ATTR_NOTE="Estimates use database values. Random rolls and bonuses lost when swapping gear can change what you can equip.";
    void loadGear(Runnable ready){
        if(gearRequirements!=null){ready.run();return;}
        Set<String> ids=new HashSet<>();
        for(JSONArray r:all)if(Gear.wearable(r))ids.add(r.optString(7));
        AlertDialog wait=new AlertDialog.Builder(this).setMessage("Reading gear requirements…").show();
        setup.execute(()->{
            try{
                InstalledGame game=new InstalledGame(this);
                List<String> files=new ArrayList<>();
                if(game.app.splitSourceDirs!=null)Collections.addAll(files,game.app.splitSourceDirs);
                files.add(game.app.sourceDir);
                Map<String,Attributes> calculated=new HashMap<>();
                Map<String,int[]> result=Gear.load(files,ids,book.data.optJSONArray("characters"),calculated);
                runOnUiThread(()->{
                    if(isDestroyed())return;
                    gearRequirements=result;
                    estimates.putAll(calculated);
                    if(wait.isShowing()){wait.dismiss();ready.run();}
                });
            }catch(Exception ex){
                runOnUiThread(()->{
                    if(isDestroyed())return;
                    if(wait.isShowing()){wait.dismiss();ready.run();}
                    Toast.makeText(this,"Could not read gear requirements. Check the game installation.",Toast.LENGTH_LONG).show();
                });
            }
        });
    }
    void gearOptions(JSONObject hero){
        String name=hero.optString("name");
        int level=hero.optInt("level");
        if(level<1){Toast.makeText(this,"Sync to load character level",Toast.LENGTH_LONG).show();return;}
        String key="gear."+name+".";
        android.content.SharedPreferences prefs=getPreferences(0);
        LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(18),dp(8),dp(18),dp(12));
        RadioGroup modes=new RadioGroup(this);
        for(String mode:new String[]{"Ready now","Next upgrades","Build focused"}){
            RadioButton button=new RadioButton(this);
            button.setId(View.generateViewId());button.setText(mode);modes.addView(button);
        }
        panel.addView(modes);
        panel.addView(labelText("Required level",gold));
        LinearLayout range=new LinearLayout(this);
        EditText low=levelInput("Any minimum",0),high=levelInput("Maximum",0);
        range.addView(low,new LinearLayout.LayoutParams(0,-2,1));
        range.addView(high,new LinearLayout.LayoutParams(0,-2,1));panel.addView(range);
        TextView note=labelText("",muted);panel.addView(note);
        modes.setOnCheckedChangeListener((g,id)->{
            int mode=g.indexOfChild(g.findViewById(id));
            low.setText(mode==1?""+(level+1):level>5?""+(level-5):"");
            high.setText(""+(mode==1?level+5:level));
            note.setText(mode==2?"Looks for bonuses to your masteries, their skills or all skills.":"Clear the minimum to include gear with no listed level.");
        });
        modes.check(modes.getChildAt(0).getId());
        Set<String> gearTypes=new LinkedHashSet<>(Arrays.asList(Gear.TYPES));
        LinearLayout choices=new LinearLayout(this);
        choices.setOrientation(LinearLayout.VERTICAL);
        CheckBox allGear=new CheckBox(this);
        allGear.setText("All gear");
        allGear.setChecked(true);
        List<CheckBox> boxes=new ArrayList<>();
        LinearLayout line=new LinearLayout(this);
        choices.addView(line);
        line.addView(allGear,new LinearLayout.LayoutParams(0,dp(48),1));
        for(String option:Gear.TYPES){
            if(line.getChildCount()==2){
                line=new LinearLayout(this);
                choices.addView(line);
            }
            CheckBox box=new CheckBox(this);
            box.setText(option);
            box.setChecked(true);
            boxes.add(box);
            box.setOnCheckedChangeListener((button,on)->{
                if(on)gearTypes.add(option);else gearTypes.remove(option);
                allGear.setChecked(gearTypes.size()==Gear.TYPES.length);
                allGear.setError(null);
            });
            line.addView(box,new LinearLayout.LayoutParams(0,dp(48),1));
        }
        allGear.setOnClickListener(v->{
            boolean select=allGear.isChecked();
            for(CheckBox box:boxes)box.setChecked(select);
        });
        panel.addView(choices);
        EditText query=new EditText(this);query.setSingleLine();query.setHint("Name, rarity, stat or skill");panel.addView(query);
        Attributes estimate=estimates.get(name);
        panel.addView(labelText(estimate==null?"Current attributes":"Estimated attributes",gold));
        panel.addView(labelText("Edit to override. Clear a field to skip its check for this search.",muted));
        LinearLayout inputs=new LinearLayout(this);
        EditText[] stats=new EditText[3];
        for(int i=0;i<3;i++){
            String attr=Gear.ATTR[i];
            LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
            col.addView(labelText(attr,muted));
            stats[i]=levelInput(attr,prefs.getInt(key+attr,estimate==null?0:estimate.total(i)));
            stats[i].setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
            col.addView(stats[i]);inputs.addView(col,new LinearLayout.LayoutParams(0,-2,1));
        }
        panel.addView(inputs);
        if(estimate!=null){
            Button reset=new Button(this);reset.setText("Use calculated values");reset.setAllCaps(false);
            reset.setOnClickListener(v->{
                for(int i=0;i<3;i++)stats[i].setText(""+estimate.total(i));
            });
            panel.addView(reset);
            panel.addView(labelText(ATTR_NOTE,muted));
        }
        CheckBox banks=new CheckBox(this),worn=new CheckBox(this);
        banks.setText("Include character banks");banks.setChecked(true);
        worn.setText("Include gear worn by other characters");
        CheckBox shared=new CheckBox(this);
        shared.setText("Include shared stash");shared.setChecked(true);
        panel.addView(banks);panel.addView(shared);panel.addView(worn);
        ScrollView scroll=new ScrollView(this);scroll.addView(panel);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(name+" · Level "+level)
            .setView(scroll).setNegativeButton("Close",null).setPositiveButton("Find gear",null).show();
        dialog.getButton(-1).setOnClickListener(v->{
            if(gearTypes.isEmpty()){
                allGear.setError("Choose at least one gear type");
                scroll.smoothScrollTo(0,choices.getTop());
                Toast.makeText(this,"Choose at least one gear type",Toast.LENGTH_SHORT).show();
                return;
            }
            int min=readLevel(low),max=readLevel(high);
            if(max<1||min>max){high.setError("Enter a maximum at or above the minimum");return;}
            int[] totals=new int[3];int checked=0;
            android.content.SharedPreferences.Editor editor=prefs.edit();
            for(int i=0;i<3;i++){
                totals[i]=readLevel(stats[i]);if(totals[i]>0)checked++;
                String pref=key+Gear.ATTR[i];
                if(totals[i]==0||estimate!=null&&totals[i]==estimate.total(i))editor.remove(pref);
                else editor.putInt(pref,totals[i]);
            }
            editor.apply();
            Set<String> targets=new HashSet<>();
            JSONArray masteries=hero.optJSONArray("masteries");
            JSONObject trees=book.data.optJSONObject("skillTrees");
            for(int i=0;masteries!=null&&i<masteries.length();i++){
                String m=masteries.optString(i);
                targets.add(m.toLowerCase(Locale.ROOT)+" mastery");
                JSONArray nodes=trees==null?null:trees.optJSONArray(m);
                for(int j=0;nodes!=null&&j<nodes.length();j++)
                    targets.add(nodes.optJSONObject(j).optString("name").toLowerCase(Locale.ROOT));
            }
            List<JSONArray> results=new ArrayList<>();
            boolean focused=modes.getCheckedRadioButtonId()==modes.getChildAt(2).getId();
            String[] words=query.getText().toString().trim().toLowerCase(Locale.ROOT).split("\\s+");
            outer:for(JSONArray r:all){
                if(!Gear.wearable(r)||levels.get(r)<min||levels.get(r)>max)continue;
                if(!gearTypes.contains(ItemFilter.type(r.optString(5))))continue;
                if(r.optString(2).equals("Transfer")&&!shared.isChecked())continue;
                if(r.optString(2).startsWith("Bank")&&!banks.isChecked())continue;
                if(r.optString(2).equals("Equipped")&&(name.equals(r.optString(1))||!worn.isChecked()))continue;
                if(focused&&!Gear.relevant(index.get(r)[3],targets))continue;
                for(String word:words)if(!index.get(r)[0].contains(word))continue outer;
                int[] req=gearRequirements.get(r.optString(7));
                if(req==null?checked>0:!Gear.fits(req,totals))continue;
                results.add(r);
            }
            results.sort(Comparator.comparingInt((JSONArray r)->levels.get(r)).reversed());
            LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
            TextView status=labelText("Level "+min+"–"+max+" · "+checked+"/3 attributes checked\nRandom rolls, requirement reductions and lost gear bonuses can affect eligibility.",muted);
            status.setPadding(dp(16),dp(6),dp(16),dp(10));content.addView(status);
            ListView list=new ListView(this);
            list.setAdapter(new BaseAdapter(){
                public int getCount(){return results.size();}
                public JSONArray getItem(int i){return results.get(i);}
                public long getItemId(int i){return i;}
                public View getView(int i,View old,ViewGroup parent){
                    JSONArray r=getItem(i);
                    TextView line=old==null?label(15,0xffe5f5ee):(TextView)old;
                    line.setPadding(dp(16),dp(10),dp(12),dp(10));
                    line.setBackgroundColor(i%2==0?0xff12282d:0xff102329);
                    StringBuilder text=new StringBuilder(r.optString(0)).append("\n").append(levelLabel(r));
                    int[] req=gearRequirements.get(r.optString(7));
                    if(req==null)text.append(" · Unknown stats");
                    else for(int j=0;j<3;j++)if(req[j]!=0)text.append(" · ").append(Gear.ATTR[j],0,3).append(" ").append(req[j]<0?"?":req[j]);
                    text.append("\n").append(r.optString(1)).append(" · ").append(r.optString(2)).append(" · ").append(r.optString(4));
                    SpannableStringBuilder result=new SpannableStringBuilder(text);
                    CharSequence preview=gearPreview(r,false);
                    if(preview.length()>0)result.append("\n").append(preview);
                    line.setText(result);return line;
                }
            });
            list.setOnItemClickListener((a,b,i,id)->details(results.get(i)));
            content.addView(list);
            new AlertDialog.Builder(this).setTitle(name+" · "+results.size()+" matches").setView(content)
                .setPositiveButton("Edit filters",null).setNegativeButton("Done",(a,b)->dialog.dismiss()).show();
        });
    }
    TextView labelText(String text,int color){
        TextView view=label(14,color);view.setText(text);return view;
    }
    void showCharacter(String name){
        loadGear(()->characterPanel(name));
    }
    void characterPanel(String name){
        JSONArray chars=book.data.optJSONArray("characters"); JSONObject c=null;
        for(int i=0;chars!=null&&i<chars.length();i++){
            JSONObject candidate=chars.optJSONObject(i);
            if(candidate!=null&&candidate.optString("name").equals(name)){c=candidate;break;}
        }
        if(c==null)return;
        LinearLayout body=new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(16),dp(8),dp(16),dp(12));
        TextView heading=label(16,gold); heading.setText("Level "+(c.optInt("level")>0?c.optInt("level"):"?"));body.addView(heading);
        Attributes estimate=estimates.get(name);
        if(estimate!=null){
            TextView stats=labelText(estimate.summary()+"   ?   Details",0xff81ebc7);
            stats.setPadding(0,dp(12),0,dp(12));
            stats.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Estimated attributes")
                .setMessage(estimate.breakdown()+"\n\n"+ATTR_NOTE).setPositiveButton("Close",null).show());
            body.addView(stats);
            body.addView(labelText(ATTR_NOTE,muted));
        }else body.addView(labelText("Sync to load character attributes.",muted));
        JSONArray chosen=c.optJSONArray("masteries");
        List<String> names=new ArrayList<>();
        for(int i=0;chosen!=null&&i<chosen.length();i++)names.add(chosen.optString(i));
        heading.append(" ? "+(names.isEmpty()?"No mastery selected":String.join(" + ",names)));
        JSONObject hero=c;
        LinearLayout actions=new LinearLayout(this);
        actions.setPadding(0,dp(14),0,0);
        Button gear=new Button(this), mastery=new Button(this);
        gear.setAllCaps(false);
        gear.setText("Find gear");
        gear.setOnClickListener(v->loadGear(()->{
            if(gearRequirements!=null)gearOptions(hero);
        }));
        mastery.setAllCaps(false);
        mastery.setText("View mastery");
        mastery.setEnabled(!names.isEmpty());
        mastery.setOnClickListener(v->showMasteries(hero));
        actions.addView(gear,new LinearLayout.LayoutParams(0,-2,1));
        actions.addView(mastery,new LinearLayout.LayoutParams(0,-2,1));
        body.addView(actions);
        ScrollView scroll=new ScrollView(this);
        scroll.addView(body);
        new AlertDialog.Builder(this).setTitle(name).setView(scroll).setPositiveButton("Close",null).show();
    }
    void showMasteries(JSONObject c){
        LinearLayout body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16),dp(8),dp(16),dp(12));
        JSONArray mastery=c.optJSONArray("masteries");JSONObject skills=c.optJSONObject("skills"),trees=book.data.optJSONObject("skillTrees");
        if(skills==null||trees==null){TextView hint=label(15,muted);hint.setText("Sync inventory to load mastery trees.");body.addView(hint);}
        else if(mastery==null||mastery.length()==0){TextView hint=label(15,muted);hint.setText("No mastery selected yet.");body.addView(hint);}
        else for(int m=0;m<mastery.length();m++){
            String tree=mastery.optString(m); JSONArray nodes=trees.optJSONArray(tree);
            int masteryPoints=0;
            for(Iterator<String> keys=skills.keys();keys.hasNext();){String key=keys.next();if(CharacterLedger.mastery(key).equals(tree))masteryPoints=skills.optInt(key);}
            TextView title=label(20,gold);title.setPadding(0,dp(16),0,dp(8));title.setText(tree+" mastery  ?  "+masteryPoints+" / 40");body.addView(title);
            if(nodes==null||nodes.length()==0){TextView hint=label(14,muted);hint.setText("Tree data unavailable.");body.addView(hint);continue;}
            // Keep the game's columns and tiers, including empty positions.
            HorizontalScrollView horizontal=new HorizontalScrollView(this);
            horizontal.setFillViewport(false);
            FrameLayout grid=new FrameLayout(this);
            int minX=Integer.MAX_VALUE,minY=Integer.MAX_VALUE;
            for(int n=0;n<nodes.length();n++){JSONObject node=nodes.optJSONObject(n);if(node!=null){minX=Math.min(minX,node.optInt("x"));minY=Math.min(minY,node.optInt("y"));}}
            Set<String> occupied=new HashSet<>();
            int lastColumn=0,lastRow=0;
            for(int n=0;n<nodes.length();n++){
                JSONObject node=nodes.optJSONObject(n);if(node==null)continue;
                int col=Math.max(0,(int)Math.round((node.optInt("x")-minX)/100.0));
                int row=Math.max(0,(int)Math.round((node.optInt("y")-minY)/69.0));
                while(!occupied.add(row+":"+col))col++;
                lastColumn=Math.max(lastColumn,col);lastRow=Math.max(lastRow,row);
                int points=skills.optInt(node.optString("id")),max=node.optInt("max");
                LinearLayout cell=new LinearLayout(this);cell.setOrientation(LinearLayout.VERTICAL);cell.setGravity(Gravity.CENTER);
                cell.setBackgroundColor(points>0?0xff20443c:0xff162c31);
                FrameLayout iconFrame=new FrameLayout(this);
                TextView fallback=label(14,points>0?gold:muted);fallback.setGravity(Gravity.CENTER);
                String skillName=node.optString("name");String[] words=skillName.split("\\s+");
                String initials=words.length>1?words[0].substring(0,1)+words[1].substring(0,1):skillName.substring(0,Math.min(2,skillName.length()));
                fallback.setText(initials.toUpperCase(Locale.ROOT));
                iconFrame.addView(fallback,new FrameLayout.LayoutParams(-1,-1));
                ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iconFrame.addView(image,new FrameLayout.LayoutParams(-1,-1));
                cell.addView(iconFrame,new LinearLayout.LayoutParams(dp(40),dp(40)));
                TextView caption=label(11,points>0?0xff81ebc7:muted);caption.setGravity(Gravity.CENTER);
                caption.setMaxLines(2);caption.setText(skillName);cell.addView(caption,new LinearLayout.LayoutParams(-1,dp(30)));
                TextView amount=label(12,points>0?gold:muted);amount.setGravity(Gravity.CENTER);amount.setText(points>0?points+(max>0?" / "+max:""):"Not taken");cell.addView(amount);
                cell.setOnClickListener(v->new AlertDialog.Builder(this).setTitle(skillName).setMessage("Saved skill level  "+points+(max>0?" / "+max:"")).setPositiveButton("Close",null).show());
                FrameLayout.LayoutParams place=new FrameLayout.LayoutParams(dp(92),dp(96));place.leftMargin=dp(col*96);place.topMargin=dp(row*100);grid.addView(cell,place);
                setup.execute(()->{android.graphics.Bitmap bitmap=SkillIcons.load(getApplicationContext()).get(SkillIcons.normalize(skillName));if(bitmap!=null)runOnUiThread(()->{image.setImageBitmap(bitmap);fallback.setVisibility(View.GONE);});});
            }
            horizontal.addView(grid,new HorizontalScrollView.LayoutParams(dp((lastColumn+1)*96),dp((lastRow+1)*100)));
            body.addView(horizontal);
            TextView note=label(12,muted);note.setText("Green for taken skills ? Grey for untaken skills\nSwipe sideways to see the full tree");body.addView(note);

        }
        ScrollView scroll=new ScrollView(this);scroll.addView(body);
        new AlertDialog.Builder(this).setTitle(c.optString("name")+" ? Masteries")
            .setView(scroll).setPositiveButton("Back",null).show();
    }
    class LibraryRows extends BaseAdapter {
        public int getCount(){return matches.size();}
        public Book.Entry getItem(int i){return matches.get(i);}
        public long getItemId(int i){return i;}
        public View getView(int i,View old,ViewGroup parent){
            Book.Entry e=getItem(i);
            LinearLayout row=(LinearLayout)old;
            if(row==null){
                row=new LinearLayout(Main.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(8),dp(8),dp(8),dp(8));
                row.addView(new ImageView(Main.this),new LinearLayout.LayoutParams(dp(40),dp(40)));
                LinearLayout body=new LinearLayout(Main.this);
                body.setOrientation(LinearLayout.VERTICAL);
                body.setPadding(dp(10),0,0,0);
                body.addView(label(17,0xfff2eddf));
                body.addView(label(14,muted));
                row.addView(body,new LinearLayout.LayoutParams(0,-2,1));
            }
            row.setBackgroundColor(i%2==0?0xff12282d:0xff102329);
            ((ImageView)row.getChildAt(0)).setImageResource(icon(e.type));
            LinearLayout body=(LinearLayout)row.getChildAt(1);
            ((TextView)body.getChildAt(0)).setText(e.name);
            TextView info=(TextView)body.getChildAt(1);
            info.setText(e.info);
            info.setTextColor((tab==1?e.have==0:e.have==e.total)?0xff81ebc7:muted);
            return row;
        }
    }

    Rows adapter=new Rows();

    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    TextView label(int size,int color){
        TextView v=new TextView(this);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setPadding(dp(4),dp(5),dp(4),dp(5));
        return v;
    }
    void updateCharacters(){
        book.load(all,selected);
        counts.clear();
        locations.clear();
        for(JSONArray r:all){
            if(!selected.contains(r.optString(1)))continue;
            int id=r.optInt(10);
            counts.merge(id,r.optInt(3),Integer::sum);
            locations.computeIfAbsent(id,k->new ArrayList<>()).add(r);
        }
        badges.clear();
        locations.forEach((id,rows)->badges.put(id,ItemFilter.badge(rows)));
        String name=selected.equals(heroes)?"All sources":
            selected.equals(storage)?"Storage ("+selected.size()+")":
            selected.size()==1?selected.iterator().next():selected.size()+" sources";
        owner.setText(name+"  ▾");
        refresh();
    }

    void chooseCharacters(){
        String[] names=heroes.toArray(new String[0]);
        boolean[] checked=new boolean[names.length];
        for(int i=0;i<names.length;i++)checked[i]=selected.contains(names[i]);
        LinearLayout header=new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(12),dp(12),dp(12),0);
        TextView title=label(19,gold);
        header.addView(title);
        LinearLayout presets=new LinearLayout(this);
        header.addView(presets);
        AlertDialog picker=new AlertDialog.Builder(this)
            .setCustomTitle(header)
            .setMultiChoiceItems(names,checked,(dialog,i,on)->{})
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Apply",(dialog,which)->{
                selected.clear();
                for(int i=0;i<names.length;i++)if(checked[i])selected.add(names[i]);
                String preset=selected.equals(heroes)?"all":selected.equals(storage)?"storage":"custom";
                getPreferences(0).edit().putString("preset",preset)
                    .putStringSet("characters",new HashSet<>(selected)).apply();
                updateCharacters();
            }).create();
        Runnable status=()->{
            int n=0;
            for(boolean on:checked)if(on)n++;
            title.setText("Sources  ·  "+n+" of "+names.length);
            picker.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(n>0);
        };
        for(String option:new String[]{"All","Storage","Clear"}){
            Button b=new Button(this);
            b.setText(option);
            b.setAllCaps(false);
            b.setEnabled(!option.equals("Storage")||!storage.isEmpty());
            b.setOnClickListener(v->{
                for(int i=0;i<names.length;i++){
                    checked[i]=option.equals("All")||(option.equals("Storage")&&storage.contains(names[i]));
                    picker.getListView().setItemChecked(i,checked[i]);
                }
                status.run();
            });
            presets.addView(b,new LinearLayout.LayoutParams(0,dp(52),1));
        }
        picker.show();
        picker.getListView().setOnItemClickListener((parent,v,i,id)->{
            checked[i]=picker.getListView().isItemChecked(i);
            status.run();
        });
        status.run();
    }

    void chooseItems(){
        Set<String> draft=new HashSet<>(itemChoices);
        if(draft.isEmpty()){
            Collections.addAll(draft,ItemFilter.TYPES);
            Collections.addAll(draft,ItemFilter.RARITIES);
        }
        Map<String,CheckBox> boxes=new LinkedHashMap<>();
        LinearLayout content=new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14),dp(6),dp(14),dp(6));
        TextView title=label(19,gold);
        content.addView(title);
        LinearLayout shortcuts=new LinearLayout(this);
        content.addView(shortcuts);
        TextView hint=label(13,muted);
        hint.setText("Include items matching any checked type or rarity.");
        content.addView(hint);
        ScrollView scroll=new ScrollView(this);
        scroll.addView(content);
        AlertDialog picker=new AlertDialog.Builder(this).setView(scroll)
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Apply",(d,i)->{
                itemChoices.clear();
                if(!draft.containsAll(Arrays.asList(ItemFilter.TYPES)))itemChoices.addAll(draft);
                getPreferences(0).edit().putStringSet("itemChoices",new HashSet<>(itemChoices)).apply();
                category.setText(ItemFilter.label(itemChoices)+"  ▾");
                refresh();
                list.setSelection(0);
            }).create();
        Runnable update=()->{
            picker.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!draft.isEmpty());
            int qty=0;
            for(JSONArray r:all)
                if(selected.contains(r.optString(1))&&ItemFilter.matches(draft,location,r))qty+=r.optInt(3);
            title.setText("Item filters  ·  "+(draft.isEmpty()?"Select a filter":qty+" items before search"));
        };
        for(String[] group:new String[][]{ItemFilter.TYPES,ItemFilter.RARITIES}){
            TextView heading=label(15,gold);
            heading.setText(group==ItemFilter.TYPES?"Item types":"Rarity");
            content.addView(heading);
            LinearLayout line=null;
            for(int i=0;i<group.length;i++){
                if(i%2==0){
                    line=new LinearLayout(this);
                    content.addView(line);
                }
                String option=group[i];
                CheckBox box=new CheckBox(this);
                box.setText(option);
                box.setTextSize(15);
                box.setChecked(draft.contains(option));
                box.setOnClickListener(v->{
                    // When leaving the default all-selected state, filter by the edited group.
                    if(!box.isChecked() && draft.containsAll(Arrays.asList(ItemFilter.TYPES))
                            && draft.containsAll(Arrays.asList(ItemFilter.RARITIES))){
                        String[] other=group==ItemFilter.TYPES?ItemFilter.RARITIES:ItemFilter.TYPES;
                        for(String choice:other){
                            boxes.get(choice).setChecked(false);
                            draft.remove(choice);
                        }
                    }else if(box.isChecked()&&group==ItemFilter.RARITIES&&draft.containsAll(Arrays.asList(ItemFilter.TYPES))){
                        for(String type:ItemFilter.TYPES){
                            boxes.get(type).setChecked(false);
                            draft.remove(type);
                        }
                    }
                    if(box.isChecked())draft.add(option);else draft.remove(option);
                    update.run();
                });
                boxes.put(option,box);
                line.addView(box,new LinearLayout.LayoutParams(0,dp(44),1));
            }
        }
        for(String option:new String[]{"All","Clear"}){
            Button b=new Button(this);
            b.setAllCaps(false);
            b.setText(option);
            b.setTextSize(14);
            b.setOnClickListener(v->{
                draft.clear();
                if(!option.equals("Clear"))Collections.addAll(draft,ItemFilter.TYPES);
                if(option.equals("All"))Collections.addAll(draft,ItemFilter.RARITIES);
                boxes.forEach((key,box)->box.setChecked(draft.contains(key)));
                update.run();
            });
            shortcuts.addView(b,new LinearLayout.LayoutParams(0,dp(48),1));
        }
        picker.show();
        update.run();
    }
    protected void onActivityResult(int request,int result,android.content.Intent data){
        super.onActivityResult(request,result,data);
        if(request==42 && result==RESULT_OK)recreate();
    }
    static final java.util.concurrent.ExecutorService setup=java.util.concurrent.Executors.newSingleThreadExecutor();
    void connect(){
        startActivityForResult(new android.content.Intent(this,Wireless.class),42);
    }
    void initialize(LinearLayout page,boolean existing){
        TextView info=label(16,muted);
        page.addView(info);
        Button action=new Button(this);
        action.setAllCaps(false);
        page.addView(action);
        action.setVisibility(View.GONE);
        info.setText("Reading Titan Quest and building the item catalog on this phone…");
        setup.execute(()->{
            String message;
            boolean ok=false;
            try{
                InstalledGame.prepare(getApplicationContext());
                InstalledGame game=new InstalledGame(this);
                message="Titan Quest "+game.version+"  ·  Catalog ready";
                ok=true;
            }catch(android.content.pm.PackageManager.NameNotFoundException e){
                message="Install Titan Quest (com.dotemu.titanquest) in this Android profile, then retry.";
            }catch(Exception e){
                android.util.Log.e("LedgerCatalog","Catalog setup failed",e);
                message="Could not read Titan Quest data. Check that the game has finished installing, then retry.";
            }
            String result=message;
            boolean ready=ok;
            runOnUiThread(()->{
                if(isDestroyed()||isFinishing())return;
                if(existing && ready){
                    page.removeView(info);
                    page.removeView(action);
                    return;
                }
                info.setText(result+(ready?"\n\nSave and exit the game, then use Wireless debugging to import your characters.":""));
                action.setText(ready?"Pair and import characters":"Retry catalog setup");
                action.setOnClickListener(v->{if(ready)connect();else recreate();});
                action.setVisibility(View.VISIBLE);
            });
        });
    }
    public void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout page=new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xff091a20);
        page.setPadding(dp(12),0,dp(12),0);
        page.setOnApplyWindowInsetsListener((v,in)->{
            v.setPadding(dp(12),in.getSystemWindowInsetTop()+dp(4),dp(12),in.getSystemWindowInsetBottom());
            return in;
        });
        setContentView(page);
        TextView title=label(29,gold);
        title.setTypeface(android.graphics.Typeface.SERIF);
        title.setText("Titan Ledger");
        boolean wide=getResources().getConfiguration().orientation==2;
        LinearLayout mast=new LinearLayout(this);
        mast.setGravity(Gravity.CENTER_VERTICAL);
        mast.addView(title);
        title.setTextSize(24);

        File file=new File(getDataDir(),"items.json");
        try{
            Object root=new JSONTokener(new String(Files.readAllBytes(file.toPath()),"UTF-8")).nextValue();
            book=new Book(root instanceof JSONObject?(JSONObject)root:new JSONObject());
            JSONArray data=root instanceof JSONArray?(JSONArray)root:book.data.getJSONArray("items");
            for(int i=0;i<data.length();i++){
                JSONArray r=data.getJSONArray(i);
                all.add(r);
                indexRow(r);
                heroes.add(r.getString(1));
            }
        }catch(Exception e){
            page.addView(mast);
            initialize(page,false);
            return;
        }
        TextView date=label(13,muted);
        date.setText((book.data.optJSONArray("characters")==null?heroes.size():book.data.optJSONArray("characters").length())+" characters   ·   "+android.text.format.DateFormat.format("MMM d, h:mm a",file.lastModified()));
        date.setTextSize(11);
        date.setGravity(Gravity.END);
        mast.addView(date,new LinearLayout.LayoutParams(0,-2,1));
        TextView sync=label(14,gold);
        sync.setText("Sync");
        sync.setGravity(Gravity.CENTER);
        sync.setOnClickListener(v->connect());
        if(!wide){
            mast.addView(sync,new LinearLayout.LayoutParams(dp(54),dp(46)));
            page.addView(mast);
        }
        initialize(page,true);
        LinearLayout tabs=new LinearLayout(this);
        TextView charactersTab=buttons[4]=label(15,gold);
        charactersTab.setText("Characters");charactersTab.setGravity(Gravity.CENTER);
        charactersTab.setOnClickListener(v->navigate(4));
        tabs.addView(charactersTab,new LinearLayout.LayoutParams(0,dp(44),1));
        itemsTab=label(15,gold);itemsTab.setText("Items");itemsTab.setGravity(Gravity.CENTER);
        itemsTab.setOnClickListener(v->navigate(0));
        tabs.addView(itemsTab,new LinearLayout.LayoutParams(0,dp(44),1));
        if(wide)tabs.addView(sync,new LinearLayout.LayoutParams(dp(60),dp(44)));
        page.addView(tabs);
        itemMenu=new LinearLayout(this);
        for(int i=0;i<4;i++){
            final int n=i;
            TextView button=buttons[i]=label(14,gold);
            button.setText(i==0?"All items":titles[i]);
            button.setGravity(Gravity.CENTER);
            button.setOnClickListener(v->navigate(n));
            itemMenu.addView(button,new LinearLayout.LayoutParams(0,dp(40),1));
        }
        page.addView(itemMenu);
        search=new EditText(this);
        search.setSingleLine();
        search.setHint("Search items, stats or skills");
        LinearLayout bar=new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(search,new LinearLayout.LayoutParams(0,-2,1));
        page.addView(bar);
        LinearLayout filters=new LinearLayout(this);
        owner=label(16,gold);
        category=label(16,gold);
        owner.setText("All characters  ▾");
        itemChoices.addAll(getPreferences(0).getStringSet("itemChoices",Collections.emptySet()));
        // Preserve the old Equipment selection when upgrading to individual types.
        if(itemChoices.remove("Equipment"))Collections.addAll(itemChoices,ItemFilter.EQUIPMENT);
        category.setText(ItemFilter.label(itemChoices)+"  ▾");
        for(String name:heroes)if(name.toLowerCase(Locale.ROOT).startsWith("storage"))storage.add(name);
        switch(getPreferences(0).getString("preset","all")){
            case "storage":selected.addAll(storage);break;
            case "custom":
                selected.addAll(getPreferences(0).getStringSet("characters",Collections.emptySet()));
                selected.retainAll(heroes);
                break;
        }
        if(selected.isEmpty())selected.addAll(heroes);
        owner.setOnClickListener(v->chooseCharacters());
        category.setOnClickListener(v->{
            if(tab!=0){
                new AlertDialog.Builder(this).setItems(options[tab],(d,i)->{
                    modes[tab]=options[tab][i];
                    category.setText(modes[tab]+"  ▾");
                    refresh();
                }).show();
                return;
            }
            chooseItems();
        });
        for(TextView v:new TextView[]{owner,category}){
            v.setGravity(Gravity.CENTER);
            v.setBackgroundColor(0xff1b383c);
            filters.addView(v,new LinearLayout.LayoutParams(0,dp(48),1));
        }
        if(wide)bar.addView(filters,new LinearLayout.LayoutParams(0,-2,1));else page.addView(filters);
        progress=label(15,gold);
        page.addView(progress);
        meter=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        meter.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff81ebc7));
        page.addView(meter,new LinearLayout.LayoutParams(-1,dp(8)));
        tools=new LinearLayout(this);
        field=label(14,gold);
        field.setText("Search all  ▾");
        field.setGravity(Gravity.CENTER_VERTICAL);
        String[] scopes={"All","Stats","Skill bonuses","Pet bonuses"};
        field.setOnClickListener(v->new AlertDialog.Builder(this).setItems(scopes,(dialog,i)->{
            scope=scopes[i];
            field.setText((i==0?"Search all":scope)+"  ▾");
            search.setHint(i==3?"e.g. damage or speed":i==2?"e.g. Brimstone or +2":i==1?"e.g. fire resistance":"Search items, stats or skills");
            refresh();
        }).show());
        tools.addView(field,new LinearLayout.LayoutParams(0,dp(48),1));
        statButton=label(14,gold);
        statButton.setGravity(Gravity.CENTER);
        statButton.setText("Limits  +");
        statButton.setOnClickListener(v->numeric());
        tools.addView(statButton,new LinearLayout.LayoutParams(dp(91),dp(48)));
        TextView where=label(14,gold);
        where.setGravity(Gravity.CENTER);
        String[] places={"Anywhere","Equipped","Bags","Bank","Shared stash","Components"};
        location=getPreferences(0).getString("location","Anywhere");
        where.setText(location+"  ▾");
        where.setOnClickListener(v->new AlertDialog.Builder(this).setItems(places,(d,i)->{
            location=places[i];
            getPreferences(0).edit().putString("location",location).apply();
            where.setText(location+"  ▾");
            refresh();
        }).show());
        tools.addView(where,new LinearLayout.LayoutParams(dp(124),dp(48)));
        page.addView(tools);
        summary=label(14,muted);
        LinearLayout results=new LinearLayout(this);
        results.setGravity(Gravity.CENTER_VERTICAL);
        results.addView(summary,new LinearLayout.LayoutParams(0,-2,1));
        levelButton=label(15,gold);
        levelButton.setGravity(Gravity.CENTER);
        levelButton.setBackgroundColor(0xff1b383c);
        levelButton.setOnClickListener(v->chooseLevels());
        results.addView(levelButton,new LinearLayout.LayoutParams(dp(122),dp(48)));
        page.addView(results);
        list=new ListView(this);
        list.setDivider(new android.graphics.drawable.ColorDrawable(0xff091a20));
        list.setDividerHeight(dp(3));
        list.setOnItemClickListener((parent,v,i,id)->openRow(i));
        page.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(Editable e){refresh();}
        });
        updateCharacters();
        navigate(0);
    }
    void refresh(){
        if(tab!=0){filterBook();return;}
        String range=minLevel==0?(maxLevel==0?"Any level":"Level ≤ "+maxLevel):
                maxLevel==0?"Level ≥ "+minLevel:minLevel==maxLevel?"Level "+minLevel:"Lv "+minLevel+"–"+maxLevel;
        levelButton.setText(range+"  ▾");
        visible.clear();
        int total=0;
        String query=search.getText().toString().toLowerCase(Locale.ROOT).trim();
        boolean prefix=!scope.equals("Skill bonuses") && query.matches("pets?(\\s+.*)?");
        boolean pets=prefix||scope.equals("Pet bonuses");
        if(prefix)query=query.replaceFirst("^pets?\\s*","");
        StatFilter quick=null;
        if(pets && StatFilter.RULE.matcher(query).matches()){
            quick=new StatFilter("pet "+query);
            query="";
        }
        String[] words=query.split("\\s+");
        outer:for(JSONArray r:all){
            if(!selected.contains(r.optString(1)))continue;
            int level=levels.get(r);
            if(level<minLevel || (maxLevel>0 && level>maxLevel))continue;
            if(!ItemFilter.matches(itemChoices,location,r))continue;
            if(!statFilter.matches(numbers.get(r)))continue;
            if(quick!=null&&!quick.matches(numbers.get(r)))continue;
            String haystack=index.get(r)[pets?4:scope.equals("Stats")?1:scope.equals("Skill bonuses")?2:0];
            if(haystack.isEmpty())continue;
            for(String word:words)if(!haystack.contains(word))continue outer;
            visible.add(r);
            total+=r.optInt(3);
        }
        summary.setText(total==0?"No matches":total+" items   ·   "+visible.size()+" groups");
        adapter.notifyDataSetChanged();
    }
    class Rows extends BaseAdapter {
        public int getCount(){return visible.size();}
        public JSONArray getItem(int i){return visible.get(i);}
        public long getItemId(int i){return i;}
        public View getView(int i,View old,ViewGroup parent){
            LinearLayout row=(LinearLayout)old;
            if(row==null){
                row=new LinearLayout(Main.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                ImageView image=new ImageView(Main.this);
                image.setPadding(0,0,dp(6),0);
                row.addView(image,new LinearLayout.LayoutParams(dp(46),dp(44)));
                LinearLayout body=new LinearLayout(Main.this);
                body.setOrientation(LinearLayout.VERTICAL);
                row.addView(body,new LinearLayout.LayoutParams(0,-2,1));
                row.setPadding(0,dp(6),0,dp(6));
                body.addView(label(18,-1));
                body.addView(label(14,muted));
                TextView badge=label(13,0xff81ebc7);
                badge.setPadding(dp(4),0,dp(4),dp(4));
                body.addView(badge);
                TextView preview=label(13,muted);
                preview.setPadding(dp(4),dp(3),dp(4),dp(3));
                body.addView(preview);
            }
            row.setBackgroundColor(i%2==0?0xff12282d:0xff102329);
            row.setPadding(dp(6),dp(6),dp(6),dp(6));
            JSONArray r=getItem(i);
            ((ImageView)row.getChildAt(0)).setImageResource(icon(r.optString(5)));
            LinearLayout body=(LinearLayout)row.getChildAt(1);
            TextView name=(TextView)body.getChildAt(0);
            String quality=r.optString(4), relic=r.optString(6);
            name.setTextColor(quality.equals("Legendary")?0xffdfadff:quality.equals("Epic")?0xff87cbff:quality.equals("Rare")?0xff97dfa2:0xfff3efe5);
            name.setText(r.optString(0)+(r.optInt(3)>1?"   ×"+r.optInt(3):""));
            boolean gear=Gear.wearable(r);
            TextView preview=(TextView)body.getChildAt(3);
            CharSequence stats=gear?previews.computeIfAbsent(r,key->gearPreview(key,true)):"";
            preview.setText(stats);
            preview.setVisibility(stats.length()==0?View.GONE:View.VISIBLE);
            String bonus=gear?"":index.get(r)[3];
            String extra=bonus.isEmpty()?"":"\n"+bonus;
            TextView badge=(TextView)body.getChildAt(2);
            String duplicate=badges.get(r.optInt(10));
            badge.setText(duplicate);
            badge.setVisibility(duplicate.isEmpty()?View.GONE:View.VISIBLE);
            ((TextView)body.getChildAt(1)).setText(levelLabel(r)+"\n"+r.optString(1)+"   ·   "+r.optString(2)+(quality.isEmpty()?"":"   ·   "+quality)+(relic.isEmpty()?"":"\n"+relic)+extra);
            return row;
        }
    }
}
