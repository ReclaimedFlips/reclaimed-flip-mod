package com.reclaimedmarket.alerts;
import java.nio.file.*;
import java.util.*;
import static com.reclaimedmarket.alerts.ProfitCoach.*;
public class SellGuideChecks {
 public static void main(String[] args)throws Exception{
    var dir=Files.createTempDirectory("sellguide");
    long now=System.currentTimeMillis();
    var tracker=new BzTracker(dir.resolve("log"),now);
    var file=dir.resolve("goal");
    var core=new AlertsCore(null,dir.resolve("cfg"));
    var c=new ProfitCoach(file,tracker,core,null);
    c.start(1e6,20e6,2,0,1,false);
    assert !c.goal.guided;
    c.toggleGuide();c.toggle(BAZAAR);
    assert new ProfitCoach(file,tracker,core,null).goal.guided;
    var ticket=new Pick(0,"TICKET","Jacob's Ticket","Bazaar",256,1792000,260000,95,now+90000,0,"",List.of());
    c.pool=List.of(ticket);c.next=c.choose(now);c.act(ticket,true);
    var w=c.orders;w.connection=new Object();
    String set="[Bazaar] Buy Order Setup! 256x Jacob's Ticket for 1,792,000 coins!";
    w.chat(set,now);c.guideChat(set,now);
    long t=System.currentTimeMillis()+1;
    int done=0;
    for(int n:new int[]{64,128,64}){
        done+=n;
        String line="[Bazaar] Claimed "+n+"x Jacob's Ticket worth "+n*7000+" coins bought for 7,000 each!";
        if(done==64)w.scan(List.of(new OrderWatch.Order(true,"Jacob's Ticket",7000,256,64)),t);
        tracker.accept(BzTracker.parse(line,t),true);
        c.guideChat(line,t);w.chat(line,t++);
        assert c.guide.batches.get("jacob's ticket").ready()==done;
        assert c.held()==(256-done)*7000&&c.book.invested==done*7000;
        assert c.book.earned==0;
        if(done<256)assert w.rows.get(w.rows.keySet().iterator().next()).o.left()==256-done;
        else assert w.rows.isEmpty();
    }
    c.guideChat("[Bazaar] Sell Offer Setup! 64x Jacob's Ticket for 72,000 coins!",t);
    assert c.guide.batches.get("jacob's ticket").ready()==192;
    c.clearAccess();assert c.guide.batches.isEmpty();
    c.guide.reserve(new Pick(1,"TEST","Test",OFFER_NAME,1,100,10,95,t,0,"",List.of()));
    assert c.guide.batches.isEmpty();
    assert SellGuide.OPTION.matcher("Best Offer -0.1").matches();
    assert !SellGuide.OPTION.matcher("Best Offer").matches();
    assert SellGuide.visiblePrice(List.of("Unit price: 22,000 coins"))==22000;
    assert SellGuide.evaluate(64,20000,22000,20000,22000.1,.0125,10).green();
    assert SellGuide.evaluate(64,20000,20000,19000,20000.1,.0125,10).loss();
    assert !SellGuide.evaluate(64,20000,22000,20000,22000.1,.0125,15001).green();
    assert !SellGuide.evaluate(64,20000,22000,20000,22500,.0125,1).green();
    assert !SellGuide.evaluate(64,20000,22000,20000,22000.1,Double.NaN,1).green();
    System.out.println("Partial claims, order tracking, reservations and sell guidance passed");
 }
}
