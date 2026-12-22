package com.reclaimedmarket.alerts;

import com.google.gson.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static com.reclaimedmarket.alerts.AlertsCore.shortNum;

/** Local daily goal and evidence-weighted planner. Only reads public quotes. */
final class ProfitCoach {
    static final int OFFER=2, INSTANT=32, BIN=64;
    static final String OFFER_NAME="Craft → Bazaar", INSTANT_NAME="Craft → Insta-Sell", BIN_NAME="Craft → AH BIN";
    static final String[] METHODS={"Bazaar","Craft","Auction","Forge","Kat"};
    static final String[] RISKS={"Careful","Balanced","Flexible"};
    static final long HOUR=3600000L;
    static final class Stats {
        int count,wins;
        double net;
        void add(double p){count++;if(p>0)wins++;net+=p;}
        // Shrink toward neutral for small samples. Wins alone must not reward a losing strategy.
        double factor(){
            if(count<3)return 1;
            double signal=(2.0*wins-count)/(count+10.0);
            if(net<=0)signal=Math.min(signal,-count/(count+10.0));
            return 1+.30*signal;
        }
    }
    static final class Book {
        final long day,tomorrow,from;
        final Stats[] stats={new Stats(),new Stats(),new Stats()};
        final Map<String,Stats> byItem=new HashMap<>();
        final Set<String> open=new HashSet<>();
        double earned,invested;
        boolean unknown;
        Book(long day){
            this.day=day;
            var start=Instant.ofEpochMilli(day).atZone(ZoneId.systemDefault());
            tomorrow=start.plusDays(1).toInstant().toEpochMilli();
            from=start.minusDays(29).toInstant().toEpochMilli();
        }
        void record(int m,long ts,String name,double p){
            if(!Double.isFinite(p))return;
            if(ts>=day&&ts<tomorrow)earned+=p;
            if(ts<from||ts>=tomorrow)return;
            stats[m].add(p);
            byItem.computeIfAbsent(m+":"+ItemNames.key(name),k->new Stats()).add(p);
        }
        double weight(int m,String name){
            if(m>2)return 1;
            var each=byItem.get(m+":"+ItemNames.key(name));
            return stats[m].factor()*(each==null?1:each.factor());
        }
    }
    static final class Goal {
        boolean enabled,learn=true;
        int risk=0,mask=OFFER,routeVersion;
        double target=200e6,capital=0,hours=6;
        long day,elapsed,cashSince,paceStart;
        double paceBase,cashBase;
        Map<String,Double> held=new HashMap<>();
    }
    record Pick(int method,String id,String name,String route,int count,double cost,double gain,
                int confidence,long expiry,long duration,String action,List<String> steps){
        int routeBit(){
            if(method!=1)return 1<<method;
            return switch(route){
                case OFFER_NAME -> OFFER;
                case INSTANT_NAME -> INSTANT;
                case BIN_NAME -> BIN;
                default -> 0;
            };
        }
        String key(){return routeBit()+":"+ItemNames.key(name);}
        boolean fits(ProfitCoach c,long now){
            if((c.goal.mask&routeBit())==0||expiry<=now||duration>=c.left(now)||cost>c.cap()
                ||c.goal.held.containsKey(ItemNames.key(name))||c.book.open.contains(ItemNames.key(name))
                ||c.skipped.getOrDefault(key(),0L)>now)return false;
            int risk=c.goal.risk;
            if(confidence<Math.max(c.core.minConf,new int[]{85,75,65}[risk])
                    ||gain/cost>new double[]{.2,.35,.5}[risk])return false;
            boolean ah=method==2||method==4||route.equals(BIN_NAME);
            if(gain<(ah?c.core.minAhProfit:c.core.minProfit))return false;
            if(c.core.localBlocks.isBlank())return true;
            for(String b:c.core.localBlocks.split("\\|"))
                if(AlertsCore.blockHits(b,ah?"auction":"bazaar",ItemNames.key(name),cost,id.toLowerCase(Locale.ROOT),AuctionBlockFields.Build.parse("")))return false;
            return true;
        }
    }
    final Path file;
    final BzTracker tracker;
    final AlertsCore core;
    final AlertsCore.Output out;
    final Goal goal;
    Book book;
    Pick next;
    List<Pick> pool=List.of();
    final Map<String,Long> skipped=new HashMap<>();
    String status="Waiting for markets",notice="";
    long lastTick,refresh,check,saveAt,lastMessage,retryAt;
    boolean online,tracking=true;
    volatile boolean busy;
    volatile Batch batch;
    String lastKey="";
    record Batch(List<Pick> rows,int failures,long retry){}
    ProfitCoach(Path file,BzTracker tracker,AlertsCore core,AlertsCore.Output out){
        this.file=file;this.tracker=tracker;this.core=core;this.out=out;
        Goal g=null;
        try{g=new Gson().fromJson(Files.readString(file),Goal.class);}catch(Exception ignored){}
        if(g!=null&&g.routeVersion==0&&g.mask>0&&g.mask<=31&&(g.mask&OFFER)!=0)g.mask|=INSTANT|BIN;
        goal=g!=null&&valid(g.target,g.capital,g.hours,g.risk,g.mask)&&g.held!=null?g:new Goal();
        goal.routeVersion=1;
        long now=System.currentTimeMillis();
        resetDay(now);book=tracker.coachBook(goal.day,goal.cashSince);
    }
    static boolean valid(double target,double cap,double hrs,int risk,int mask){
        return target>=1&&target<=1e12&&cap>=1&&cap<=1e12&&hrs>=.25&&hrs<=24&&risk>=0&&risk<=2&&mask>=1&&mask<=127;
    }
    void resetDay(long now){
        long day=Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        if(goal.day!=day){
            goal.day=day;goal.elapsed=0;goal.paceStart=0;goal.paceBase=0;goal.cashBase=0;skipped.clear();lastKey="";check=0;next=null;
            if(goal.enabled)save();
        }
    }
    void save(){
        try{
            Path tmp=file.resolveSibling(file.getFileName()+".tmp");
            Files.writeString(tmp,new Gson().toJson(goal));
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);
        }catch(Exception e){notice="Could not save local settings.";}
    }
    void syncHistory(){
        resetDay(System.currentTimeMillis());
        book=tracker.coachBook(goal.day,goal.cashSince);
    }
    void start(double target,double cap,double hours,int risk,int mask,boolean learn){
        if(!valid(target,cap,hours,risk,mask))throw new IllegalArgumentException();
        if(goal.cashSince==0||goal.capital!=cap)setCash(cap);
        if(!goal.enabled)resetPace();
        goal.target=target;goal.capital=cap;goal.hours=hours;goal.risk=risk;goal.mask=mask;goal.learn=learn;
        goal.enabled=true;check=0;refresh=0;notice="";next=null;pool=List.of();save();
    }
    void resetPace(){goal.paceStart=goal.elapsed;goal.paceBase=book.earned;}
    void setCash(double amount){
        if(!valid(goal.target,amount,goal.hours,goal.risk,goal.mask))throw new IllegalArgumentException();
        syncHistory();
        if(goal.cashSince==0)resetPace();
        goal.cashSince=System.currentTimeMillis();
        goal.capital=amount;goal.cashBase=book.earned;
        syncHistory();check=0;next=null;notice="";save();
    }
    void stop(){goal.enabled=false;next=null;pool=List.of();lastTick=0;save();}
    double remaining(){return Math.max(0,goal.target-book.earned);}
    long left(long now){
        long tomorrow=book.tomorrow;
        return Math.max(0,Math.min((long)(goal.hours*HOUR)-goal.elapsed,tomorrow-now));
    }
    double reserve(){return goal.capital*new double[]{.30,.20,.10}[goal.risk];}
    double held(){return goal.held.values().stream().mapToDouble(x->x).sum();}
    double available(){return goal.cashSince==0?0:Math.max(0,goal.capital+Math.min(0,book.earned-goal.cashBase)-reserve()-book.invested-held());}
    double cap(){return Math.min(available(),Math.min(core.purse>0?core.purse:goal.capital,goal.capital*new double[]{.10,.20,.30}[goal.risk]));}
    boolean readyPace(){return goal.elapsed-goal.paceStart>=300000;}
    double pace(){return readyPace()?(book.earned-goal.paceBase)*HOUR/(goal.elapsed-goal.paceStart):0;}
    String timeLeft(long now){
        long m=(left(now)+59999)/60000;
        return (m>=60?m/60+"h ":"")+m%60+"m";
    }
    String advice(long now){
        if(!online)return "Join Hypixel to see live trades.";
        if(!tracking)return "Enable Tracker and Selling > Purchases.";
        if(remaining()==0)return "Daily goal reached!";
        if(left(now)==0)return "Time is up. Edit hours to keep going.";
        if(goal.cashSince==0)return "Set your available coins to start.";
        if(available()<=0)return "Check your budget and reserved coins.";
        if(busy)return "Checking prices...";
        if(pool.isEmpty()&&status.contains("unavailable"))return "Market data unavailable. Retrying...";
        if(goal.mask==OFFER){
            if(!pool.isEmpty()&&pool.stream().allMatch(p->p.gain<core.minProfit))
                return "No craft meets your "+shortNum(core.minProfit)+" profit filter.";
            return "Waiting for a suitable Bazaar craft.";
        }
        return "No trade fits your filters yet.";
    }
    String required(long now){return left(now)==0?"—":shortNum(remaining()*HOUR/left(now))+"/h";}
    String state(long now){
        if(remaining()==0)return "Goal reached";
        if(left(now)==0)return "Time up";
        if(!readyPace())return "Measuring";
        return pace()>=remaining()*HOUR/left(now)?"On pace":"Behind pace";
    }
    void skip(boolean hold){
        if(next==null||next.expiry<=System.currentTimeMillis())return;
        if(hold&&goal.held.size()>=6){notice="Release a reservation first.";return;}
        if(hold){goal.held.put(ItemNames.key(next.name),next.cost);save();}
        else skipped.put(next.key(),System.currentTimeMillis()+900000);
        next=null;check=0;lastMessage=0;
    }
    double rank(Pick p){
        double weight=goal.learn?book.weight(p.method,p.name):1;
        double urgency=readyPace()&&pace()<remaining()*HOUR/Math.max(1,left(System.currentTimeMillis()))?2:1;
        return Math.min(p.gain,remaining())*Math.sqrt(p.gain/p.cost)*p.confidence*weight/(1+urgency*p.duration/(double)HOUR);
    }
    void tick(boolean connected,long now){
        online=connected;
        if(!goal.enabled||!online||!tracking){
            if(lastTick!=0){save();lastTick=0;next=null;pool=List.of();refresh=0;check=0;}
            return;
        }
        resetDay(now);
        if(goal.cashSince==0){lastTick=0;return;}
        if(lastTick!=0)goal.elapsed+=Math.clamp(now-lastTick,0L,2000L);
        lastTick=now;
        if(now>=saveAt){saveAt=now+30000;save();}
        if(now<check)return;
        check=now+1000;
        book=tracker.coachBook(goal.day,goal.cashSince);
        skipped.values().removeIf(t->t<=now);
        Batch result=batch;
        if(result!=null){
            batch=null;pool=result.rows;
            status=result.failures==0?"Markets checked":result.failures+" feed(s) unavailable";
            retryAt=Math.max(retryAt,now+result.retry);
        }
        if(left(now)==0||remaining()==0||available()<=0){next=null;return;}
        if(!busy&&now>=Math.max(refresh,retryAt)){
            refresh=now+90000;busy=true;
            int mask=goal.mask;
            Thread worker=new Thread(()->{
                try{batch=CoachMarkets.load(core,mask);}
                catch(Exception e){batch=new Batch(List.of(),1,90000);}
                finally{busy=false;}
            },"rf-coach-quotes");
            worker.setDaemon(true);worker.start();
        }
        next=pool.stream().filter(p->p.fits(this,now)).max(Comparator.comparingDouble(this::rank)).orElse(null);
        if(next!=null&&core.chat&&core.alertsOn&&!next.key().equals(lastKey)&&now-lastMessage>=90000){
            out.say("Coach · "+next.route+" · "+next.count+"× "+next.name+" · cost "+shortNum(next.cost)
                +" · est. +"+shortNum(next.gain)+" · /rm goal");
            lastKey=next.key();lastMessage=now;
        }
    }
    void export(){
        StringBuilder s=new StringBuilder("method,matched_sales,positive_sales,net_coins,ranking_factor\n");
        for(int i=0;i<3;i++){
            Stats a=book.stats[i];
            s.append(String.format(Locale.ROOT,"%s,%d,%d,%.2f,%.3f%n",METHODS[i],a.count,a.wins,a.net,goal.learn?a.factor():1));
        }
        try{Files.writeString(file.resolveSibling("rf-coach.csv"),s);notice="Saved config/rf-coach.csv locally.";}
        catch(Exception e){notice="Report could not be saved.";}
    }
}
