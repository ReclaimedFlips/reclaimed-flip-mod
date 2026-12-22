package com.reclaimedmarket.alerts;

import com.google.gson.*;
import java.util.*;
import static com.reclaimedmarket.alerts.AlertsCore.shortNum;

final class SmartTools {
    static double net(double price) {
        return price*(price>100_000_000?.975:price>=10_000_000?.98:.99)
            - Math.min(.01*price,Math.max(0,price-1_000_000));
    }
    static long breakEven(double cost) {
        // Search each fee bracket separately. At a threshold net can fall.
        long lo=1;
        for(long hi:new long[]{1_000_000,9_999_999,100_000_000,1_000_000_000_000L}) {
            if(net(hi)<cost){lo=hi+1; continue;}
            while(lo<hi){long mid=(lo+hi)/2;if(net(mid)>=cost)hi=mid;else lo=mid+1;}
            return lo;
        }
        return -1;
    }
    static String risk(int score,double gain,double cost) {
        String rating=score>=80?"High":score>=60?"Medium":"Low";
        return rating+" confidence "+score+"/100"+(cost>0 && gain>=cost*.5?" · Unusual margin, check prices":score<60?" · Weak signal":"");
    }
    static List<String> plan(JsonObject item,Map<String,Integer> stock) {
        if(!(item.get("craft_plan") instanceof JsonObject c))
            return List.of("No priced recipe. Check the Craft Routes update and market freshness.");
        var result=new ArrayList<String>();
        var plan=c.getAsJsonObject("plan");
        double remaining=0;
        for(var part:c.getAsJsonArray("parts")){
            var row=part.getAsJsonObject();
            int qty=row.get("qty").getAsInt();
            int have=Math.min(qty,stock.getOrDefault(row.get("id").getAsString(),0));
            double needed=(qty-have)*row.get("price").getAsDouble();
            remaining+=needed;
            result.add(row.get("name").getAsString()+" · have "+have+"/"+qty+" · "+row.get("source").getAsString()+" "+shortNum(needed));
        }
        result.addFirst(item.get("name").getAsString()+" ×"+c.get("out_count")+" · full cost "+shortNum(c.get("cost").getAsDouble())
            +" · still need ~"+shortNum(remaining));
        int step=0;
        for(var part:plan.getAsJsonArray("steps")){
            var row=part.getAsJsonObject();
            var parts=new StringJoiner(", ");
            for(var p:row.getAsJsonArray("parts"))parts.add(p.getAsString());
            result.add(++step+". "+parts+" → "+row.get("output")+" × "+row.get("name").getAsString());
        }
        result.add(c.get("profit").isJsonNull()?"No supported resale estimate":
            "Est. batch profit "+shortNum(c.get("profit").getAsDouble())+" after fees at full cost");
        result.add("Inventory IDs only. Check modifiers and unlocks before crafting.");
        return result;
    }
    record Watch(String id,String name,boolean below,double limit) {
        String label(){return name+(below?" · ask ≤ ":" · bid ≥ ")+shortNum(limit);}
        double quote(JsonObject item){
            if(!(item.get("bazaar") instanceof JsonObject b))return Double.NaN;
            long age=item.get("now").getAsLong()-b.get("updated_at").getAsLong();
            if(age<0 || age>=120000)return Double.NaN;
            return b.get(below?"sell_offer":"buy_order").getAsDouble();
        }
        boolean hit(double value){return Double.isFinite(value)&&value>0&&(below?value<=limit:value>=limit);}
    }
}
