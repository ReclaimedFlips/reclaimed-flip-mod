package com.reclaimedmarket.alerts;

import java.util.*;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import static com.reclaimedmarket.alerts.ProfitCoach.Access;

final class SkillAccess {
    static final Set<String> SLAYER=load();
    static Set<String> load(){
        try(var in=SkillAccess.class.getResourceAsStream("/rf-slayers.txt")){
            return Set.copyOf(new String(in.readAllBytes(),StandardCharsets.UTF_8).lines().toList());
        }catch(Exception e){return Set.of();}
    }
    static boolean slayer(String key){return key.startsWith("craft/")&&SLAYER.contains(key.substring(6));}
    static boolean recipe(String key){return key.matches("craft/[A-Za-z0-9_:;.-]{1,120}");}
    static int required(Access a){
        return a.key().startsWith("kat/PET;RABBIT;")&&a.key().endsWith("/Legendary/Mythic")?25:-1;
    }
    private static final Pattern LEVEL=Pattern.compile("(?i)^Taming(?: Skill)?(?: Level)?[: ]+([0-9]{1,2}|[IVXL]+)$");
    static int read(String title,String name){
        if(!title.equalsIgnoreCase("Your Skills")&&!title.equalsIgnoreCase("Skills")&&!title.equalsIgnoreCase("My Skills"))return -1;
        var m=LEVEL.matcher(name.strip());if(!m.matches())return -1;
        String s=m.group(1);
        for(int i=0;i<=60;i++){
            String roman=new String[]{"","X","XX","XXX","XL","L","LX"}[i/10]+CollectionBook.ROMAN[i%10].replace("0","");
            if(s.equalsIgnoreCase(roman)||s.equals(""+i))return i;
        }
        return -1;
    }
}
