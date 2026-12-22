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
    boolean learn;
    String target,hours,capital,error="";
    Pick shown;
    String cash="";
    boolean tradeButtons;
    @Override public void tick(){
        if(mode==1&&tradeButtons!=(c.next!=null))rebuildWidgets();
    }
    CoachScreen(ProfitCoach coach){
        super(Component.literal("Profit Coach"));
        c=coach;c.syncHistory();mode=c.goal.enabled?1:0;mask=c.goal.mask;risk=c.goal.risk;learn=c.goal.learn;
        target=""+(long)c.goal.target;hours=""+c.goal.hours;
        capital=c.goal.cashSince==0?"":""+(long)c.goal.capital;
    }
    private void btn(String label,int dx,int dy,int width,Runnable run){
        addRenderableWidget(new Button(x+dx,y+dy,width,17,Component.literal(label),b->run.run(),n->n.get()){
            @Override protected void extractContents(GuiGraphicsExtractor g,int mx,int my,float dt){
                boolean primary=label.startsWith("✓ ")||label.equals("View steps")||label.equals("Set cash")||label.equals("Start plan")||label.equals("Update cash");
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
        box.setMaxLength(14);box.setValue(value);box.setResponder(change);addRenderableWidget(box);
    }
    static double coins(String value){
        String v=value.strip().toLowerCase(Locale.ROOT).replace(",","");
        if(!v.matches("[0-9]+([.][0-9]+)?[kmb]?"))throw new IllegalArgumentException();
        double mult=v.endsWith("m")?1e6:v.endsWith("k")?1000:v.endsWith("b")?1e9:1;
        return Double.parseDouble(mult==1?v:v.substring(0,v.length()-1))*mult;
    }
    void view(int to){mode=to;page=0;rebuildWidgets();}
    @Override protected void init(){
        w=Math.min(354,width-20);x=(width-w)/2;y=Math.max(2,(height-222)/2);
        int third=w/3;
        btn("Close",w-54,4,50,this::onClose);
        if(mode==0){
            field(8,third-13,target,s->target=s);field(third+3,third-10,capital,s->capital=s);field(2*third,third-8,hours,s->hours=s);
            btn("Beginner",w-84,70,78,()->{mask=OFFER;risk=0;error="";rebuildWidgets();});
            String[] labels={"Bazaar offer","Insta-Sell","AH BIN","Bazaar","Auction","Forge","Kat"};
            int[] bits={OFFER,INSTANT,BIN,1,4,8,16};
            for(int i=0;i<bits.length;i++){
                int bit=bits[i],unit=(w-10)/(i<3?3:4);
                btn(((mask&bit)==0?"":"✓ ")+labels[i],6+(i<3?i:i-3)*unit,i<3?90:123,unit-2,
                    ()->{mask^=bit;error="";rebuildWidgets();});
            }
            btn("Risk · "+RISKS[risk],6,145,w/2-8,()->{risk=(risk+1)%3;rebuildWidgets();});
            btn("Learn · "+(learn?"On":"Off"),w/2+2,145,w/2-8,()->{learn=!learn;rebuildWidgets();});
            btn(c.goal.enabled?"Save plan":"Start plan",6,198,w/2-9,()->{
                try{c.start(coins(target),coins(capital),Double.parseDouble(hours),risk,mask,learn);view(1);}
                catch(IllegalArgumentException ex){error="Enter positive amounts, 0.25–24 hours and a market.";}
            });
            btn(c.goal.enabled?"Cancel":"How it learns",w/2+3,198,w/2-9,()->view(c.goal.enabled?1:2));
        }else if(mode==1){
            tradeButtons=c.next!=null;
            if(tradeButtons){
                btn("View steps",6,151,third-7,()->{if(c.next!=null){shown=c.next;view(3);}});
                btn("Reserve",third+2,151,third-5,()->c.skip(true));
                btn("Skip 15m",2*third+1,151,third-7,()->c.skip(false));
            }else btn("Set cash",8,151,w-16,()->{cash="";error="";view(5);});
            String[] actions={"Edit goal","Results","Budget","Pause"};
            for(int i=0;i<4;i++){
                int index=i;
                btn(actions[i],6+i*((w-10)/4),198,(w-10)/4-2,()->{if(index==3){c.stop();onClose();}else view(new int[]{0,2,4}[index]);});
            }
        }else{
            btn("Back",6,198,70,()->view(c.goal.enabled?1:0));
            if(mode==2)btn("Export CSV",w-113,198,107,c::export);
            if(mode==3){
                if(page>0)btn("Prev",w-142,198,65,()->{page--;rebuildWidgets();});
                if((page+1)*9<wrapped().size())btn("Next",w-72,198,65,()->{page++;rebuildWidgets();});
            }
            if(mode==5){
                field(10,w-20,cash,v->cash=v);
                btn("Update cash",w-114,198,108,()->{
                    try{c.setCash(coins(cash));capital=""+(long)c.goal.capital;error="";view(1);}
                    catch(IllegalArgumentException bad){error="Enter a positive amount, e.g. 150m.";}
                });
            }
            if(mode==4){
                btn("Set cash",w-104,198,98,()->{cash="";error="";view(5);});
                int i=0;
                for(var entry:c.goal.held.entrySet().stream().limit(6).toList()){
                    String name=entry.getKey();
                    btn("Release",w-82,80+18*i++,76,()->{c.goal.held.remove(name);c.save();c.check=0;rebuildWidgets();});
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
        line(g,10,"PROFIT COACH   /   "+new String[]{"PLAN","TODAY","LOCAL RESULTS","TRADE PLAN","BUDGET","SET CASH"}[mode],GOLD);
        long now=System.currentTimeMillis();
        if(mode==0){
            line(g,34,"Net goal",WHITE);g.text(font,"Cash now",x+w/3+4,y+34,WHITE);g.text(font,"Hours",x+2*(w/3),y+34,WHITE);
            line(g,75,"Buy on Bazaar, craft, then sell via",MINT);
            line(g,111,"Other methods",MUTED);
            line(g,167,new int[]{30,20,10}[risk]+"% cash reserve · "+new int[]{10,20,30}[risk]+"% max per trade",MINT);
            if(!error.isEmpty())line(g,182,error,0xffff9999);
            else if(mask==OFFER&&risk==0)line(g,182,"Beginner · Bazaar crafts with sell offers only",WHITE);
            else line(g,182,"Enter free coins only. Use k, m or b.",MUTED);
        }else if(mode==1){
            int col=(w-16)/3;
            double progress=Math.clamp(c.book.earned/c.goal.target,0,1);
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
            var p=c.next;
            if(p==null){
                line(g,115,c.advice(now),GOLD);
                line(g,131,c.goal.cashSince==0?"Old receipts stay in your portfolio.":"Next trade limit: "+shortNum(c.cap()),WHITE);
            }else{
                line(g,115,p.route()+"  ·  "+p.count()+" x "+p.name(),GOLD);
                line(g,131,"Cost "+shortNum(p.cost())+"    Estimated profit +"+shortNum(p.gain()),MINT);
            }
            line(g,178,c.notice.isBlank()?"Spendable: "+shortNum(c.available())+"    Your pace: "+(c.readyPace()?shortNum(c.pace())+"/h":"After 5 min"):c.notice,MUTED);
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
            line(g,31,shown.route()+" · "+shown.count()+" × "+shown.name(),WHITE);
            int pages=(wrapped().size()+8)/9;
            if(pages>1)g.text(font,(page+1)+" / "+pages,x+82,y+203,MINT,false);
            line(g,47,shown.expiry()<=now||shown!=c.next?"Plan changed or expired. Return to Today.":"Verify prices before committing coins.",GOLD);
            int i=0;
            for(String s:wrapped().stream().skip(page*9L).limit(9).toList())line(g,66+14*i++,s,s.matches("[123][.].*")?MINT:WHITE);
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
            line(g,64,"Release holds after purchases or cancellations.",MUTED);
            int i=0;
            for(var e:c.goal.held.entrySet().stream().limit(6).toList())line(g,84+18*i++,font.plainSubstrByWidth(e.getKey()+" · "+shortNum(e.getValue()),w-100),WHITE);
            if(i==0)line(g,90,"No coins reserved.",WHITE);
        }
    }
}
