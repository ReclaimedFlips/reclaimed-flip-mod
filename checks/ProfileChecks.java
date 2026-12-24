package com.reclaimedmarket.alerts;
import java.nio.file.*;
import java.util.*;
import static com.reclaimedmarket.alerts.ProfitCoach.*;

public class ProfileChecks {
    public static void main(String[] args)throws Exception{
        var tmp=Files.createTempDirectory("profile");
        var now=System.currentTimeMillis();
        var t=new BzTracker(tmp.resolve("log"),now);
        var core=new AlertsCore(null,tmp.resolve("cfg"));
        var file=tmp.resolve("goal");
        var c=new ProfitCoach(file,t,core,null);
        c.start(1e6,2e7,2,0,OFFER,true);
        UUID user=UUID.randomUUID(),other=UUID.randomUUID();
        c.profiles.connect(user,c);
        c.profiles.message("Player: You are playing on profile: Apple",c);
        assert c.profiles.active.isEmpty();
        c.profiles.message("You are playing on profile: Apple (Co-op)",c);
        assert c.profiles.active.equals("apple");
        c.setLevel("Gemstone",5);
        c.toggle(BAZAAR);
        int n=0;
        for(var e:CollectionBook.recipes.entrySet()){
            if(!e.getKey().endsWith("_GEM")||!e.getValue().name().equals("Gemstone"))continue;
            n++;
            var need=CollectionBook.need(e.getKey(),"Gem");
            assert need.key().startsWith("tier/");
            assert CollectionBook.available(need,c)==(e.getValue().level()<=5);
            c.pool=List.of(CollectionChecks.pick(need));
            assert !c.accessList(now).contains(CollectionBook.OTHER);
        }
        assert n==48;
        assert !CollectionChecks.pick(CollectionBook.need("JUJU_SHORTBOW","Juju Shortbow")).allowed(c);
        c.profiles.select("Kiwi",true,c);
        assert c.levels.isEmpty()&&c.confirmed.isEmpty();
        c.setLevel("Gemstone",9);
        c.profiles.connect(null,c);
        assert c.levels.isEmpty();
        c=new ProfitCoach(file,t,core,null);
        c.profiles.connect(user,c);
        assert c.levels.isEmpty()&&c.profiles.names().size()==2;
        c.profiles.message("You are playing on profile: Apple",c);
        assert c.levels.get("Gemstone")==5;
        assert c.profiles.select("kiwi",true,c)&&c.levels.get("Gemstone")==9;
        c.profiles.connect(other,c);
        assert c.profiles.names().isEmpty()&&c.levels.isEmpty();
        c.profiles.select("Apple",true,c);
        assert c.levels.isEmpty();
        c.profiles.connect(user,c);
        var forge=new Access("forge/TEST/5","Test","Test");
        c.toggle(forge);c.toggle(AUCTION);c.setLevel("Sponge",7);
        assert c.profiles.drafting();
        c.start(100e6,25e6,6,1,OFFER|BIN,false);
        c=new ProfitCoach(file,t,core,null);
        c.profiles.connect(user,c);
        assert c.confirmed.isEmpty()&&c.levels.isEmpty();
        assert c.goal.target==100e6&&c.goal.capital==25e6&&c.goal.hours==6;
        assert c.goal.mask==(OFFER|BIN)&&c.goal.risk==1&&!c.goal.learn;
        String draft=c.profiles.names().get(2);
        assert c.profiles.select(draft,true,c);
        assert c.levels.get("Sponge")==7&&c.confirmed.contains(forge.key());
        assert c.profiles.select("Apple",true,c);
        assert c.profiles.names().size()==2;
        assert c.levels.get("Gemstone")==5&&c.levels.get("Sponge")==7;
        assert c.confirmed.equals(Set.of("bz","ah",forge.key()));
        c.toggle(AUCTION);
        c=new ProfitCoach(file,t,core,null);
        c.profiles.connect(user,c);
        c.profiles.message("You are playing on profile: Apple",c);
        assert c.confirmed.equals(Set.of("bz",forge.key()))&&c.levels.get("Sponge")==7;
        c.profiles.select("kiwi",true,c);
        assert c.confirmed.isEmpty()&&!c.levels.containsKey("Sponge");
        System.out.println("48 gemstone mappings and account/profile isolation passed");
    }
}
