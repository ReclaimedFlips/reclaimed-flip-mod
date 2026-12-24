package com.reclaimedmarket.alerts;

import com.google.gson.*;
import java.util.*;
import java.nio.file.*;
import java.util.regex.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import static com.reclaimedmarket.alerts.BzHud.coins;

/** Session-only observations. Never infer a fill from a public quote. */
final class OrderWatch {
    record Order(boolean buy,String name,double price,int total,int done){
        String key(){return buy+"|"+ItemNames.key(name)+"|"+price+"|"+total;}
        int left(){return total-done;}
    }
    static final Pattern PRICE=Pattern.compile("(?i)^Price per (?:unit|item): ([\\d,.]+) coins?\\b.*");
    static final Pattern FILLED=Pattern.compile("(?i)^Filled: ([\\d,]+)\\s*/\\s*([\\d,]+)\\b.*");
    static final Pattern AMOUNT=Pattern.compile("(?i)^(?:Order amount|Offer amount|Amount|Quantity): ([\\d,]+).*");
    static final Pattern SET=Pattern.compile("(?i)^\\[Bazaar] (Buy Order|Sell Offer) Setup! ([\\d,]+)x (.+?) for ([\\d,.]+) coins?[!.]?$");
    static final Pattern END=Pattern.compile("(?i)^\\[Bazaar] (?:Your )?(Buy Order|Sell Offer) (?:for |of )?([\\d,]+)x (.+?) (?:was filled|has been filled|was cancelled|was canceled)[!.]?$");
    static int count(String s){return Integer.parseInt(s.replace(",",""));}
    static Order parse(String title,List<String> lore){
        boolean buy=title.startsWith("BUY ");
        if(!buy&&!title.startsWith("SELL "))return null;
        String name=title.substring(buy?4:5).strip();
        double price=0;int total=0,done=0;
        try{
            for(String line:lore){
                Matcher m;
                if((m=PRICE.matcher(line)).matches())price=BzTracker.receiptCoins(m.group(1));
                if((m=AMOUNT.matcher(line)).matches()&&total==0)total=count(m.group(1));
                if((m=FILLED.matcher(line)).matches()){done=count(m.group(1));total=count(m.group(2));}
                else if(line.toLowerCase(Locale.ROOT).startsWith("filled:")&&!line.matches("(?i)Filled: 0(?:\\.0+)?%"))return null;
                if(line.toLowerCase(Locale.ROOT).contains("100% filled"))return null;
            }
        }catch(NumberFormatException bad){return null;}
        return name.isEmpty()||price<=0||!Double.isFinite(price)||total<=done?null:new Order(buy,name,price,total,done);
    }
    static final class Watch {
        int claimed;
        Order o;long progress,seen,stamp,snooze,alerted;
        int streak;
        double bid,ask,tax;
        boolean safe;
        Watch(Order order,long now){o=order;progress=seen=now;}
        boolean fresh(long now){return stamp>0&&now>=stamp-10000&&now-stamp<120000;}
        void reset(){stamp=0;streak=0;safe=false;}
        void quote(JsonObject r,long now,double gap){
            if(r==null){reset();return;}
            try{
                long ts=r.get("updated_at").getAsLong();
                if(ts<=stamp||ts<progress)return;
                double b=CoachMarkets.num(r,"instant_sell"),a=CoachMarkets.num(r,"instant_buy");
                double t=CoachMarkets.num(r,"tax_each")/CoachMarkets.num(r,"sell");
                if(ts>now+10000||now-ts>=120000||b<=0||a<=b||!(t>=0&&t<1)){reset();return;}
                if(ts-stamp>120000)streak=0;
                stamp=ts;bid=b;ask=a;tax=t;
                double diff=o.buy?bid-o.price:o.price-ask;
                streak=diff>0&&diff/o.price*100+1e-9>=gap?streak+1:0;
                safe=CoachMarkets.num(r,"volume")>=10000&&CoachMarkets.num(r,"confidence")>=65
                    &&CoachMarkets.num(r,"buy_orders")>=3&&CoachMarkets.num(r,"sell_orders")>=3
                    &&!r.get("reasons").toString().contains("jumpy");
            }catch(Exception bad){reset();}
        }
    }
    final Map<String,Watch> rows=new LinkedHashMap<>();
    int minutes=10,checks=3,cooldown=5;
    double gap=.5,floor=100000;
    boolean enabled=true;
    private Path preferences;
    private record Preferences(boolean enabled,int minutes,int checks,double gap,double floor,int cooldown){}
    private static boolean valid(int m,int c,double g,double p,int d){
        return m>=1&&m<=120&&c>=1&&c<=30&&d>=1&&d<=120&&g>=0&&g<=100&&p>=0&&p<=1e12;
    }
    void load(Path file){
        preferences=file;
        if(!Files.isRegularFile(file))return;
        try{
            var json=JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            if(!json.keySet().containsAll(List.of("minutes","checks","gap","floor","cooldown","enabled"))
                ||!json.getAsJsonPrimitive("enabled").isBoolean())return;
            Preferences a=new Gson().fromJson(json,Preferences.class);
            if(!valid(a.minutes,a.checks,a.gap,a.floor,a.cooldown))return;
            enabled=a.enabled;minutes=a.minutes;checks=a.checks;gap=a.gap;floor=a.floor;cooldown=a.cooldown;
        }catch(Exception ignored){} // Leave the defaults intact on damaged config.
    }
    private String savePreferences(){
        if(preferences==null)return "Session only.";
        try{
            Path tmp=preferences.resolveSibling(preferences.getFileName()+".tmp");
            Files.writeString(tmp,new Gson().toJson(new Preferences(enabled,minutes,checks,gap,floor,cooldown)));
            Files.move(tmp,preferences,StandardCopyOption.REPLACE_EXISTING);
            return "Saved on this device.";
        }catch(Exception e){return "Could not save. Session only.";}
    }
    Watch focus;
    Object connection;
    long next,until;
    CompletableFuture<JsonArray> fetch;
    void clear(){rows.clear();focus=null;fetch=null;next=0;connection=null;}
    void scan(List<Order> orders,long now){
        Map<String,Integer> counts=new HashMap<>();
        for(var o:orders)counts.merge(o.key(),1,Integer::sum);
        rows.keySet().removeIf(k->counts.getOrDefault(k,0)!=1);
        for(var o:orders){
            if(counts.get(o.key())!=1)continue;
            var w=rows.get(o.key());
            if(w==null||o.done!=w.o.done){
                var updated=new Watch(o,now);
                if(w!=null)updated.claimed=w.claimed;
                rows.put(o.key(),updated);
            }
            else w.seen=now;
        }
        if(!rows.containsValue(focus))focus=null;
    }
    void chat(String raw,long now){
        if(connection==null)return;
        String line=BzTracker.plain(raw);
        try{
            Matcher m=SET.matcher(line);
            if(m.matches()){
                int n=count(m.group(2));double p=BzTracker.receiptCoins(m.group(4))/n;
                if(n>0&&p>0&&Double.isFinite(p)&&rows.size()<30){
                    Order o=new Order(m.group(1).regionMatches(true,0,"B",0,1),m.group(3),Math.round(p*10)/10d,n,0);
                    rows.put(o.key(),new Watch(o,now));
                }
            }else if(line.regionMatches(true,0,"[Bazaar] Claimed ",0,17)){
                var e=BzTracker.parse(line,now);
                if(e==null||e.units<=0||e.units!=Math.rint(e.units))return;
                var same=rows.values().stream().filter(w->w.o.buy==e.buy&&ItemNames.key(w.o.name).equals(ItemNames.key(e.item))).toList();
                if(same.size()!=1)return;
                var w=same.getFirst();
                if(e.buy&&Math.abs(w.o.price*e.units-e.coins)>.51)return;
                w.claimed+=(int)e.units;
                if(w.claimed>=w.o.total)rows.remove(w.o.key());
                else{
                    w.o=new Order(e.buy,w.o.name,w.o.price,w.o.total,Math.max(w.o.done,w.claimed));
                    w.seen=w.progress=now;w.reset();
                }
                if(focus==w)focus=null;
            }else if((m=END.matcher(line)).matches()){
                String name=ItemNames.key(m.group(3));boolean buy=m.group(1).regionMatches(true,0,"B",0,1);
                rows.values().removeIf(w->buy==w.o.buy&&ItemNames.key(w.o.name).equals(name));
            }else if(line.startsWith("[Bazaar]")&&line.toLowerCase(Locale.ROOT).matches(".*(cancel|was filled|fully filled).*")){
                String text=ItemNames.key(line);
                rows.values().removeIf(w->text.contains(ItemNames.key(w.o.name)));
            }
        }catch(NumberFormatException ignored){}
    }
    void accept(JsonArray data,long now){
        Map<String,JsonObject> map=new HashMap<>();
        for(var el:data)try{
            var r=el.getAsJsonObject();String name=ItemNames.key(r.get("name").getAsString());
            if(map.containsKey(name))map.put(name,null);else map.put(name,r);
        }catch(Exception ignored){}
        for(var w:rows.values())w.quote(map.get(ItemNames.key(w.o.name)),now,gap);
    }
    boolean behind(Watch w,long now){return w.streak>=checks&&w.fresh(now);}
    boolean due(Watch w,long now){return now>=w.snooze&&(behind(w,now)||now-w.progress>=minutes*60000L);}
    void select(long now){
        rows.values().removeIf(w->now-w.seen>Math.max(3600000L,minutes*120000L));
        if(focus!=null&&rows.containsValue(focus)&&due(focus,now)&&now<until)return;
        focus=rows.values().stream().filter(w->due(w,now)&&now-w.alerted>=cooldown*60000L)
            .max(Comparator.comparingDouble(w->w.o.price*w.o.left())).orElse(null);
        if(focus!=null){focus.alerted=now;until=now+30000;}
    }
    void tick(Object source,AlertsCore core,long now){
        if(!enabled||source==null){if(connection!=null)clear();return;}
        if(connection!=source){clear();connection=source;}
        if(fetch!=null&&fetch.isDone()){
            try{accept(fetch.join(),now);}
            catch(Exception ex){
                for(var w:rows.values())w.reset();
                next=now+Math.max(60000L,ex.getCause() instanceof AlertsCore.RateLimited e?e.delayMillis:0);
            }
            fetch=null;
        }
        select(now);
        if(!rows.isEmpty()&&fetch==null&&now>=next){
            next=now+30000;
            fetch=CompletableFuture.supplyAsync(()->{
                try{return JsonParser.parseString(core.get("/api/bazaar?min_volume=0",12)).getAsJsonObject().getAsJsonArray("entries");}
                catch(Exception ex){throw new java.util.concurrent.CompletionException(ex);}
            });
        }
    }
    String reason(Watch w,long now){
        return behind(w,now)?(w.o.buy?"Outbid":"Undercut")+" · "+w.streak+" checks":
            "No progress seen · "+(now-w.progress)/60000+"m";
    }
    void details(Watch w,long now,BzTracker tracker,Consumer<String> out){
        Order o=w.o;
        out.accept((o.buy?"BUY ":"SELL ")+o.name+" · last seen "+o.left()+"/"+o.total+" left at "+CoachMarkets.price(o.price)+" each · "+(now-w.seen)/1000+"s ago");
        if(!w.fresh(now)){out.accept("No fresh quote. Check Your Bazaar Orders for fills.");return;}
        out.accept("Bid "+CoachMarkets.price(w.bid)+" / ask "+CoachMarkets.price(w.ask)+" · "+Math.max(0,(now-w.stamp)/1000)+"s ago");
        if(!behind(w,now)||!w.safe||w.ask-w.bid<=.2){out.accept("Check fills first. No reliable reason to reprice.");return;}
        double cost=o.buy?w.bid+.1:tracker.trackedUnitCost(o.name,o.left());
        if(!Double.isFinite(cost)){out.accept("Unknown cost. Verify before repricing.");return;}
        double net=((w.ask-.1)*(1-w.tax)-cost)*o.left();
        out.accept("Est. after tax "+coins(net)+" if filled · verify costs and fees.");
        out.accept(net<floor||net<=0?"Hold. Below profit target.":o.buy?"Review "+CoachMarkets.price(cost)+" each. Check remaining amount first.":"Review Best Offer -0.1 and verify the total.");
    }
    void command(String args,BzTracker tracker,Consumer<String> out){
        long now=System.currentTimeMillis();
        var a=args.toLowerCase(Locale.ROOT).split(" +");
        String cmd=a.length>1?a[1]:"details";
        switch(cmd){
            case "off","on"->{enabled=cmd.equals("on");clear();out.accept("Order reminders "+cmd+". "+savePreferences());}
            case "clear"->{clear();out.accept("Local reminders cleared. No orders changed.");}
            case "snooze","dismiss"->{
                if(focus==null){out.accept("No active reminder.");return;}
                focus.snooze=cmd.equals("dismiss")?Long.MAX_VALUE:now+300000;
                focus=null;out.accept(cmd.equals("dismiss")?"Dismissed until progress changes.":"Snoozed for 5 minutes.");
            }
            case "set"->{
                try{
                    if(a.length!=7)throw new IllegalArgumentException();
                    int m=Integer.parseInt(a[2]),c=Integer.parseInt(a[3]),d=Integer.parseInt(a[6]);
                    double g=Double.parseDouble(a[4]),p=Double.parseDouble(a[5]);
                    if(!valid(m,c,g,p,d))throw new IllegalArgumentException();
                    minutes=m;checks=c;gap=g;floor=p;cooldown=d;focus=null;
                    rows.values().forEach(w->w.reset());out.accept("Reminders updated. "+savePreferences());
                }catch(Exception e){out.accept("/rm orders set 10 3 0.5 100000 5  (minutes, checks, gap %, min profit, cooldown minutes)");}
            }
            default->{
                if(focus!=null)details(focus,now,tracker,out);
                else if(rows.isEmpty())out.accept("Enable coach and tracking, then open Your Bazaar Orders. Co-op menus excluded.");
                else rows.values().stream().limit(5).forEach(w->details(w,now,tracker,out));
                out.accept("/rm orders snooze | dismiss | set | clear | off | on");
            }
        }
    }
}
