package com.reclaimedmarket.alerts;
import java.util.*;
import com.google.gson.*;
public class OrderChecks {
 public static void main(String[] args){
    var watch=new OrderWatch();
    long now=10000000;
    var sell=OrderWatch.parse("SELL Test",List.of("Price per unit: 2,000 coins","Filled: 10/100 10%"));
    assert sell.left()==90;
    assert OrderWatch.parse("BUY Test",List.of("Price per unit: 2,000 coins","Filled: 100/100 100%"))==null;
    watch.scan(List.of(sell),now);
    var w=watch.rows.get(sell.key());
    var q=JsonParser.parseString("""
      {"name":"Test","instant_sell":900,"instant_buy":1900,"sell":1899.9,"tax_each":23.74875,"volume":50000,"confidence":95,"buy_orders":5,"sell_orders":6,"reasons":[]}
    """).getAsJsonObject();
    for(int i=0;i<3;i++){
        q.addProperty("updated_at",now+i*30000);
        for(int j=0;j<4;j++)w.quote(q,now+i*30000,.5);
        assert w.streak==i+1;
    }
    watch.select(now+60000);assert watch.focus==w;
    assert !watch.behind(w,now+180000);
    watch.select(now+100000);assert watch.focus==null;
    var partial=new OrderWatch.Order(false,"Test",2000,100,11);
    watch.scan(List.of(partial),now+200000);
    watch.select(now+600000);assert watch.focus==null;
    watch.select(now+800000);assert watch.focus!=null;
    watch.scan(List.of(partial,partial),now+810000);assert watch.rows.isEmpty();
    watch.connection=new Object();
    watch.chat("[Bazaar] BUY ORDER SETUP! 100x Test for 100,000 coins!",now);
    var b=watch.rows.values().iterator().next();
    assert b.o.price()==1000&&b.o.buy();
    q.addProperty("instant_sell",1005);
    b.quote(q,now+60000,.5);assert b.streak==1;
    watch.chat("[Bazaar] Your Buy Order for 100x Test was filled!",now);
    assert watch.rows.isEmpty();
    System.out.println("Order monitor checks passed");
 }
}
