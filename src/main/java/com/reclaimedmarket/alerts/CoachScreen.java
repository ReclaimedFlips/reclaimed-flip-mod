package com.reclaimedmarket.alerts;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.*;
import static com.reclaimedmarket.alerts.AlertsCore.shortNum;
import static com.reclaimedmarket.alerts.ProfitCoach.*;

final class CoachScreen extends Screen {
    static final int GOLD=0xffffcf68,WHITE=0xfff1f8f8,MUTED=0xffa8c3c3,MINT=0xff64efd5;
    final ProfitCoach c;
    int x,y,w,mode,risk,mask,page;
    boolean learn,custom,fixedFloor;
    Scenario plan;
    int previousMask=OFFER,previousRisk;
    void loadMode(){
        mask=c.goal.mask;risk=c.goal.risk;learn=c.goal.learn;fixedFloor=c.goal.fixedFloor;
        custom=c.goal.customPlan||mask!=OFFER||risk!=0;
        previousMask=mask;previousRisk=risk;
    }
    void selectMode(boolean chooseCustom){
        if(custom&&!chooseCustom){
            previousMask=mask;previousRisk=risk;
            mask=OFFER;risk=0;
        }else if(!custom&&chooseCustom){
            mask=previousMask;risk=previousRisk;
        }
        custom=chooseCustom;error="";view(0);
    }
    String target,hours,capital,error="";
    Pick shown;
    String cash="";
    Scenario estimate(){
        try{
            double b=coins(capital),h=Double.parseDouble(hours);
            if(b>=1&&b<=1e12&&h>=.25&&h<=24)return c.scenario(b,risk,mask,fixedFloor,System.currentTimeMillis());
        }catch(IllegalArgumentException ignored){}
        return null;
    }
    void applyGoal(double value){target=amountText(value);error="";view(0);}
    List<Pick> displayed=List.of();
    List<Access> access=List.of();
    List<Pick> accessPool;
    String profileInput="";
    String detail="";
    int detailPage;
    String editing;
    boolean recipes(){return detail.equals("other")||detail.equals("slayer");}
    String category(){
        return switch(detail){
            case "slayer" -> "SLAYER RECIPES";
            case "other" -> "MANUAL CHECKS";
            case "levels" -> "COLLECTIONS";
            case "kat" -> "KAT";
            case "forge" -> "FORGE";
            default -> "UNLOCKS";
        };
    }
    void profile(){profileInput="";error="";view(10);}
    void market(Access a,int dx,int width){
        btn(a.label()+(c.confirmed.contains(a.key())?"  [On]":"  [Off]"),dx,64,width,()->{c.toggle(a);rebuildWidgets();});
    }
    void detail(String key){
        detail=key;accessPool=c.pool;
        var rows=new LinkedHashMap<String,Access>();
        long now=System.currentTimeMillis();
        c.pool.stream().filter(p->p.baseBlock(c,now)==null)
            .sorted(Comparator.comparingDouble(c::rank).reversed()).forEach(p->{
                for(var a:p.requirements()){
                    if(recipes()&&a.key().startsWith("craft/")&&SkillAccess.slayer(a.key())==key.equals("slayer"))
                        rows.putIfAbsent(a.key(),a);
                    if((key.equals("kat")||key.equals("forge"))&&a.key().startsWith(key+"/"))rows.putIfAbsent(a.key(),a);
                    if(key.equals("levels")&&a.key().startsWith("tier/")){

                        rows.putIfAbsent(a.note(),new Access("level",a.label(),"Needs "+a.note()+" for "+p.name()));
                    }
                }
            });
        if(recipes())for(String check:new TreeSet<>(c.confirmed)){
            if(CollectionBook.manualRecipe(check)&&SkillAccess.slayer(check)==key.equals("slayer"))
                rows.putIfAbsent(check,new Access(check,Maddox.label(check),"Confirmed by you"));
        }
        access=List.copyOf(rows.values());view(8);
    }
    void unlocks(){
        detail="";
        accessPool=c.pool;access=List.of();view(8);
    }
    OrderWatch.Watch selected;
    void moveOrder(int step){
        var list=new ArrayList<>(c.orders.rows.values());
        if(list.isEmpty())selected=null;
        else selected=list.get(Math.floorMod(list.indexOf(selected)+step,list.size()));
        rebuildWidgets();
    }
    @Override public void tick(){
        if(mode==3&&shown!=null&&c.listed.containsKey(ItemNames.key(shown.name()))){view(1);return;}
        if(mode==8&&!detail.isEmpty()&&access.isEmpty()&&accessPool!=c.pool)detail(detail);
        if(mode==1){
            var fresh=c.flips();
            if(displayed.size()!=fresh.size()){rebuildWidgets();return;}
            for(int i=0;i<fresh.size();i++)if(displayed.get(i)!=fresh.get(i)){rebuildWidgets();return;}
        }
    }
    CoachScreen(ProfitCoach coach){
        super(Component.literal("Profit Coach"));
        c=coach;c.syncHistory();mode=c.goal.enabled?1:0;loadMode();
        target=amountText(c.goal.target);hours=java.math.BigDecimal.valueOf(c.goal.hours).stripTrailingZeros().toPlainString();
        if(c.goal.cashSince==0){target="";hours="";}
        capital=c.goal.cashSince==0?"":amountText(c.goal.capital);
    }
    private void btn(String label,int dx,int dy,int width,Runnable run){
        addRenderableWidget(new Button(x+dx,y+dy,width,17,Component.literal(label),b->run.run(),n->n.get()){
            @Override protected void extractContents(GuiGraphicsExtractor g,int mx,int my,float dt){
                boolean primary=label.endsWith("[On]")||label.equals("Save to profile")||label.equals("Yes")||label.equals("Unlocks")||label.startsWith("+ ")||label.equals("Steps")||label.equals("Reserve")||label.equals("Track Kat")||label.equals("Set cash")||label.equals("Start plan")||label.equals("Update cash");
                int l=getX(),t=getY();
                g.fill(l,t,l+width,t+17,primary?0xff175247:0xff1a3344);
                if(isHoveredOrFocused())g.outline(l,t,width,17,MINT);
                var f=CoachScreen.this.font;
                g.text(f,label,l+(width-f.width(label))/2,t+5,primary?MINT:WHITE,false);
            }
        });
    }
    private void field(int offset,int width,String value,java.util.function.Consumer<String> change){
        var box=new EditBox(font,x+offset,y+49,width,17,Component.literal("Goal settings"));
        box.setMaxLength(24);box.setValue(value);box.setResponder(change);addRenderableWidget(box);
    }
    static String amountText(double value){
        var n=java.math.BigDecimal.valueOf(value).stripTrailingZeros();
        String raw=n.toPlainString();
        for(int scale:new int[]{9,6,3}){
            if(value<Math.pow(10,scale))continue;
            String shortForm=n.movePointLeft(scale).stripTrailingZeros().toPlainString()+" KMB".charAt(scale/3);
            if(shortForm.length()<=raw.length()&&coins(shortForm)==value)return shortForm;
        }
        return raw;
    }
    static double coins(String value){
        String v=value.strip().toLowerCase(Locale.ROOT).replace(",","");
        if(!v.matches("[0-9]+([.][0-9]+)?[kmb]?"))throw new IllegalArgumentException();
        double mult=v.endsWith("m")?1e6:v.endsWith("k")?1000:v.endsWith("b")?1e9:1;
        return new java.math.BigDecimal(mult==1?v:v.substring(0,v.length()-1)).multiply(java.math.BigDecimal.valueOf(mult)).doubleValue();
    }
    void view(int to){mode=to;page=0;rebuildWidgets();}
    @Override protected void init(){
        w=Math.min(354,width-20);x=(width-w)/2;y=Math.max(2,(height-222)/2);
        int third=w/3;
        btn("Close",w-54,4,50,this::onClose);
        if(mode==0){
            field(8,third-13,target,s->target=s);field(third+3,third-10,capital,s->capital=s);field(2*third,third-8,hours,s->hours=s);
            btn(custom?"Mode: Custom >":"Mode: Beginner >",w-113,70,107,()->view(12));
            btn("Plan goal",w-84,169,78,()->{
                plan=estimate();
                if(plan==null)error="Check budget and hours.";
                else {error="";view(13);}
            });
            String[] labels={"Sell offer","Insta-Sell","AH BIN","Bazaar","Auction","Forge","Kat"};
            int[] bits={OFFER,INSTANT,BIN,1,4,8,16};
            for(int i=0;i<bits.length;i++){
                int bit=bits[i],unit=(w-10)/(i<3?3:4);
                btn(((mask&bit)==0?"":"+ ")+labels[i],6+(i<3?i:i-3)*unit,i<3?90:123,unit-2,
                    ()->{mask^=bit;custom=true;error="";rebuildWidgets();});
            }
            btn("Risk · "+RISKS[risk],6,145,w/2-8,()->{risk=(risk+1)%3;custom=true;error="";rebuildWidgets();});
            btn("Learn · "+(learn?"On":"Off"),w/2+2,145,w/2-8,()->{learn=!learn;rebuildWidgets();});
            btn(c.goal.enabled?"Save plan":"Start plan",6,198,w/2-9,()->{
                double amount,free,time;
                try{amount=coins(target);if(amount<1||amount>1e12)throw new IllegalArgumentException();}
                catch(IllegalArgumentException ex){error="Enter a profit goal, like 500k or 1m.";return;}
                try{free=coins(capital);if(free<1||free>1e12)throw new IllegalArgumentException();}
                catch(IllegalArgumentException ex){error="Enter a flipping budget, like 25M.";return;}
                try{time=Double.parseDouble(hours);if(!(time>=.25&&time<=24))throw new IllegalArgumentException();}
                catch(IllegalArgumentException ex){error="Enter 0.25 to 24 hours. 0.5 is 30 minutes.";return;}
                if(mask==0){error="Select a method or choose Beginner.";return;}
                c.goal.fixedFloor=fixedFloor;c.goal.customPlan=custom;c.start(amount,free,time,risk,mask,learn);if(c.confirmed.isEmpty())unlocks();else view(1);
            });
            btn(c.goal.enabled?"Cancel":"How it learns",w/2+3,198,w/2-9,()->{
                if(c.goal.enabled){
                    loadMode();target=amountText(c.goal.target);capital=amountText(c.goal.capital);
                    hours=Double.toString(c.goal.hours);error="";view(1);
                }else view(2);
            });
        }else if(mode==1){
            if(c.next!=null||c.goal.cashSince==0)btn("Unlocks",w-164,4,49,this::unlocks);
            btn("Orders",w-112,4,55,()->{selected=null;view(6);});
            displayed=c.flips();
            if(!displayed.isEmpty()){
                for(int i=0;i<displayed.size();i++){
                    Pick row=displayed.get(i);
                    btn("Steps",w-48,75+i*19,41,()->{shown=row;view(3);});
                }
            }else if(c.goal.cashSince==0)btn("Set cash",8,151,w-16,()->{cash="";error="";view(5);});
            else {
                btn("Unlocks",6,151,w/2-8,this::unlocks);
                btn("Quick guide",w/2+2,151,w/2-8,()->view(7));
            }
            String[] actions={"Edit goal","Results","Budget","Pause"};
            for(int i=0;i<4;i++){
                int index=i;
                btn(actions[i],6+i*((w-10)/4),198,(w-10)/4-2,()->{if(index==3){c.stop();onClose();}else view(new int[]{0,2,4}[index]);});
            }
        }else{
            btn("Back",6,198,70,()->{
                if(mode==12||mode==13){view(0);return;}
                if(mode==10||mode==11){unlocks();return;}
                if(mode==9){mode=8;page=detailPage;rebuildWidgets();}
                else if(mode==8&&!detail.isEmpty())unlocks();
                else view(c.goal.enabled?1:0);
            });
            if(mode==13){
                double h=Double.parseDouble(hours);
                btn(fixedFloor?"Min: 250K+":"Min: Auto",w-94,25,86,()->{
                    fixedFloor=!fixedFloor;plan=estimate();rebuildWidgets();
                });
                if(plan.round()>0){
                    int i=0;
                    for(int n:new int[]{1,2,4}){
                        double value=plan.target(h,n);
                        btn(n+"/h  "+shortNum(value),8+i++*(w-14)/3,79,(w-20)/3,()->applyGoal(value));
                    }
                }
                for(int m:new int[]{40,50})btn(m+"M  ("+shortNum(m*1e6/h)+"/h)",m==40?8:w/2+2,119,w/2-10,()->applyGoal(m*1e6));
            }
            if(mode==12){
                btn("Beginner",8,50,w-16,()->selectMode(false));
                btn("Custom",8,112,w-16,()->selectMode(true));
            }
            if(mode==10){
                field(8,w-100,profileInput,v->profileInput=v);
                btn("Use profile",w-87,49,79,()->{
                    if(c.profiles.select(profileInput,true,c))unlocks();
                    else error="Join SkyBlock and enter a profile name.";
                });
                var names=c.profiles.names();
                for(int i=0;i<8&&8*page+i<names.size();i++){
                    String label=names.get(8*page+i);
                    btn(c.profiles.label(label),8+i%2*(w-12)/2,94+22*(i/2),(w-20)/2,()->{
                        if(c.profiles.select(label,true,c))unlocks();
                    });
                }
                if(page>0)btn("Prev",w-132,198,60,()->{page--;rebuildWidgets();});
                if((page+1)*8<names.size())btn("Next",w-68,198,60,()->{page++;rebuildWidgets();});
            }
            if(mode==11)btn("Clear unlocks",w-105,198,96,()->{c.clearAccess();c.profiles.store(c);unlocks();});
            if(mode==9){
                int unit=(w-16)/5;
                for(int i=0;i<=CollectionBook.groups.get(editing).max();i++){
                    int n=i;
                    btn(CollectionBook.ROMAN[n],8+(i%5)*unit,94+(i/5)*26,unit-3,()->{
                        c.setLevel(editing,n);mode=8;page=detailPage;rebuildWidgets();
                    });
                }
            }
            if(mode==8){
                if(detail.isEmpty()){
                    int half=w/2,unit=half-11;
                    btn("Profile",w-110,4,54,this::profile);
                    market(BAZAAR,8,unit);market(AUCTION,half+3,unit);
                    btn("Collections ("+c.levels.size()+")",8,88,unit,()->detail("levels"));
                    btn("Slayer recipes",half+3,88,unit,()->detail("slayer"));
                    btn("Forge",8,112,unit,()->detail("forge"));
                    btn("Kat",half+3,112,unit,()->detail("kat"));
                    btn("Manual checks",8,136,unit,()->detail("other"));
                    btn(c.profiles.active.isEmpty()?"Save to profile":"Change profile",half+3,136,unit,this::profile);
                    btn("Reset",80,198,54,()->view(11));
                }
                for(int i=0;i<4&&page*4+i<access.size();i++){
                    Access a=access.get(page*4+i);
                    if(SkillAccess.required(a)>=0&&c.taming>=0)continue;
                    if(a.key().equals("level"))
                        btn(c.levels.containsKey(a.label())?CollectionBook.ROMAN[c.levels.get(a.label())]:"Set",w-66,65+29*i,57,()->{
                            editing=a.label();detailPage=page;view(9);
                        });
                    else if(recipes())
                        btn(c.confirmed.contains(a.key())?"Undo":"I can craft",w-78,65+29*i,69,()->{c.toggle(a);rebuildWidgets();});
                    else btn(c.confirmed.contains(a.key())?"Yes":"Off",w-66,65+29*i,57,()->{c.toggle(a);rebuildWidgets();});
                }
                if(page>0)btn("Prev",w-132,198,60,()->{page--;rebuildWidgets();});
                if((page+1)*4<access.size())btn("Next",w-68,198,60,()->{page++;rebuildWidgets();});
            }
            if(mode==6){
                btn(c.goal.guided?"Sell guide [On]":"Sell guide [Off]",79,198,105,()->{c.toggleGuide();rebuildWidgets();});
                var orders=c.orders;
                if(selected==null)selected=orders.focus!=null?orders.focus:orders.rows.values().stream().findFirst().orElse(null);
                btn(orders.enabled?"Turn off":"Turn on",w-89,198,83,()->{
                    orders.command(orders.enabled?"orders off":"orders on",c.tracker,c.out::say);
                    selected=null;rebuildWidgets();
                });
                if(selected!=null){
                    btn("Snooze 5m",8,170,third-8,()->{selected.snooze=System.currentTimeMillis()+300000;onClose();});
                    btn("Dismiss",third+4,170,third-8,()->{selected.snooze=Long.MAX_VALUE;onClose();});
                    btn("Next order",2*third,170,third-8,()->moveOrder(1));
                }
            }
            if(mode==2)btn("Export CSV",w-113,198,107,c::export);
            if(mode==3){
                btn(shown.kat()?"Track Kat":"Reserve",79,198,64,()->{c.act(shown,true);view(1);});
                btn("Skip 15m",146,198,57,()->{c.act(shown,false);view(1);});
                if(page>0)btn("Prev",w-91,198,40,()->{page--;rebuildWidgets();});
                if((page+1)*8<wrapped().size())btn("Next",w-48,198,41,()->{page++;rebuildWidgets();});
            }
            if(mode==5){
                field(10,w-20,cash,v->cash=v);
                btn("Update cash",w-114,198,108,()->{
                    try{c.setCash(coins(cash));capital=amountText(c.goal.capital);error="";view(1);}
                    catch(IllegalArgumentException bad){error="Enter a positive amount, e.g. 150m.";}
                });
            }
            if(mode==4){
                btn("Set cash",w-104,198,98,()->{cash="";error="";view(5);});
                int i=0;
                for(var entry:c.goal.held.entrySet().stream().limit(6).toList()){
                    String name=entry.getKey();
                    btn(name.equals(c.goal.katKey)?"End Kat":"Release",w-82,80+18*i++,76,()->{c.release(name);rebuildWidgets();});
                }
            }
        }
    }
    List<String> wrapped(){
        var lines=new ArrayList<String>();
        for(String s:shown.steps()){
            while(!s.isEmpty()){
                String piece=font.plainSubstrByWidth(s,w-18);
                if(piece.isEmpty())break;
                if(piece.length()<s.length()&&piece.lastIndexOf(' ')>0)piece=piece.substring(0,piece.lastIndexOf(' '));
                lines.add(piece);
                s=s.substring(piece.length()).strip();
            }
        }
        return lines;
    }
    void line(GuiGraphicsExtractor g,int dy,String s,int color){g.text(font,font.plainSubstrByWidth(s,w-16),x+8,y+dy,color);}
    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float dt){
        super.extractBackground(g,mx,my,dt);
        g.fillGradient(0,0,width,height,0xcb041418,0xf010232c);
        g.fill(x,y,x+w,y+222,0xff0b1620);g.outline(x,y,w,222,0xff306063);
        g.fill(x,y,x+w,y+2,GOLD);
        line(g,10,"PROFIT COACH   /   "+new String[]{"PLAN","TODAY","LOCAL RESULTS","TRADE PLAN","BUDGET","SET CASH","ORDERS","QUICK GUIDE",category(),"SET LEVEL","PROFILE","RESET","CHOOSE MODE","GOAL PLANNER"}[mode],GOLD);
        long now=System.currentTimeMillis();
        if(mode==13){
            double h=Double.parseDouble(hours);
            line(g,26,"Per flip   "+shortNum(plan.limit()),WHITE);
            line(g,39,"Bazaar min   "+shortNum(plan.floor()),MINT);
            if(plan.round()>0){
                line(g,54,(plan.live()?"Quoted crafts: ":"Example: ")+plan.trades()+(plan.live()?" crafts":" flips at 5% net")+" = "+shortNum(plan.round()),GOLD);
                line(g,67,"Pick completed rounds per hour ("+hours+"h)",WHITE);
            }else{
                line(g,56,(mask&(OFFER|INSTANT))==0?"Enable a Bazaar craft for examples.":"5% net per flip falls below your minimum.",GOLD);
                line(g,71,fixedFloor?"Try Auto or check /rm profit.":"Check /rm profit and /rm purse.",WHITE);
            }
            line(g,107,"Stretch goals   /   required hourly profit",GOLD);
            if(plan.round()>0){
                line(g,145,String.format(Locale.ROOT,"40M needs %.1f rounds/h at this rate.",40e6/h/plan.round()),WHITE);
                line(g,158,String.format(Locale.ROOT,"50M needs %.1f rounds/h at this rate.",50e6/h/plan.round()),WHITE);
            }
            line(g,181,"Estimates only. Prices and fills can change.",MUTED);
        }else if(mode==12){
            line(g,30,"Selected mode: "+(custom?"Custom":"Beginner"),MINT);
            line(g,74,"Craft with Bazaar items and sell by offer.",WHITE);
            line(g,87,"Careful risk · 30% reserve · 10% per flip",MUTED);
            line(g,136,"Choose your own flip types and risk level.",WHITE);
            line(g,149,"Your goal, budget and hours stay the same.",MUTED);
            line(g,177,c.goal.enabled?"Select a mode, then press Save plan.":"Select a mode, then press Start plan.",GOLD);
        }else if(mode==10){
            line(g,30,"Enter your SkyBlock profile name, e.g. Apple",MINT);
            line(g,76,error.isEmpty()?"Or choose your saved profile below":error,GOLD);
            if(c.profiles.names().isEmpty()){
                line(g,105,"No saved profiles on this account yet.",WHITE);
                line(g,123,"A new name saves your current unlocks.",MUTED);
            }
            line(g,183,c.profiles.drafting()?"Choosing a name adds this draft to it.":"Choose only your current SkyBlock profile.",GOLD);
        }else if(mode==11){
            line(g,38,"Clear all unlocks and market choices?",GOLD);
            line(g,60,c.profiles.active.isEmpty()?"Current draft only.":"Profile: "+c.profiles.active,WHITE);
            line(g,82,"Other saved profiles will stay unchanged.",MUTED);
        }else if(mode==9){
            line(g,36,CollectionBook.path(editing),GOLD);
            line(g,55,"Select your current level. 0 means locked.",WHITE);
            line(g,72,"This updates all linked recipes.",MINT);
        }else if(mode==8){
            if(detail.equals("levels")){
                line(g,28,"Open the named collection in SkyBlock to sync.",MINT);
                line(g,43,"Button shows your tier. Tap to set it.",MUTED);
            }else if(recipes()){
                line(g,28,detail.equals("slayer")?"Open Maddox > Boss Leveling Rewards.":"Coach could not verify these recipe unlocks.",GOLD);
                if(detail.equals("slayer")&&!c.slayerLevels.isEmpty()){
                    StringJoiner summary=new StringJoiner("   ");
                    c.slayerLevels.forEach((boss,n)->summary.add(Character.toUpperCase(boss.charAt(0))+boss.substring(1)+" "+n));
                    line(g,43,summary.toString(),MINT);
                }else line(g,43,"Check your Recipe Book. Skip if unsure.",MUTED);
            }else if(detail.equals("kat")){
                line(g,28,c.taming<0?"Open Your Skills to show Taming.":"Taming level "+c.taming+" detected",MINT);
                line(g,43,"Check other upgrades with Kat before enabling.",MUTED);
            }else if(detail.equals("forge")){
                line(g,28,"Confirm your Forge unlocks.",MINT);
                line(g,43,"Check your HOTM level and recipe first.",MUTED);
            }else{
                line(g,28,"Select the markets you can use.",MINT);
                line(g,43,c.profiles.status(),c.profiles.warning.isEmpty()?MUTED:GOLD);
                line(g,164,c.taming<0?"Open Your Skills to show Taming.":"Taming "+c.taming+" · See Kat for upgrades.",WHITE);
                line(g,180,"Choose flip types in Edit goal.",MUTED);
                return;
            }
            if(access.isEmpty()&&detail.equals("other")&&!c.busy){
                line(g,94,"No recipes to check for this plan.",MINT);
            }else if(access.isEmpty()){
                line(g,94,detail.equals("slayer")?"No Slayer recipes recognized yet.":c.busy?"Checking prices...":"No matching trades in this plan.",WHITE);
                line(g,110,detail.equals("slayer")?"Open the rewards page for each Slayer.":"Check your methods in Edit goal.",MUTED);
            }
            for(int i=0;i<4&&page*4+i<access.size();i++){
                Access a=access.get(page*4+i);
                if(SkillAccess.required(a)>=0&&c.taming>=0){
                    boolean ok=c.taming>=SkillAccess.required(a);
                    line(g,61+29*i,a.label(),WHITE);
                    line(g,73+29*i,a.note()+(ok?" · Ready":" · Locked"),ok?MINT:GOLD);
                    continue;
                }
                if(recipes()){
                    boolean enabled=c.confirmed.contains(a.key());
                    line(g,61+29*i,font.plainSubstrByWidth(a.label(),w-92),WHITE);
                    line(g,73+29*i,enabled?"Confirmed":"Hidden from Coach",enabled?MINT:MUTED);
                    continue;
                }
                line(g,61+29*i,font.plainSubstrByWidth(a.key().equals("level")?CollectionBook.path(a.label()):a.label(),w-80),WHITE);
                line(g,73+29*i,font.plainSubstrByWidth(a==CollectionBook.LEVELS?"Levels known: "+c.levels.size()+" · Open collection pages":a.note(),w-80),c.confirmed.contains(a.key())?MINT:GOLD);
            }
            line(g,181,c.busy?"Checking prices for more options...":"Page "+(page+1)+" / "+Math.max(1,(access.size()+3)/4)+(detail.isEmpty()?"   ·   Back returns to your plan.":"   ·   Back to Unlocks"),MUTED);
        }else if(mode==7){
            line(g,34,"1. Set up tracking in /rm > Profit",GOLD);
            line(g,49,"Tracker: On    Selling: Purchases",WHITE);
            line(g,63,"Panel on screen: On for reminders",WHITE);
            line(g,85,"2. Check the trade",GOLD);
            line(g,100,"Open Steps. Check prices and unlocks.",WHITE);
            line(g,114,"You place each order. Profit is estimated.",WHITE);
            line(g,136,"3. Follow your orders",GOLD);
            line(g,151,"Open Your Bazaar Orders to refresh fills.",WHITE);
            line(g,165,"Use /rm orders to check a slow order.",WHITE);
            line(g,179,"Kat: Budget > End Kat after pickup.",MUTED);
        }else if(mode==6){
            var orders=c.orders;
            if(selected==null||!orders.rows.containsValue(selected)){
                line(g,41,!orders.enabled?"Order reminders off":!c.goal.enabled?"Start a daily plan first.":!c.tracking?"Enable tracking and purchase matching.":"No personal orders observed.",GOLD);
                line(g,65,!orders.enabled?"Select Turn on to resume reminders.":!c.tracking?"/rm > Profit: Tracker On, Selling Purchases":"Open Your Bazaar Orders for a few seconds.",WHITE);
                line(g,85,"Co-op orders are excluded.",MUTED);
                line(g,110,"No progress: "+orders.minutes+" min   ·   Cooldown: "+orders.cooldown+" min",WHITE);
                line(g,125,"Price gap: "+orders.gap+"% over "+orders.checks+" checks",WHITE);
                line(g,140,"Reprice profit: "+shortNum(orders.floor),WHITE);
                line(g,158,"Sell guide: reserve before placing a buy order.",MUTED);
                return;
            }
            var o=selected.o;
            line(g,31,(o.buy()?"BUY   ":"SELL   ")+o.name(),GOLD);
            line(g,47,"Last seen "+o.left()+"/"+o.total()+" left at "+CoachMarkets.price(o.price())+" each",WHITE);
            line(g,62,"Checked "+(now-selected.seen)/1000+"s ago  ·  Verify fills in game",MUTED);
            line(g,79,orders.reason(selected,now),MINT);
            var notes=new ArrayList<String>();
            orders.details(selected,now,c.tracker,notes::add);
            for(int i=1;i<notes.size();i++)line(g,82+15*i,notes.get(i),WHITE);
            line(g,149,"Manual trades only. Reopen Orders to refresh.",MUTED);
        }else if(mode==0){
            line(g,34,"Daily Profit Goal",WHITE);g.text(font,"Flipping Budget",x+w/3+4,y+34,WHITE);g.text(font,"Hours to Play",x+2*(w/3),y+34,WHITE);
            line(g,75,"Crafts · Sell via",MINT);
            line(g,111,"Other methods    "+new int[]{30,20,10}[risk]+"% reserve / "+new int[]{10,20,30}[risk]+"% per flip",MUTED);
            Scenario sc=estimate();
            line(g,168,sc==null?"Enter budget and hours":"Cap "+shortNum(sc.limit())+"  ·  BZ min "+shortNum(sc.floor()),MINT);
            String hint=sc!=null&&sc.round()>0?(sc.live()?"Quoted":"Example")+"  "+shortNum(sc.target(Double.parseDouble(hours),2))+" at 2 rounds/h":"Review limits in Plan goal";
            line(g,182,font.plainSubstrByWidth(error.isEmpty()?hint:error,w-98),error.isEmpty()?MUTED:0xffff9999);
        }else if(mode==1){
            int col=(w-16)/3;
            double progress=Math.clamp(c.book.earned/c.goal.target,0,1);
            if(!displayed.isEmpty()){
                line(g,28,"Today  "+shortNum(c.book.earned)+" / "+shortNum(c.goal.target)+"    ·    "+c.timeLeft(now)+" left",WHITE);
                g.fill(x+8,y+40,x+w-8,y+44,0xff274351);
                g.fill(x+8,y+40,x+8+(int)((w-16)*progress),y+44,MINT);
                line(g,49,"Need "+shortNum(c.remaining())+"   ·   Target "+c.required(now),MUTED);
                line(g,63,"Item",MUTED);
                g.text(font,"Cost",x+w-158,y+63,MUTED,false);
                g.text(font,"Est. profit",x+w-109,y+63,MUTED,false);
                double total=0,profit=0;
                for(int i=0;i<displayed.size();i++){
                    Pick row=displayed.get(i);
                    int top=y+75+19*i;
                    g.fill(x+7,top,x+w-50,top+17,i%2==0?0xff142c36:0xff10232e);
                    String item=(row.method()==1?"Craft ":"")+row.count()+"x "+row.name();
                    if(font.width(item)>w-175)item=font.plainSubstrByWidth(item,w-183)+"...";
                    g.text(font,item,x+10,top+5,WHITE,false);
                    g.text(font,shortNum(row.cost()),x+w-158,top+5,GOLD,false);
                    g.text(font,"+"+shortNum(row.gain()),x+w-109,top+5,MINT,false);
                    total+=row.cost();profit+=row.gain();
                }
                line(g,173,"Total cost "+shortNum(total)+"   ·   Est. profit +"+shortNum(profit),MINT);
                line(g,185,c.notice.isBlank()?"Spendable "+shortNum(c.available())+"   ·   Pace "+(c.readyPace()?shortNum(c.pace())+"/h":"after 5 min"):c.notice,c.notice.isBlank()?MUTED:GOLD);
                return;
            }
            line(g,31,"Earned today",MUTED);
            String goal="Goal  "+shortNum(c.goal.target);
            g.text(font,goal,x+w-9-font.width(goal),y+31,WHITE,false);
            var matrix=g.pose();matrix.pushMatrix();matrix.translate(x+8f,y+44f);matrix.scale(2f,2f);
            g.text(font,shortNum(c.book.earned),0,0,c.book.earned<0?0xffff908d:MINT,false);matrix.popMatrix();
            String pct=(int)(progress*100)+"% complete";
            g.text(font,pct,x+w-9-font.width(pct),y+50,MINT,false);
            g.fill(x+8,y+65,x+w-8,y+70,0xff274351);
            g.fill(x+8,y+65,x+8+(int)((w-16)*progress),y+70,MINT);
            String[] labels={"Still needed","Time left","Target pace"};
            String[] values={shortNum(c.remaining()),c.timeLeft(now),c.required(now)};
            for(int i=0;i<3;i++){
                int l=x+8+col*i;
                g.fill(l,y+76,l+col-3,y+105,0xff142c36);
                g.text(font,labels[i],l+5,y+81,MUTED,false);
                g.text(font,values[i],l+5,y+93,WHITE,false);
            }
                var help=c.guidance(now);
                line(g,115,help.title(),GOLD);
                line(g,131,help.action(),WHITE);
            line(g,178,c.notice.isBlank()?"Spendable: "+shortNum(c.available())+"    Trade limit: "+shortNum(c.cap()):c.notice,MUTED);
        }else if(mode==2){
            line(g,34,"Last 30 days · matched local sales across this install",WHITE);
            for(int i=0;i<3;i++){
                var s=c.book.stats[i];
                line(g,55+18*i,METHODS[i]+"   "+s.wins+"/"+s.count+" profitable   ·   "+shortNum(s.net)+" net   ·   "+String.format(Locale.ROOT,"%.2f×",c.goal.learn?s.factor():1),MINT);
            }
            line(g,114,"After 3 sales, results adjust method and item rank.",WHITE);
            line(g,128,"Losses reduce priority. Goals never raise risk.",WHITE);
            line(g,142,"Forge and Kat have no separate learning model.",MUTED);
            line(g,156,"CSV contains method totals only. No automatic upload.",MUTED);
            line(g,176,c.notice,GOLD);
        }else if(mode==3){
            line(g,28,shown.count()+" × "+shown.name(),WHITE);
            line(g,40,shown.route(),GOLD);
            line(g,52,"Cost "+shortNum(shown.cost())+"   ·   Est. profit +"+shortNum(shown.gain()),MINT);
            int pages=Math.max(1,(wrapped().size()+7)/8);
            line(g,65,!c.current(shown,now)?"Plan changed or expired. Return to Today.":"Verify prices first. Reserve only holds coins.",MUTED);
            int i=0;
            for(String s:wrapped().stream().skip(page*8L).limit(8).toList())line(g,80+13*i++,s,s.matches("[123][.].*")?MINT:WHITE);
            if(pages>1)line(g,185,"Page "+(page+1)+" / "+pages,MUTED);
        }else{
            if(mode==5){
                line(g,32,"How many coins can you spend now?",WHITE);
                line(g,80,"Enter your current cash, e.g. 150m.",MINT);
                line(g,99,"Exclude items already bought and active orders.",WHITE);
                line(g,115,"Your safety reserve and holds are deducted next.",WHITE);
                line(g,131,"Older receipts stay in your history.",MUTED);
                line(g,147,"Only new purchases count against this cash.",MUTED);
                line(g,174,error,0xffff9999);return;
            }
            line(g,31,"Cash set: "+shortNum(c.goal.capital)+"     Safety reserve: "+shortNum(c.reserve()),WHITE);
            line(g,46,"New stock: "+(c.goal.cashSince==0?"—":shortNum(c.book.invested))+"     Reserved: "+shortNum(c.held()),MINT);
            line(g,64,c.katActive()?"End Kat after pickup or cancellation.":"Release holds after purchases or cancellations.",MUTED);
            int i=0;
            for(var e:c.goal.held.entrySet().stream().limit(6).toList())line(g,84+18*i++,font.plainSubstrByWidth(e.getKey().equals(c.goal.katKey)?c.goal.katLabel:e.getKey()+" · "+shortNum(e.getValue()),w-100),WHITE);
            if(i==0)line(g,90,"No coins reserved.",WHITE);
        }
    }
}
