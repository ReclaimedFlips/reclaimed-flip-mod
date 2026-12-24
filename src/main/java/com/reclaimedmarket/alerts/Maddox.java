package com.reclaimedmarket.alerts;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/** Read only explicitly unlocked recipe rewards in the visible Slayer level menu. */
final class Maddox {
    private static final Map<String,String> labels=new HashMap<>(), ids=new HashMap<>();
    static {
        try(var in=Maddox.class.getResourceAsStream("/rf-slayer-names.json")){
            var json=JsonParser.parseReader(new InputStreamReader(in,StandardCharsets.UTF_8)).getAsJsonObject();
            for(var entry:json.entrySet()){
                String id=entry.getKey(),label=entry.getValue().getAsString();
                if(!SkillAccess.SLAYER.contains(id))continue;
                labels.put(id,label);
                ids.merge(clean(label),id,(a,b)->"");
            }
        }catch(Exception e){ids.clear();labels.clear();}
    }
    static String label(String key){
        String id=key.substring(6);
        return labels.getOrDefault(id,id.replace('_',' '));
    }
    static String clean(String s){
        return s.replaceAll("§.","").replaceAll("^[^a-zA-Z0-9]+","").replaceAll("\\s+"," ").strip().toLowerCase(Locale.ROOT);
    }
    static final Set<String> TYPES=Set.of("zombie","spider","wolf","enderman","blaze","vampire");
    private static final Pattern CURRENT=Pattern.compile("current (?:lvl|level): *([0-9])");
    private static final Pattern TYPE=Pattern.compile("([a-z]+) slayer (?:lvl|level)(?: rewards)?");
    static String type(String title){
        var match=TYPE.matcher(clean(title));
        return match.matches()&&TYPES.contains(match.group(1))?match.group(1):"";
    }
    record Progress(String boss,int level){}
    static Progress current(String name,List<String> lore){
        if(!clean(name).equals("boss leveling rewards"))return null;
        String boss="";
        int level=-1;
        for(String line:lore){
            String found=type(line);
            if(!found.isEmpty())boss=found;
            var m=CURRENT.matcher(clean(line));
            if(m.matches())level=Integer.parseInt(m.group(1));
        }
        return boss.isEmpty()||level<0?null:new Progress(boss,level);
    }
    static boolean menu(String title){
        return !type(title).isEmpty()&&clean(title).endsWith("rewards");
    }
    private static final Pattern LEVEL=Pattern.compile(".*\\b(?:lvl|level)\\.? +(?:[1-9]|[ivx]+)\\b.*");
    private static final Pattern CLAIMED=Pattern.compile("(?:(?:level |slayer )?rewards? (?:already )?claimed|already claimed|claimed|unlocked|level completed|level complete|rewards? collected)[!.]?");
    private static final Pattern RECIPE=Pattern.compile("(?:unlock(?:s)?(?: the)? )?(.+?) recipe[!.]?");
    static Set<String> rewards(String title,String name,List<String> lore){
        if(!menu(title)||!LEVEL.matcher(clean(name)).matches())return Set.of();
        boolean claimed=false;
        Set<String> result=new HashSet<>();
        for(String raw:lore){
            String s=clean(raw);
            if(s.matches(".*\\b(?:locked|unclaimed|unclaimable|not unlocked|not claimed|click to claim|progress to)\\b.*"))return Set.of();
            if(CLAIMED.matcher(s).matches())claimed=true;
            var match=RECIPE.matcher(s);
            if(match.matches()){
                String id=ids.get(match.group(1));
                if(id!=null&&!id.isEmpty())result.add("craft/"+id);
            }
        }
        return claimed?result:Set.of();
    }
}
