package com.reclaimedmarket.alerts;

import com.google.gson.JsonParser;
import java.util.*;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import static com.reclaimedmarket.alerts.ProfitCoach.Access;

/** Only explicit recipe rewards, matched to unique item IDs at build time. */
final class CollectionBook {
    record Tier(String name,int level){}
    record Group(String category,int max){}
    static final Map<String,Group> groups=new TreeMap<>();
    static final Map<String,Tier> recipes=new HashMap<>();
    static final String[] ROMAN={"0","I","II","III","IV","V","VI","VII","VIII","IX","X","XI","XII"};
    static final Access FREE=new Access("free","No recipe unlock",""),
        LEVELS=new Access("levels","Collections","Open SkyBlock collection pages to sync"),
        OTHER=new Access("other","Confirm recipes (optional)","Coach can't check these. Skip if unsure.");
    static {
        try(var stream=CollectionBook.class.getResourceAsStream("/rf-collections.json")){
            var root=JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8)).getAsJsonObject();
            root.getAsJsonObject("groups").entrySet().forEach(e->{
                var v=e.getValue().getAsJsonArray();
                groups.put(e.getKey(),new Group(v.get(0).getAsString(),v.get(1).getAsInt()));
            });
            root.getAsJsonObject("recipes").entrySet().forEach(e->{
                var v=e.getValue().getAsJsonArray();
                recipes.put(e.getKey(),new Tier(v.get(0).getAsString(),v.get(1).getAsInt()));
            });
        }catch(Exception bad){groups.clear();recipes.clear();}
    }
    // Exact output IDs from craft plans. A similar name is not evidence of a free recipe.
    private static final Set<String> BASIC_RECIPES=Set.of(
        "MELON_BLOCK","BOWL","WOOD","STICK","CHEST","PAPER","BOOK","SUGAR",
        "COAL_BLOCK","IRON_BLOCK","GOLD_NUGGET","SNOW_BLOCK","BLAZE_POWDER",
        "MAGMA_CREAM","LEATHER","JUKEBOX","SPECKLED_MELON");
    static Access need(String id,String display){
        if(id.equals("PRECURSOR_APPARATUS"))return FREE;
        var t=recipes.get(id);
        if(t==null&&BASIC_RECIPES.contains(id))return FREE;
        if(t==null)return new Access("craft/"+id,display,"Hidden from Coach");
        return new Access("tier/"+id,t.name,t.name+" "+ROMAN[t.level]);
    }
    static boolean manualRecipe(String key){
        return SkillAccess.recipe(key)&&need(key.substring(6),"").key().equals(key);
    }
    static String path(String name){
        Group group=groups.get(name);
        return group==null?name:group.category()+" > "+name;
    }
    static boolean available(Access a,ProfitCoach c){
        if(a==FREE)return true;
        int required=SkillAccess.required(a);
        if(required>=0&&c.taming>=0)return c.taming>=required;
        if(!a.key().startsWith("tier/"))return c.confirmed.contains(a.key());
        var t=recipes.get(a.key().substring(5));
        return t!=null&&c.levels.getOrDefault(t.name,0)>=t.level;
    }
    static int number(String s){
        for(int i=0;i<ROMAN.length;i++)if(s.equals(ROMAN[i])||s.equals(""+i))return i;
        return -1;
    }
    static String feedback(String category,int count){
        if(count<=0)return "No levels read · /rm goal > Unlocks > Collections";
        return category+" · "+count+(count==1?" level":" levels")+" stored this session";
    }
    static String category(String title){
        for(var g:groups.values())if(title.equalsIgnoreCase(g.category+" Collection")||
            title.equalsIgnoreCase(g.category+" Collections"))return g.category;
        return "";
    }
    // Only read category summaries. Individual tier pages also show locked future rewards.
    static Tier read(String category,String title,List<String> lore){
        String clean=title.strip().replaceAll(" +"," ");
        for(var e:groups.entrySet()){
            Group g=e.getValue();
            if(!g.category.equals(category))continue;
            String name=e.getKey();
            if(!clean.equalsIgnoreCase(name)&&!clean.toLowerCase(Locale.ROOT).startsWith(name.toLowerCase(Locale.ROOT)+" "))continue;
            String tail=clean.substring(name.length()).strip().replaceFirst("(?i)^Collection\\b","").strip();
            int level=number(tail);
            if(!tail.isEmpty()&&level<0)continue;
            for(String line:lore){
                var m=PROGRESS.matcher(line.strip());
                int found=-1;
                if(m.matches())found=number(m.group(1))-1;
                else if(line.strip().matches("(?i)(?:collection )?maxed out!?"))found=g.max;
                if(found<0)continue;
                if(level>=0&&level!=found)return null;
                level=found;
            }
            if(level>=0&&level<=g.max)return new Tier(name,level);
        }
        return null;
    }
    static final java.util.regex.Pattern PROGRESS=java.util.regex.Pattern.compile("(?i)Progress to (?:level|tier) ([IVX0-9]+):.*");
}
