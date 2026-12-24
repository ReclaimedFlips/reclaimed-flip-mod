package com.reclaimedmarket.alerts;

import com.google.gson.*;
import java.util.*;
import static com.reclaimedmarket.alerts.ProfitCoach.*;
import static com.reclaimedmarket.alerts.AlertsCore.shortNum;

final class CoachMarkets {
    static final String[] PATHS={"bazaar","crafts?kind=bazaar","crafts?kind=instant","crafts?kind=auction","auctions","kat"};
    static final int[] MASKS={9,OFFER,INSTANT,BIN,4,16};
    static Batch load(AlertsCore core,int mask,double limit,double minimum){
        var list=new ArrayList<Pick>();int failed=0;
        for(int i=0;i<PATHS.length;i++){
            if((mask&MASKS[i])==0)continue;
            try{
                String json=core.get("/api/"+PATHS[i],12);
                parse(i,mask,JsonParser.parseString(json).getAsJsonObject(),System.currentTimeMillis(),list,limit,minimum);
            }catch(AlertsCore.RateLimited limited){return new Batch(list,failed+1,limited.delayMillis);}
            catch(Exception e){failed++;}
        }
        return new Batch(list,failed,0);
    }
    static double num(JsonObject o,String k){
        double n=o.get(k).getAsDouble();
        if(!Double.isFinite(n))throw new IllegalArgumentException();
        return n;
    }
    static String str(JsonObject o,String k){return o.get(k).getAsString().replaceAll("[\\p{Cntrl}§]","");}
    static String price(double x){return String.format(Locale.ROOT,"%,.1f",x);}
    static SortedSet<Integer> sizes(int max,double gain,double minimum){
        var sizes=new TreeSet<Integer>();
        for(int n:new int[]{1,2,4,8,16,32,64,128,256,384,512,640,768,1024,1536,2048,3072,4096})
            if(n<=max)sizes.add(n);
        if(max>0)sizes.add(max);
        int floor=(int)Math.ceil(minimum/gain);
        if(floor>0&&floor<=max)sizes.add(floor);
        return sizes;
    }
    static void parse(int feed,int mask,JsonObject data,long now,List<Pick> picks)throws Exception{
        parse(feed,mask,data,now,picks,Double.POSITIVE_INFINITY,FLOOR);
    }
    static void parse(int feed,int mask,JsonObject data,long now,List<Pick> picks,double limit,double minimum)throws Exception{
        if((mask&MASKS[feed])==0)return;
        Map<String,JsonObject> prices=new HashMap<>();
        for(var el:data.getAsJsonArray(feed==5?"rows":"entries")){
            try{
                var r=el.getAsJsonObject();
                long stamp=(long)num(r,"updated_at"),expiry=stamp+(feed>=3?150000:120000);
                if(stamp>now+10000||expiry<=now)continue;
                String name=str(r,"name"),id=str(r,"id");
                int score=(int)num(r,"confidence");
                if(feed==0)prices.put(id,r);
                if(score<65||score>100||num(r,"profit")<=0)continue;
                if(feed==0&&(mask&1)==0)continue;
                ArrayList<String> steps=new ArrayList<>();
                var needs=new ArrayList<Access>();
                int qty=1;
                double cost,net;
                String route;
                int method;
                long duration=0;
                if(feed<=2){
                    double vol=Math.min(num(r,"volume"),Math.min(num(r,"buy_week"),num(r,"sell_week")));
                    if(vol<10000)continue;
                    double buy=num(r,"buy"),sell=num(r,"sell"),tax=num(r,"tax_each");
                    if(buy<=0||sell<=0||tax<0||Math.abs(sell-buy-tax-num(r,"profit"))>.1)continue;
                    if(feed==0){
                        if(num(r,"buy_orders")<3||num(r,"sell_orders")<3||r.get("reasons").toString().contains("jumpy"))continue;
                        // flip_units is the website's example size, not order book depth.
                        for(int n:sizes((int)Math.min(4096,Math.min(limit/buy,vol/1680)),num(r,"profit"),minimum)){
                            if(n*num(r,"profit")+1e-6<minimum)continue;
                            picks.add(new Pick(0,id,name,"Bazaar",n,buy*n,num(r,"profit")*n,score,expiry,0,
                                "Buy order "+price(buy)+" then check live sell offers",
                                List.of("Place buy order for "+n+" at "+price(buy)+" each.",
                                "After claiming, check Best Offer -0.1 and fees.","Tax ~"+price(tax*n)+" · check both orders still fill.")));
                        }
                        continue;
                    }
                    if(num(r,"buy_week")<175000)continue;
                    method=1;route=feed==1?OFFER_NAME:INSTANT_NAME;
                    qty=(int)num(r,"out_count");
                    if(qty>vol/1680)continue;
                    cost=buy*qty;net=(sell-tax)*qty;
                    steps.add(feed==1?"Create a sell offer for "+qty+". Check Best Offer -0.1 and fees.":"Insta-sell "+qty+" at "+price(sell)+" each.");
                }else if(feed==3){
                    if(num(r,"sold_24h")<5||num(r,"lowest")<num(r,"typical"))continue;
                    method=1;route=BIN_NAME;qty=(int)num(r,"out_count");
                    cost=num(r,"buy")*qty;net=(num(r,"typical")-num(r,"fees"))*qty;
                    if(qty!=1||num(r,"fees")<0)continue;
                    steps.add("List one BIN at "+price(num(r,"typical"))+".");
                }else if(feed==4){
                    if(r.has("kind")&&str(r,"kind").equals("gear")||!r.getAsJsonObject("mods").isEmpty()
                        ||num(r,"quantity")!=1||num(r,"sold_24h")<5||num(r,"listings")<3
                        ||num(r,"second")<num(r,"typical")||r.get("reasons").toString().contains("hidden difference"))continue;
                    method=2;route="Plain BIN";cost=num(r,"lowest");net=num(r,"typical")-num(r,"fees");
                    steps.add("Check plain copy and competing BINs first.");
                    steps.add("Buy up to "+price(cost)+" · list ~"+price(num(r,"typical")));
                    steps.add("Fees ~"+price(num(r,"fees"))+" · "+(int)num(r,"sold_24h")+" sales / day");
                }else{
                    if(!r.get("complete").getAsBoolean()||num(r,"sold_7d")<14||num(r,"listings")<2
                        ||num(r,"sell_bin")<num(r,"sell")||str(r,"buy_uuid").length()<32)continue;
                    var tiers=List.of("Common","Uncommon","Rare","Epic","Legendary","Mythic");
                    String from=str(r,"from_tier"),to=str(r,"to_tier");
                    int tier=tiers.indexOf(from);
                    if(tier<0||tier+1>=tiers.size()||!tiers.get(tier+1).equals(to))continue;
                    method=4;route="Kat · "+from+" to "+to;cost=num(r,"total_cost");net=num(r,"sell")-num(r,"fees");
                    if(Math.abs(cost-num(r,"buy")-num(r,"upgrade")-num(r,"mats_cost"))>.1)continue;
                    duration=(long)num(r,"secs")*1000;
                    boolean rabbit=id.startsWith("PET;RABBIT;")&&from.equals("Legendary")&&to.equals("Mythic");
                    needs.add(new Access("kat/"+id+"/"+from+"/"+to,name,from+" to "+to+(rabbit?" · Taming 25+":" · Check Kat")));
                    if(rabbit)steps.add("Requires Taming level 25.");
                    steps.add("Buy "+from+" "+name+" · upgrade to "+to);
                    steps.add("Kat time: "+duration/60000+" min. Track Kat reserves this slot locally.");
                    steps.add("Pet "+price(num(r,"buy"))+" + Kat "+price(num(r,"upgrade")));
                    for(var part:r.getAsJsonArray("materials")){
                        var m=part.getAsJsonObject();steps.add((int)num(m,"qty")+" × "+str(m,"name"));
                    }
                    steps.add("Materials ~"+price(num(r,"mats_cost"))+" · list "+price(num(r,"sell")));
                }
                if(qty<=0||cost<=0||duration<0||Math.abs(net-cost-num(r,"profit")*qty)>.5)continue;
                if(method==1){
                    int max=1;
                    if(feed==1||feed==2){
                        double weekly=Math.min(num(r,"volume"),num(r,feed==1?"buy_week":"sell_week"));
                        max=(int)Math.min(4096/qty,Math.min(limit/cost,weekly/1680/qty));
                        if(max<1)continue;
                    }
                    var baseSteps=steps;
                    double baseCost=cost,baseNet=net;
                    int baseQty=qty;
                    for(int repeats:sizes(max,baseNet-baseCost,minimum)){
                        if(repeats>1&&(baseNet-baseCost)*repeats+1e-6<minimum)continue;
                        steps=new ArrayList<>(baseSteps);
                        qty=baseQty*repeats;cost=baseCost*repeats;net=baseNet*repeats;
                        var plan=r.getAsJsonObject("plan");
                        double sum=0;String sellLine=steps.removeFirst();
                        if(feed==1)sellLine="Create a sell offer for "+qty+". Check Best Offer -0.1 and fees.";
                        if(feed==2)sellLine="Check Insta-Sell payout for "+qty+" before selling.";
                        if(num(r,"out_count")!=baseQty)continue;
                        steps.add("1. Check the recipe unlock before buying.");
                        boolean orders=false;
                        for(var e:plan.getAsJsonArray("lines")){
                            var p=e.getAsJsonObject();
                            String source=str(p,"source");
                            boolean order=source.equals("Bazaar buy order");
                            if(!order&&!source.equals("Bazaar Insta-Buy"))throw new IllegalArgumentException();
                            orders|=order;
                            int units=(int)num(p,"qty");
                            double unit=num(p,"price"),ts=num(p,"stamp");
                            if(units<=0||units!=num(p,"qty")||unit<=0||ts>now+10000)throw new IllegalArgumentException();
                            units=Math.multiplyExact(units,repeats);
                            if(units>71680)throw new IllegalArgumentException();
                            sum+=units*unit;
                            expiry=Math.min(expiry,(long)ts+150000);
                            steps.add((order?"Buy order: ":"Insta-Buy: ")+units+" x "+str(p,"name")+" at "+price(unit)+" each.");
                        }
                        if(sum<=0||Math.abs(sum-cost)>.5*repeats||expiry<=now)continue;
                        steps.add("Budget "+price(cost)+" total."+(orders?" Wait for orders to fill.":""));
                        var crafts=plan.getAsJsonArray("steps");
                        if(crafts.isEmpty())continue;
                        var result=crafts.get(crafts.size()-1).getAsJsonObject();
                        if(!id.equals(str(result,"id"))||num(result,"output")!=baseQty)continue;
                        steps.add("2. Craft in this order.");
                        for(var e:crafts){
                            var p=e.getAsJsonObject();
                            int output=(int)num(p,"output");
                            if(output<=0||output!=num(p,"output"))throw new IllegalArgumentException();
                            String recipe=str(p,"id"),display=str(p,"name");
                            if(recipe.isBlank()||display.isBlank())throw new IllegalArgumentException();
                            if(repeats==1)needs.add(CollectionBook.need(recipe,display));
                            output=Math.multiplyExact(output,repeats);
                            steps.add(output+" x "+display);
                        }
                        if(needs.stream().allMatch(a->a==CollectionBook.FREE))steps.set(0,"1. No recipe unlock required.");
                        else if(needs.stream().anyMatch(a->a.key().startsWith("craft/")))steps.set(0,"1. You confirmed a recipe. Check it before buying.");
                        else steps.set(0,"1. Recipe access checked. Verify prices.");
                        if(feed==3)steps.add("Compare plain BINs first. Lowest "+price(num(r,"lowest"))+".");
                        steps.add("3. "+sellLine);
                        double gross=num(r,feed==3?"typical":"sell")*qty;
                        steps.add("Gross "+price(gross)+" - "+(feed==3?"AH fees ":"tax ")+price(gross-net)+
                            " - cost "+price(cost)+" = est. "+price(net-cost)+".");
                        if(feed==1){
                            double breakEven=Math.ceil(cost*gross/net/qty*10)/10;
                            steps.add("Break-even at quoted tax: "+price(breakEven)+" each. Recheck before crafting.");
                            steps.add("Sell offers can take time. Insta-Sell pays a different price.");
                        }else if(feed==2)steps.add("Check the full stack payout. Large orders can move the price.");
                        else steps.add("Check upgrades and fees. A cheaper listing can undercut you.");
                        if(feed<=2)steps.add("7-day average: "+(long)(num(r,"buy_week")/7)+" bought per day. Verify depth.");
                        picks.add(new Pick(method,id,name,route,qty,cost,net-cost,score,expiry,duration,steps.getFirst(),steps,List.copyOf(needs)));
                    }
                    continue;
                }
                picks.add(new Pick(method,id,name,route,qty,cost,net-cost,score,expiry,duration,steps.getFirst(),steps,List.copyOf(needs)));
            }catch(RuntimeException incomplete){ /* Incomplete quotes are ineligible. */ }
        }
        if(feed==0&&(mask&8)!=0)forge(prices,picks,num(data,"tax_pct")/100);
    }
    static void forge(Map<String,JsonObject> prices,List<Pick> picks,double tax)throws Exception{
        try(var stream=CoachMarkets.class.getResourceAsStream("/rf-forge.json")){
            var catalog=JsonParser.parseReader(new java.io.InputStreamReader(stream,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            recipe:for(var e:catalog.getAsJsonArray("forge")){
                var f=e.getAsJsonObject();String id=str(f,"id");
                var sale=prices.get(id);if(sale==null)continue;
                long stamp=(long)num(sale,"updated_at");
                int count=(int)num(f,"count");
                double cost=num(f,"coins"),sell=num(sale,"instant_sell");
                long ms=(long)num(f,"seconds")*1000;
                var steps=new ArrayList<String>();
                steps.add("HOTM "+(int)num(f,"hotm")+" · "+ms/60000+" min · coins "+price(cost));
                for(var line:f.getAsJsonArray("ingredients")){
                    var p=line.getAsJsonArray();var r=prices.get(p.get(0).getAsString());if(r==null)continue recipe;
                    int n=p.get(2).getAsInt();double price=num(r,"instant_buy");
                    if(price<=0||n>num(r,"volume")/1680)continue recipe;
                    cost+=n*price;stamp=Math.min(stamp,(long)num(r,"updated_at"));
                    steps.add("Buy "+n+" × "+p.get(1).getAsString()+" @ "+price(price));
                }
                double profit=sell*count*(1-tax)-cost;
                if(cost<=0||profit<=0||ms<=0||count>num(sale,"volume")/1680)continue;
                steps.add("Forge then insta-sell ~"+price(sell)+" each. Recheck prices.");
                int hotm=(int)num(f,"hotm");
                var forgeAccess=new Access("forge/"+id+"/"+hotm,str(f,"name"),"Forge · HOTM "+hotm+" + recipe");
                var requirements=List.of(forgeAccess);
                if(id.startsWith("PERFECT_")&&id.endsWith("_GEM")){
                    if(!CollectionBook.recipes.containsKey(id))continue;
                    requirements=List.of(CollectionBook.need(id,str(f,"name")),
                        new Access("forge/perfect/"+hotm,"Perfect gems · Forge","I have HOTM "+hotm+" and Forge access"));
                }
                picks.add(new Pick(3,id,str(f,"name"),"Forge",count,cost,profit,(int)num(sale,"confidence"),stamp+120000,ms,steps.getFirst(),steps,
                    requirements));
            }
        }
    }
}
