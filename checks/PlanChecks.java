package com.reclaimedmarket.alerts;
import java.nio.file.*;
import java.util.*;
import com.google.gson.*;
import static com.reclaimedmarket.alerts.ProfitCoach.*;
public class PlanChecks {
 public static void main(String[] args)throws Exception{
    assert minimum(tradeLimit(5e6,0,0),0,false)==25000;
    assert minimum(500000,0,true)==250000;
    assert minimum(500000,500000,false)==500000;
    assert tradeLimit(10e6,0,500000)==500000;
    long now=System.currentTimeMillis();
    var d=Files.createTempDirectory("plan");
    var core=new AlertsCore(null,d.resolve("settings"));
    var c=new ProfitCoach(d.resolve("goal"),new BzTracker(d.resolve("history"),now),core,null);
    c.start(10e6,50e6,6,0,OFFER|1,false);c.toggle(BAZAAR);
    var data=JsonParser.parseString("""
    {"entries":[{"id":"BOWL","name":"Bowl","confidence":95,"out_count":2,"volume":175000,"buy_week":175000,"sell_week":175000,"buy":50000,"sell":57000,"tax_each":750,"profit":6250,"plan":{"lines":[{"qty":4,"name":"Test","source":"Bazaar buy order","price":25000}],"steps":[{"id":"BOWL","name":"Bowl","output":2}]}}]}
    """).getAsJsonObject();
    var r=data.getAsJsonArray("entries").get(0).getAsJsonObject();
    r.addProperty("updated_at",now);
    r.getAsJsonObject("plan").getAsJsonArray("lines").get(0).getAsJsonObject().addProperty("stamp",now);
    var rows=new ArrayList<Pick>();
    r.addProperty("buy_week",174999);CoachMarkets.parse(1,OFFER,data,now,rows);assert rows.isEmpty();
    r.addProperty("buy_week",175000);CoachMarkets.parse(1,OFFER,data,now,rows);
    var craft=rows.stream().filter(x->x.count()==40).findFirst().orElseThrow();
    assert craft.gain()==250000&&craft.cost()==2000000&&craft.steps().get(1).contains("80 x Test");
    assert craft.steps().stream().anyMatch(x->x.equals("40 x Bowl"));
    assert !rows.getFirst().fits(c,now);
    var plan=c.scenario(10e6,0,OFFER,false,now);
    assert plan.limit()==1e6&&plan.floor()==50000&&plan.target(12,2)==6e6;
    var small=new ArrayList<Pick>();
    CoachMarkets.parse(1,OFFER,data,now,small,500000,25000);
    c.start(1e6,5e6,12,0,OFFER,false);c.pool=small;c.next=c.choose(now);
    assert c.next!=null&&c.next.cost()==500000;
    assert c.scenario(5e6,0,OFFER,false,now).live();
    c.goal.fixedFloor=true;assert c.choose(now)==null;c.goal.fixedFloor=false;
    c.start(10e6,50e6,6,0,OFFER|1,false);
    var direct=new Pick(0,"T","Ticket","Bazaar",512,4e6,650000,95,now+90000,0,"",List.of());
    c.pool=List.of(direct,craft);c.next=c.choose(now);
    assert c.next==craft&&c.flips().size()==2;
    c.guideChat("[Bazaar] Sell Offer Setup! 40x Bowl for 2,280,000 coins!",now);
    assert c.next==direct&&c.flips().size()==1&&c.book.earned==0;
    c.guideChat("[Bazaar] Your Sell Offer for 40x Bowl was cancelled!",now);
    assert c.choose(now)==craft;
    r.addProperty("volume",1e7);r.addProperty("buy_week",1e7);r.addProperty("sell_week",1e7);
    r.addProperty("buy_orders",8);r.addProperty("sell_orders",7);r.addProperty("flip_units",256);
    r.add("reasons",new JsonArray());rows.clear();CoachMarkets.parse(0,1,data,now,rows);
    assert rows.getLast().count()==4096;
    System.out.println("Goal, floor, demand, scaling, ranking, listing and large batch checks passed");
 }
}
