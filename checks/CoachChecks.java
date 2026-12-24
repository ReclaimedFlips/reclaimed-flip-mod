package com.reclaimedmarket.alerts;
import java.nio.file.*;
import java.util.*;
import static com.reclaimedmarket.alerts.ProfitCoach.*;

public class CoachChecks {
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("coach"),file=dir.resolve("goal");
        long now=System.currentTimeMillis();
        var core=new AlertsCore(null,dir.resolve("cfg"));
        var tracker=new BzTracker(dir.resolve("trades"),now);
        var c=new ProfitCoach(file,tracker,core,null);
        c.orders.command("orders set 7 4 0.6 75000 6",tracker,x->{});
        c.orders.command("orders off",tracker,x->{});
        c=new ProfitCoach(file,tracker,core,null);
        var o=c.orders;
        assert !o.enabled&&o.minutes==7&&o.checks==4&&o.cooldown==6&&o.gap==.6&&o.floor==75000;
        o.command("orders set 0 1 1 1 1",tracker,x->{});
        assert o.minutes==7;
        o.command("orders on",tracker,x->{});
        assert new ProfitCoach(file,tracker,core,null).orders.enabled;
        Files.writeString(dir.resolve("goal.orders.json"),"broken");
        assert new ProfitCoach(file,tracker,core,null).orders.minutes==10;
        c.online=true;c.start(1e6,2e7,2,0,OFFER,true);
        var p=new Pick(1,"FISH","Fish",OFFER_NAME,1,1800000,270000,90,now+90000,0,"",List.of(),List.of(new Access("fish","Fish","Recipe"),new Access("base","Base","Recipe")));
        c.pool=List.of(p);
        assert c.choose(now)==null;
        c.toggle(BAZAAR);c.toggle(p.requirements().getFirst());
        assert c.choose(now)==null;
        c.toggle(p.requirements().getLast());
        assert c.choose(now)==p;
        core.minProfit=500000;
        assert c.choose(now)==null&&c.guidance(now).action().contains("Bazaar");
        core.minProfit=0;core.purse=500000;
        assert c.choose(now)==null&&c.guidance(now).action().contains("Budget");
        core.purse=0;c.skipped.put(p.key(),now+500);
        assert c.choose(now)==null&&c.advice(now).contains("hidden");
        assert c.choose(now+501)==p&&c.hint==null;
        assert c.choose(now+90000)==null&&c.hint==null;
        c.next=p;c.clearAccess();assert c.next==null&&c.choose(now)==null;
        var sponge=new Pick(0,"SPONGE","Sponge","Bazaar",256,4551731,631351,93,now+90000,0,"",List.of());
        c.pool=List.of(sponge);c.goal.mask=1;c.goal.capital=60e6;
        assert c.choose(now)==null;c.toggle(BAZAAR);assert c.choose(now)==sponge;
        c.start(100e6,25e6,6,0,1,false);
        var list=new ArrayList<Pick>();
        for(String name:List.of("Ticket","Ticket","Fish","Stone","Carrot","Melon","Wood"))
            list.add(new Pick(0,name,name,"Bazaar",256,2e6,300000,95,now+90000,0,"",List.of()));
        c.pool=list;c.next=c.choose(now);
        assert c.flips().size()==5&&c.flips().stream().map(Pick::name).distinct().count()==5;
        assert c.flips().stream().mapToDouble(Pick::gain).sum()==1500000;
        var fifth=c.flips().getLast();
        c.act(fifth,true);
        assert c.held()==2e6&&!c.flips().contains(fifth)&&c.flips().size()==5;
        var second=c.flips().get(1);
        c.act(second,false);
        assert !c.flips().contains(second)&&c.flips().size()==4;
        c.act(second,true);assert c.held()==2e6;
        c.goal.held.put("previous",11e6);
        c.next=c.choose(now);
        assert c.flips().size()==2&&c.flips().stream().mapToDouble(Pick::cost).sum()<=c.available();
        var stale=c.flips().getFirst();
        c.pool=List.of();c.next=c.choose(now);c.act(stale,true);
        assert c.held()==13e6&&c.flips().isEmpty();
        c.tracking=false;
        assert c.advice(now).contains("Profit");
        System.out.println("Coach onboarding and preference checks passed");
    }
}
