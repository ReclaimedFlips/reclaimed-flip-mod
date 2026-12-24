package com.reclaimedmarket.alerts;

import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

/** Local levels and manual craft confirmations. Never infer the active profile from the last login. */
final class CollectionProfiles {
    private static final Pattern MESSAGE=Pattern.compile(
        "(?i)^You are playing on profile: ([a-z]{1,14})(?: \\((?:Co-op|Solo)\\))?[.!]?$");
    private final Path dir;
    private UUID account;
    private String draft="";
    boolean drafting(){return !draft.isEmpty();}
    private static boolean access(String key){
        return SkillAccess.recipe(key)||key.equals("bz")||key.equals("ah")||
            key.matches("(kat|forge)/[A-Za-z0-9_:/;. -]{1,180}");
    }
    String label(String key){
        if(!key.startsWith("@"))return key;
        return "Draft "+new java.text.SimpleDateFormat("MMM d HH:mm",Locale.US)
            .format(new Date(Long.parseLong(key.substring(1))));
    }
    String active="",warning="";
    private final Map<String,Map<String,Integer>> saved=new TreeMap<>();
    private boolean writable=true;
    CollectionProfiles(Path dir){this.dir=dir;}
    Path path(){return dir.resolve("rf-collections-"+account+".json");}
    List<String> names(){var keys=new ArrayList<>(saved.keySet());
        keys.sort(Comparator.comparing((String k)->k.startsWith("@")).thenComparing((a,b)->a.startsWith("@")?b.compareTo(a):a.compareTo(b)));
        return keys;}
    boolean connected(){return account!=null;}
    void connect(UUID id,ProfitCoach c){
        if(Objects.equals(id,account))return;
        c.clearAccess();account=id;draft="";active="";saved.clear();warning="";writable=true;
        if(id==null||!Files.exists(path()))return;
        try{
            for(var e:JsonParser.parseString(Files.readString(path())).getAsJsonObject().entrySet()){
                if(!e.getKey().matches("[a-z]{1,14}|@[0-9]{13}"))continue;
                var values=new TreeMap<String,Integer>();
                for(var entry:e.getValue().getAsJsonObject().entrySet()){
                    String special=entry.getKey();
                    if(access(special)&&entry.getValue().toString().equals("1")){
                        values.put(special,1);continue;
                    }
                    if(special.startsWith("@slayer/")&&Maddox.TYPES.contains(special.substring(8))&&entry.getValue().toString().matches("[0-9]")){
                        values.put(special,entry.getValue().getAsInt());continue;
                    }
                    if(special.equals("@taming")&&entry.getValue().toString().matches("[0-9]|[1-5][0-9]|60")){
                        values.put(special,entry.getValue().getAsInt());continue;
                    }
                    var group=CollectionBook.groups.get(entry.getKey());
                    if(group==null||!entry.getValue().toString().matches("[0-9]{1,2}"))continue;
                    int n=entry.getValue().getAsInt();
                    if(n<=group.max())values.put(entry.getKey(),n);
                }
                saved.put(e.getKey(),values);
            }
        }catch(Exception ex){
            saved.clear();writable=false;warning="Cannot read saved levels. Session only.";
        }
    }
    void message(String line,ProfitCoach c){
        var match=MESSAGE.matcher(line.strip());
        if(match.matches())select(match.group(1),false,c);
    }
    boolean select(String raw,boolean manual,ProfitCoach c){
        String key=raw.strip().toLowerCase(Locale.ROOT);
        boolean resume=manual&&key.startsWith("@")&&saved.containsKey(key);
        if(account==null||(!resume&&!key.matches("[a-z]{1,14}")))return false;
        if(active.equals(key)||draft.equals(key))return !key.isEmpty();
        var data=new TreeMap<>(saved.getOrDefault(key,Map.of()));
        // Only a deliberate choice assigns an unnamed draft to a named profile.
        if(manual&&!resume&&drafting()){
            data.putAll(saved.get(draft));
            saved.remove(draft);
        }
        c.clearAccess();
        active=resume?"":key;
        draft=resume?key:"";
        data.forEach((name,n)->{
            if(access(name))c.confirmed.add(name);
            else if(name.startsWith("@slayer/"))c.slayerLevels.put(name.substring(8),n);
            else if(name.equals("@taming"))c.taming=n;
            else c.levels.put(name,n);
        });
        if(manual&&!resume)store(c);
        return true;
    }
    void store(ProfitCoach c){
        if(account==null||!writable)return;
        var data=new TreeMap<>(c.levels);
        for(String check:c.confirmed)if(access(check))data.put(check,1);
        c.slayerLevels.forEach((boss,n)->data.put("@slayer/"+boss,n));
        if(c.taming>=0)data.put("@taming",c.taming);
        if(!active.isEmpty())saved.put(active,data);
        else if(data.isEmpty()){
            saved.remove(draft);draft="";
        }else{
            if(!drafting()){
                long stamp=System.currentTimeMillis();
                while(saved.containsKey("@"+stamp))stamp++;
                draft="@"+stamp;
            }
            saved.put(draft,data);
        }
        try{
            Files.createDirectories(dir);
            Path file=path(),tmp=file.resolveSibling(file.getFileName()+".tmp");
            Files.writeString(tmp,new Gson().toJson(saved));
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);
            warning="";
        }catch(Exception ex){warning="Save failed. Levels in memory only.";}
    }
    String status(){
        if(!warning.isEmpty())return warning;
        if(account==null)return "Join SkyBlock to save unlocks.";
        if(drafting())return "Draft saved · Choose Profile to assign it";
        if(active.isEmpty())return saved.isEmpty()?"Auto-save to draft · Choose Profile":"Choose Profile to load saved unlocks";
        return "Profile: "+active+" · "+(saved.containsKey(active)?"Unlocks saved locally":"Ready to save");
    }
}
