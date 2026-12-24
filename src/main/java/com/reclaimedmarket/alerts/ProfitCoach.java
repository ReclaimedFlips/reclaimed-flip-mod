package com.reclaimedmarket.alerts;

import com.google.gson.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import static com.reclaimedmarket.alerts.AlertsCore.shortNum;

/** Local daily goal and evidence-weighted planner. Only reads public quotes. */
final class ProfitCoach {
    static final double FLOOR=250_000;
    static double tradeLimit(double budget,int risk,double purse){
        return Math.min(purse>0?purse:budget,budget*new double[]{.10,.20,.30}[risk]);
    }
    static double minimum(double limit,double personal,boolean fixed){
        return Math.max(personal,fixed?FLOOR:Math.min(FLOOR,Math.max(1,Math.floor(limit*.05))));
    }
    double limit(){return tradeLimit(goal.capital,goal.risk,core.purse);}
    double bzFloor(){return minimum(limit(),core.minProfit,goal.fixedFloor);}
    record Scenario(double limit,double floor,double round,int trades,boolean live){
        double target(double hours,int rounds){
            if(round<=0||hours<.25||hours>24)return 0;
            return Math.min(1e12,Math.max(floor,Math.floor(round*hours*rounds)));
        }
    }
    Scenario scenario(double budget,int risk,int mask,boolean fixed,long now){
        double limit=tradeLimit(budget,risk,core.purse);
        double floor=minimum(limit,core.minProfit,fixed);
        double sum=0;int count=0;
        if(budget==goal.capital&&risk==goal.risk&&mask==goal.mask&&fixed==goal.fixedFloor){
            for(var p:flips())if(p.method==1&&p.routeBit()!=BIN&&p.fits(this,now)){
                sum+=p.gain;count++;
            }
        }
        if(count>0)return new Scenario(limit,floor,sum,count,true);
        int slots=new int[]{5,4,3}[risk];double usable=limit*slots;
        // A transparent example for a new plan before live quotes are available.
        double example=usable*.05;
        if((mask&(OFFER|INSTANT))==0||limit*.05+1e-6<floor)example=0;
        return new Scenario(limit,floor,example,slots,false);
    }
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
        boolean enabled,learn=true,guided,customPlan,fixedFloor;
        int risk=0,mask=OFFER,routeVersion;
        double target=200e6,capital=0,hours=6;
        long day,elapsed,cashSince,paceStart;
        double paceBase,cashBase;
        Map<String,Double> held=new HashMap<>();
        String katKey,katLabel;
    }
    record Access(String key,String label,String note){}
    static final Access BAZAAR=new Access("bz","Bazaar","I can trade on the Bazaar");
    static final Access AUCTION=new Access("ah","Auction House","I can buy and list items");
    final Set<String> confirmed=new HashSet<>();
    final Map<String,Integer> slayerLevels=new TreeMap<>();
    void recordSlayer(Maddox.Progress progress,Set<String> rewards){
        boolean changed=false;
        if(progress!=null)changed=!Objects.equals(slayerLevels.put(progress.boss(),progress.level()),progress.level());
        for(String key:rewards)if(SkillAccess.slayer(key)&&confirmed.add(key))changed=true;
        if(changed){check=0;next=null;hint=null;profiles.store(this);}
    }
    int taming=-1;
    void taming(int n){
        if(n<0||n>60||taming==n)return;
        taming=n;check=0;next=null;hint=null;profiles.store(this);
    }
    final CollectionProfiles profiles;
    final Map<String,Integer> levels=new HashMap<>();
    void setLevel(String name,int level){setLevels(Map.of(name,level));}
    void setLevels(Map<String,Integer> scanned){
        boolean changed=false;
        for(var e:scanned.entrySet()){
            var g=CollectionBook.groups.get(e.getKey());
            int n=e.getValue();
            if(g==null||n<0||n>g.max())continue;
            if(!Objects.equals(levels.put(e.getKey(),n),n))changed=true;
        }
        if(!changed)return;
        profiles.store(this);
        next=null;hint=null;check=0;lastKey="";
    }
    void clearAccess(){
        listed.clear();
        guide.batches.clear();
        levels.clear();slayerLevels.clear();taming=-1;
        confirmed.clear();next=null;hint=null;check=0;lastKey="";
    }
    void toggle(Access a){
        if(!confirmed.remove(a.key))confirmed.add(a.key);
        profiles.store(this);
        next=null;hint=null;check=0;lastKey="";
    }
    List<Access> accessList(long now){
        var items=new LinkedHashMap<String,Access>();
        if((goal.mask&~4)!=0)items.put(BAZAAR.key,BAZAAR);
        if((goal.mask&(4|16|BIN))!=0)items.put(AUCTION.key,AUCTION);
        if((goal.mask&(OFFER|BIN|INSTANT|8))!=0)items.put("levels",CollectionBook.LEVELS);
        pool.stream().filter(p->p.baseBlock(this,now)==null)
            .sorted(Comparator.comparingDouble(this::rank).reversed())
            .forEach(p->{for(var a:p.requirements){
                if(a==CollectionBook.FREE||a.key.startsWith("tier/"))continue;
                if(a.key.startsWith("craft/"))items.put("other",CollectionBook.OTHER);
                else items.putIfAbsent(a.key,a);
            }});
        return List.copyOf(items.values());
    }
    record Pick(int method,String id,String name,String route,int count,double cost,double gain,
                int confidence,long expiry,long duration,String action,List<String> steps,List<Access> requirements){
        Pick(int method,String id,String name,String route,int count,double cost,double gain,
             int confidence,long expiry,long duration,String action,List<String> steps){
            this(method,id,name,route,count,cost,gain,confidence,expiry,duration,action,steps,List.of());
        }
        boolean allowed(ProfitCoach c){
            if(method!=2&&!c.confirmed.contains(BAZAAR.key))return false;
            if((method==2||kat()||routeBit()==BIN)&&!c.confirmed.contains(AUCTION.key))return false;
            if((method==1||method==3||kat())&&requirements.isEmpty())return false;
            for(var a:requirements)if(!CollectionBook.available(a,c))return false;
            return true;
        }
        int routeBit(){
            if(method!=1)return 1<<method;
            return switch(route){
                case OFFER_NAME -> OFFER;
                case INSTANT_NAME -> INSTANT;
                case BIN_NAME -> BIN;
                default -> 0;
            };
        }
        boolean kat(){return method==4;}
        String key(){return routeBit()+":"+ItemNames.key(name)+(kat()?":"+route:"");}
        boolean fits(ProfitCoach c,long now){return blocker(c,now)==null;}
        Block blocker(ProfitCoach c,long now){
            Block b=baseBlock(c,now);
            return b==null&&!allowed(c)?Block.LOCKED:b;
        }
        Block baseBlock(ProfitCoach c,long now){
            if((c.goal.mask&routeBit())==0||expiry<=now)return Block.OLD;
            if(kat()&&c.katActive())return Block.KAT;
            if(duration>=c.left(now))return Block.TIME;
            if(cost>c.cap())return Block.COST;
            String item=ItemNames.key(name);
            if(c.listed.containsKey(item))return Block.OPEN;
            if(c.goal.held.containsKey(item))return Block.HELD;
            if(c.book.open.contains(item))return Block.OPEN;
            if(c.skipped.getOrDefault(key(),0L)>now)return Block.SKIP;
            int risk=c.goal.risk;
            if(confidence<Math.max(c.core.minConf,new int[]{85,75,65}[risk])
                    ||gain/cost>new double[]{.2,.35,.5}[risk])return Block.RISK;
            boolean ah=method==2||method==4||route.equals(BIN_NAME);
            if(gain+1e-6<(ah?Math.max(FLOOR,c.core.minAhProfit):method==3?Math.max(FLOOR,c.core.minProfit):c.bzFloor()))return ah?Block.AH:Block.BZ;
            if(!c.core.localBlocks.isBlank())for(String b:c.core.localBlocks.split("\\|"))
                if(AlertsCore.blockHits(b,ah?"auction":"bazaar",item,cost,id.toLowerCase(Locale.ROOT),AuctionBlockFields.Build.parse("")))return Block.BLOCKED;
            return null;
        }
    }
    enum Block { OLD,LOCKED,KAT,TIME,COST,HELD,OPEN,SKIP,RISK,BZ,AH,BLOCKED }
    record Hint(String title,String action){}
    Hint hint;
    Pick choose(long now){
        var counts=new EnumMap<Block,Integer>(Block.class);
        record Ranked(Pick pick,double score){}
        var eligible=new ArrayList<Ranked>();
        double topBz=0,topAh=0;
        double cheapest=Double.POSITIVE_INFINITY;
        for(Pick p:pool){
            Block b=p.blocker(this,now);
            if(b==null){
                if(p.cost>0&&p.gain>0&&Double.isFinite(p.cost)&&Double.isFinite(p.gain))
                    eligible.add(new Ranked(p,rank(p)));
            }else if(b!=Block.OLD){
                counts.merge(b,1,Integer::sum);
                if(b==Block.BZ)topBz=Math.max(topBz,p.gain);
                if(b==Block.AH)topAh=Math.max(topAh,p.gain);
                if(b==Block.COST)cheapest=Math.min(cheapest,p.cost);
            }
        }
        eligible.sort(Comparator.comparingInt((Ranked r)->r.pick.method==1&&r.pick.routeBit()!=BIN?0:1)
            .thenComparing(Comparator.comparingDouble(Ranked::score).reversed()));
        var plan=new ArrayList<Pick>();
        var names=new HashSet<String>();
        var ids=new HashSet<String>();
        double budget=available();
        boolean kat=false;
        for(var row:eligible){
            Pick p=row.pick();
            String name=ItemNames.key(p.name);
            if(p.cost>budget||names.contains(name)||ids.contains(p.id)||kat&&p.kat())continue;
            names.add(name);ids.add(p.id);
            plan.add(p);budget-=p.cost;kat|=p.kat();
            if(plan.size()==5)break;
        }
        ideas=List.copyOf(plan);
        Pick best=plan.isEmpty()?null:plan.getFirst();
        hint=null;
        if(best==null&&counts.containsKey(Block.LOCKED)){
            hint=new Hint("Check your unlocks first.","Open Unlocks to review access.");
            for(Pick p:pool)if(p.blocker(this,now)==Block.LOCKED){
                if(p.method!=2&&!confirmed.contains("bz"))hint=new Hint("Bazaar access needed.","Unlocks > Bazaar");
                else if((p.method==2||p.kat()||p.routeBit()==BIN)&&!confirmed.contains("ah"))hint=new Hint("Auction House access needed.","Unlocks > Auction House");
                else for(var a:p.requirements)if(!CollectionBook.available(a,this)){
                    if(a.key.startsWith("tier/"))hint=new Hint("Collection needed: "+a.note,"Open "+CollectionBook.groups.get(a.label).category()+" Collection in SkyBlock.");
                    else if(SkillAccess.slayer(a.key))hint=new Hint("Slayer recipe not confirmed.","Unlocks > Slayer recipes");
                    else if(a.key.startsWith("kat/"))hint=new Hint("Check Kat requirements.","Open Your Skills, then Unlocks > Kat.");
                    else if(a.key.startsWith("craft/"))hint=new Hint("Some recipes have unknown requirements.","Unlocks > Manual checks (optional).");
                    break;
                }
                break;
            }
        }else if(best==null&&!counts.isEmpty()){
            Block main=Collections.max(counts.keySet(),Comparator.comparingInt(counts::get));
            String n=counts.get(main)+" skipped";
            hint=switch(main){
                case KAT -> katHint();
                case COST -> new Hint(n+" above "+shortNum(cap())+" per trade.","Lowest over limit: "+shortNum(cheapest)+". Check Budget.");
                case TIME -> new Hint(n+" · too little time left.","Edit goal to change your play time.");
                case HELD -> new Hint(n+" · coins already reserved.","Budget > Release after purchase or cancel.");
                case OPEN -> new Hint(n+" · already listed or in stock.","Review Orders or /rm portfolio.");
                case SKIP -> new Hint(n+" · hidden for 15 minutes.","Skipped items return automatically.");
                case RISK -> new Hint(n+" · outside your safety limits.","Wait for a more reliable price.");
                case BZ -> new Hint("Best filtered: "+shortNum(topBz)+" / "+shortNum(bzFloor())+" minimum.","Review Min profit in /rm > Bazaar.");
                case AH -> new Hint("Best filtered: "+shortNum(topAh)+" / "+shortNum(Math.max(FLOOR,core.minAhProfit))+" minimum.","Review Min profit in /rm > Auctions.");
                case BLOCKED -> new Hint(n+" · on your block list.","Review your blocked items in /rm.");
                default -> null;
            };
        }
        return best;
    }
    final Path file;
    final OrderWatch orders=new OrderWatch();
    final SellGuide guide=new SellGuide();
    void toggleGuide(){
        goal.guided=!goal.guided;guide.batches.clear();save();
    }
    final Map<String,Long> listed=new HashMap<>();
    void observeOffer(String line,long now){
        if(!goal.enabled)return;
        var m=OrderWatch.SET.matcher(line);
        if(m.matches()&&m.group(1).equalsIgnoreCase("Sell Offer")){
            String item=ItemNames.key(m.group(3));
            long units;
            try{units=Long.parseLong(m.group(2).replace(",",""));}catch(NumberFormatException ex){return;}
            if(units<=0)return;
            listed.merge(item,units,Long::sum);
            if(next!=null)next=choose(now);
            check=0;
        }else{
            var end=OrderWatch.END.matcher(line);
            if(end.matches()&&end.group(1).equalsIgnoreCase("Sell Offer")){
                listed.remove(ItemNames.key(end.group(3)));check=0;
            }else if(line.startsWith("[Bazaar] Claimed ")){
                var receipt=BzTracker.parse(line,now);
                if(receipt!=null&&!receipt.buy)listed.computeIfPresent(ItemNames.key(receipt.item),
                    (k,n)->n<=receipt.units?null:n-(long)receipt.units);
            }
        }
    }
    void guideChat(String line,long now){
        observeOffer(BzTracker.plain(line),now);
        if(!goal.guided||!goal.enabled||!tracking)return;
        String message=guide.chat(line,this,now);
        if(!message.isEmpty()&&out!=null&&out.ready())out.say("Coach · "+message);
    }
    final BzTracker tracker;
    final AlertsCore core;
    final AlertsCore.Output out;
    final Goal goal;
    Book book;
    Pick next;
    private List<Pick> ideas=List.of();
    List<Pick> flips(){return next==null?List.of():ideas;}
    boolean current(Pick p,long now){
        return goal.enabled&&remaining()>0&&p!=null&&flips().stream().anyMatch(row->row==p)
            &&p.cost<=available()&&p.fits(this,now);
    }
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
        orders.load(file.resolveSibling(file.getFileName()+".orders.json"));
        profiles=new CollectionProfiles(file.toAbsolutePath().getParent());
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
        goal.enabled=true;check=0;refresh=0;notice="";next=null;hint=null;pool=List.of();save();
    }
    void resetPace(){goal.paceStart=goal.elapsed;goal.paceBase=book.earned;}
    void setCash(double amount){
        if(!valid(goal.target,amount,goal.hours,goal.risk,goal.mask))throw new IllegalArgumentException();
        syncHistory();
        if(goal.cashSince==0)resetPace();
        guide.batches.clear();goal.cashSince=System.currentTimeMillis();
        goal.capital=amount;goal.cashBase=book.earned;
        syncHistory();refresh=0;check=0;next=null;hint=null;notice="";save();
    }
    void stop(){guide.batches.clear();goal.enabled=false;next=null;hint=null;pool=List.of();lastTick=0;save();}
    double remaining(){return Math.max(0,goal.target-book.earned);}
    long left(long now){
        long tomorrow=book.tomorrow;
        return Math.max(0,Math.min((long)(goal.hours*HOUR)-goal.elapsed,tomorrow-now));
    }
    double reserve(){return goal.capital*new double[]{.30,.20,.10}[goal.risk];}
    double held(){return goal.held.values().stream().mapToDouble(x->x).sum();}
    double available(){return goal.cashSince==0?0:Math.max(0,goal.capital+Math.min(0,book.earned-goal.cashBase)-reserve()-book.invested-held());}
    double cap(){return Math.min(available(),limit());}
    boolean readyPace(){return goal.elapsed-goal.paceStart>=300000;}
    double pace(){return readyPace()?(book.earned-goal.paceBase)*HOUR/(goal.elapsed-goal.paceStart):0;}
    String timeLeft(long now){
        long m=(left(now)+59999)/60000;
        return (m>=60?m/60+"h ":"")+m%60+"m";
    }
    Hint guidance(long now){
        if(!online)return new Hint("Join Hypixel to see trades.","Open /rm goal once you join SkyBlock.");
        if(!tracking)return new Hint("Open /rm > Profit to start tracking.","Tracker: On   ·   Selling: Purchases");
        if(remaining()==0)return new Hint("Daily goal reached!","Open Results to review your trades.");
        if(left(now)==0)return new Hint("Your planned time is up.","Edit goal to change your hours.");
        if(goal.cashSince==0)return new Hint("How many coins can you spend?","Set cash without pending orders.");
        if(katActive()&&goal.mask==16)return katHint();
        if(available()<=0)return new Hint("No spendable coins left.","Check Budget for purchases and holds.");
        if(busy||batch!=null)return new Hint("Checking market prices...","Suggestions appear automatically.");
        if(hint!=null)return hint;
        long seconds=Math.max(0,(Math.max(refresh,retryAt)-now+999)/1000);
        return new Hint(status.contains("unavailable")?"Some price data is unavailable.":"No fresh matches for this plan.",
            seconds>0?"Checking again in "+seconds+"s. No action needed.":"Checking prices shortly.");
    }
    String advice(long now){return guidance(now).title();}
    String required(long now){return left(now)==0?"—":shortNum(remaining()*HOUR/left(now))+"/h";}
    String state(long now){
        if(remaining()==0)return "Goal reached";
        if(left(now)==0)return "Time up";
        if(!readyPace())return "Measuring";
        return pace()>=remaining()*HOUR/left(now)?"On pace":"Behind pace";
    }
    boolean katActive(){return goal.katKey!=null&&goal.held.containsKey(goal.katKey);}
    Hint katHint(){return new Hint("Kat busy · "+goal.katLabel,"Finished or cancelled? Budget > End Kat.");}
    void release(String key){
        guide.batches.remove(key);goal.held.remove(key);
        if(key.equals(goal.katKey)){goal.katKey=null;goal.katLabel=null;}
        notice="";hint=null;lastKey="";check=0;save();
    }
    void skip(boolean hold){act(next,hold);}
    void act(Pick pick,boolean hold){
        long now=System.currentTimeMillis();
        if(!current(pick,now)){notice="Plan changed. Review the latest flips.";return;}
        notice="";
        if(hold&&goal.held.size()>=6){notice="Release a reservation first.";return;}
        if(hold){
            String key=ItemNames.key(pick.name);
            if(pick.kat()){
                if(katActive()||goal.held.containsKey(key))return;
                goal.katKey=key;
                goal.katLabel=pick.name+" · "+pick.route.substring("Kat · ".length());
            }
            if(goal.guided)guide.reserve(pick);
            goal.held.put(key,pick.cost);notice="";save();
        }
        else skipped.put(pick.key(),System.currentTimeMillis()+900000);
        next=choose(now);check=0;lastMessage=0;
    }
    double rank(Pick p){
        double weight=goal.learn?book.weight(p.method,p.name):1;
        double urgency=readyPace()&&pace()<remaining()*HOUR/Math.max(1,left(System.currentTimeMillis()))?2:1;
        return Math.min(p.gain,remaining())*Math.sqrt(p.gain/p.cost)*p.confidence*weight/(1+urgency*p.duration/(double)HOUR);
    }
    void tick(boolean connected,long now){
        online=connected;
        if(!goal.enabled||!online||!tracking){
            listed.clear();
            guide.batches.clear();
            if(lastTick!=0){save();lastTick=0;next=null;hint=null;pool=List.of();refresh=0;check=0;}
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
            double batchLimit=limit(),floor=bzFloor();
            Thread worker=new Thread(()->{
                try{batch=CoachMarkets.load(core,mask,batchLimit,floor);}
                catch(Exception e){batch=new Batch(List.of(),1,90000);}
                finally{busy=false;}
            },"rf-coach-quotes");
            worker.setDaemon(true);worker.start();
        }
        next=choose(now);
        if(next!=null&&core.chat&&core.alertsOn&&!next.key().equals(lastKey)&&now-lastMessage>=90000){
            out.say("Coach · "+flips().size()+" available · "+next.route+" · "+next.count+"× "+next.name+" · cost "+shortNum(next.cost)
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
