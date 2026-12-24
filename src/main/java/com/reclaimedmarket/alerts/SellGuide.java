package com.reclaimedmarket.alerts;

import java.util.*;
import java.util.regex.Pattern;

/** Local, session-only guidance for explicitly reserved direct Bazaar flips. */
final class SellGuide {
    static final class Batch {
        final int total;
        int collected,listed;
        double unit;
        boolean setup;
        Batch(int total){this.total=total;}
        int ready(){return collected-listed;}
    }
    final Map<String,Batch> batches=new HashMap<>();
    void reserve(ProfitCoach.Pick p){
        batches.remove(ItemNames.key(p.name()));
        if(p.method()==0&&p.count()>0)batches.put(ItemNames.key(p.name()),new Batch(p.count()));
    }
    String chat(String raw,ProfitCoach c,long now){
        String line=BzTracker.plain(raw);
        if(!line.startsWith("[Bazaar]"))return "";
        var setup=OrderWatch.SET.matcher(line);
        if(setup.matches()){
            String key=ItemNames.key(setup.group(3));
            Batch b=batches.get(key);
            if(b==null)return "";
            try{
                int n=OrderWatch.count(setup.group(2));
                if(setup.group(1).equalsIgnoreCase("Sell Offer")){
                    if(n<=0||n>b.ready())batches.remove(key);
                    else b.listed+=n;
                }else{
                    double cost=BzTracker.receiptCoins(setup.group(4));
                    if(b.setup||n!=b.total||!(cost>0&&Double.isFinite(cost))||!c.goal.held.containsKey(key)){
                        batches.remove(key);return "Check your order and Coach budget.";
                    }
                    b.unit=cost/n;b.setup=true;
                    c.goal.held.put(key,cost);c.check=0;c.save();
                }
            }catch(NumberFormatException bad){batches.remove(key);}
            return "";
        }
        var e=BzTracker.parse(line,now);
        if(e==null){
            String plain=ItemNames.key(line);
            if(plain.contains("cancel")||plain.contains("claimed")||plain.contains("setup"))
                batches.keySet().removeIf(plain::contains);
            return "";
        }
        String key=ItemNames.key(e.item);
        var b=batches.get(key);
        if(b==null)return "";
        if(!line.regionMatches(true,9,"Claimed ",0,8)){batches.remove(key);return "";}
        if(!e.buy)return "";
        if(!b.setup||e.units<=0||e.units!=Math.rint(e.units)||b.collected+e.units>b.total||
            !Double.isFinite(e.coins)||Math.abs(e.coins-e.units*b.unit)>.51||!c.goal.held.containsKey(key)){
            batches.remove(key);return "Claim unclear. Check Orders and Budget.";
        }
        b.collected+=(int)e.units;
        int remaining=b.total-b.collected;
        if(remaining==0)c.goal.held.remove(key);
        else c.goal.held.put(key,remaining*b.unit);
        c.syncHistory();c.check=0;c.save();
        return e.item+" · "+b.collected+"/"+b.total+" claimed · "+remaining+" unclaimed. Review "+b.ready()+" in Create Sell Offer.";
    }
    static final Pattern OPTION=Pattern.compile("(?i)^Best Offer\\s*[-−]\\s*0[.]1(?: coins?)?$");
    static final Pattern PRICE=Pattern.compile("(?i)^(?:Unit price|Price per unit|Price per item|Price): ([0-9]+(?:,[0-9]{3})*(?:[.][0-9]+)?) coins?(?: each)?[.!]?$");
    static double visiblePrice(List<String> lore){
        double value=Double.NaN;
        for(String line:lore){
            var m=PRICE.matcher(line.strip());
            if(m.matches()){
                if(!Double.isNaN(value))return Double.NaN;
                value=Double.parseDouble(m.group(1).replace(",",""));
            }
        }
        return value;
    }
    record Advice(boolean green,boolean loss,String text){}
    static Advice evaluate(int qty,double paid,double visible,double bid,double offer,double tax,long age){
        if(age<0||age>15000||qty<1||!(paid>0&&visible>0&&bid>0&&offer>bid&&tax>=0&&tax<1)
                ||!Double.isFinite(visible+paid+bid+offer)||Math.abs(visible-(offer-.1))>.001)
            return new Advice(false,false,"Refresh prices");
        double net=Math.floor((visible*(1-tax)-paid)*qty);
        if(net<=0)return new Advice(false,true,"Wait · Est. "+AlertsCore.shortNum(net));
        if(visible<=bid)return new Advice(false,false,"Spread too narrow");
        return new Advice(true,false,"Est. +"+AlertsCore.shortNum(net));
    }
}
