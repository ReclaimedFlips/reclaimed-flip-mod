package com.reclaimedmarket.alerts;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import static com.reclaimedmarket.alerts.ProfitCoach.*;

public class KatChecks {
    public static void main(String[] args)throws Exception{
        long now=System.currentTimeMillis();
        var data=JsonParser.parseString("""
          {"rows":[{"name":"[Lvl 1] Rabbit","id":"PET;RABBIT;MYTHIC;L1","from_tier":"Legendary","to_tier":"Mythic",
          "buy_uuid":"12345678901234567890123456789012","secs":60,"confidence":95,"profit":300000,"total_cost":2000000,
          "sell_bin":2350000,"sell":2350000,"fees":50000,"buy":1900000,"upgrade":100000,"mats_cost":0,"materials":[],
          "complete":true,"sold_7d":30,"listings":3}]}
          """).getAsJsonObject();
        var row=data.getAsJsonArray("rows").get(0).getAsJsonObject();
        row.addProperty("updated_at",now);
        var picks=new ArrayList<Pick>();
        CoachMarkets.parse(5,16,data,now,picks);
        row.remove("from_tier");
        CoachMarkets.parse(5,16,data,now,picks);
        assert picks.size()==1;
        Pick rabbit=picks.getFirst();
        assert rabbit.route().contains("Legendary to Mythic")&&rabbit.action().contains("Taming level 25");
        Pick other=new Pick(4,"TEST","Rabbit","Kat · Epic to Legendary",1,2000000,300000,95,now+60000,0,"",List.of(),List.of(new Access("other","Rabbit","Epic to Legendary")));
        Pick craft=new Pick(1,"CRAFT","Craft",OFFER_NAME,1,2000000,300000,95,now+60000,0,"",List.of(),List.of(new Access("craft","Craft","Recipe")));
        Path dir=Files.createTempDirectory("kat"),file=dir.resolve("goal");
        var core=new AlertsCore(null,dir.resolve("cfg"));
        var t=new BzTracker(dir.resolve("trades"),now);
        var c=new ProfitCoach(file,t,core,null);
        c.start(1e6,2e7,2,0,16|OFFER,true);
        c.pool=List.of(rabbit,other);
        assert c.choose(now)==null;
        c.toggle(BAZAAR);c.toggle(AUCTION);
        assert c.choose(now)==null;
        c.toggle(rabbit.requirements().getFirst());
        assert c.choose(now)==rabbit&&!other.fits(c,now);
        c.toggle(other.requirements().getFirst());
        c.next=rabbit;c.skip(false);assert !c.katActive()&&other.fits(c,now);
        assert c.next==other;
        c.act(rabbit,true);assert !c.katActive();
        c.skipped.clear();c.next=c.choose(now);assert c.flips().size()==1;
        c.pool=List.of(rabbit);c.next=c.choose(now);assert c.next==rabbit;c.skip(true);
        assert c.katActive()&&!other.fits(c,now)&&c.held()==2000000;
        c=new ProfitCoach(file,t,core,null);
        c.pool=List.of(other,craft);
        assert c.choose(now)==null;
        c.toggle(BAZAAR);c.toggle(AUCTION);
        c.toggle(other.requirements().getFirst());
        c.toggle(craft.requirements().getFirst());
        assert c.katActive()&&c.choose(now)==craft;
        c.release(c.goal.katKey);
        assert c.held()==0&&other.fits(c,now)&&!new ProfitCoach(file,t,core,null).katActive();
        System.out.println("Kat tier and single-slot checks passed");
    }
}
