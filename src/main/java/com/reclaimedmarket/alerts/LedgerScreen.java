package com.reclaimedmarket.alerts;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.BooleanSupplier;
import static com.reclaimedmarket.alerts.BzTracker.*;

final class LedgerScreen extends Screen {
    private static final int BG=0xff0b1620, PANEL=0xff132634, LINE=0xff274351, LIGHT=0xffeff9ff,
        DIM=0xffa2bcca, GOLD=0xffffcb65, MINT=0xff57e5bb, RED=0xffff887f;
    private static final String[] LABEL={"Bazaar","Crafting","Auction House"};
    private static final String[] SHORT={"BZ","Craft","AH"};
    private static final int[] TINT={0xff63dcec,0xffc3a6ff,0xffffc16b};
    private static final String[] PERIOD={"Today","Last 7 days","Last 30 days","Lifetime"};
    private static final int[] DAYS={1,7,30,0};
    private static final String[] SORT={"Newest","Cost","Name"};
    private final BzTracker tracker;
    private final Screen parent;
    private boolean history;
    private int page,filter=-1,sort,period,x,y,w,h,limit;
    private String query="";
    private List<Position> all=List.of(),rows=List.of();
    private Result[] totals;
    private double cost;
    private int unknown;
    private EditBox search;
    private long refreshAt;
    private final List<Runnable> states=new ArrayList<>();
    LedgerScreen(BzTracker tracker,Screen parent,boolean history,int page){
        super(Component.literal(history?"Profit history":"Portfolio"));
        this.tracker=tracker;this.parent=parent;this.history=history;this.page=Math.max(0,page-1);
    }
    @Override public void onClose(){Minecraft.getInstance().gui.setScreen(parent);}
    static String money(double n){
        double a=Math.abs(n);
        String s=a>=1e9?String.format(Locale.US,"%.2fB",a/1e9):a>=1e6?String.format(Locale.US,"%.2fM",a/1e6):
            a>=10000?String.format(Locale.US,"%.1fk",a/1000):String.format(Locale.US,"%,.0f",a);
        return a>0&&a<1?"<1":s;
    }
    static String signed(double n){return (n<0?"-":n>0?"+":"")+money(n);}
    static int color(double n){return n<0?RED:n>0?MINT:LIGHT;}
    static String exact(double n){return String.format(Locale.US,"%,.2f",n);}
    static String age(long ts,long now){
        long m=Math.max(0,(now-ts)/60000);
        return m<1?"Now":m<60?m+"m":m<1440?m/60+"h":m/1440+"d";
    }
    static List<Position> select(List<Position> all,String query,int filter,int sort){
        var order=switch(sort){
            case 1->Comparator.comparingDouble(Position::cost).reversed();
            case 2->Comparator.comparing(Position::name,String.CASE_INSENSITIVE_ORDER);
            default->Comparator.comparingLong(Position::latest).reversed();
        };
        String term=ItemNames.key(query).replace('_',' ');
        return all.stream().filter(p->(filter<0||filter==p.source())&&ItemNames.key(p.name()).contains(term))
            .sorted(order.thenComparing(Position::name)).toList();
    }
    private int pages(){return Math.max(1,(rows.size()+limit-1)/limit);}
    private void update(){
        rows=select(all,query,filter,sort);
        cost=rows.stream().mapToDouble(Position::cost).sum();
        unknown=(int)rows.stream().filter(Position::missing).count();
        go(page);
    }
    private void go(int target){page=Math.max(0,Math.min(target,pages()-1));states.forEach(Runnable::run);}
    private void refresh(){
        refreshAt=System.currentTimeMillis()+3000;
        if(history)totals=tracker.results(DAYS[period]);
        else {all=tracker.positions();update();}
    }
    @Override public void tick(){if(System.currentTimeMillis()>=refreshAt)refresh();}
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy){
        if(!history&&dy!=0&&mx>=x&&mx<x+w&&my>=y&&my<y+h){go(page+(dy>0?-1:1));return true;}
        return super.mouseScrolled(mx,my,dx,dy);
    }
    private Button control(int left,int top,int width,String label,BooleanSupplier selected,Runnable action){
        return addRenderableWidget(new Button(x+left,y+top,width,17,Component.literal(label),b->action.run(),narration->narration.get()){
            @Override protected void extractContents(GuiGraphicsExtractor g,int mx,int my,float d){
                boolean on=selected.getAsBoolean(),hover=active&&isHoveredOrFocused();
                int l=getX(),t=getY();
                g.fill(l,t,l+width,t+17,on?0xff174842:hover?0xff264458:PANEL);
                if(on)g.fill(l,t+15,l+width,t+17,MINT);
                if(hover)g.outline(l,t,width,17,on?MINT:0xff638595);
                String s=getMessage().getString();
                var f=LedgerScreen.this.font;
                g.text(f,s,l+(width-f.width(s))/2,t+5,!active?0xff587384:on?MINT:LIGHT,false);
            }
        });
    }
    private void nav(int left,String s,int dir){
        Button b=control(left,h-24,23,s,()->false,()->go(Math.abs(dir)==2?(dir<0?0:pages()-1):page+dir));
        states.add(()->b.active=dir<0?page>0:page+1<pages());
    }
    @Override protected void init(){
        w=Math.min(396,width-12);h=Math.min(290,height-12);
        x=(width-w)/2;y=(height-h)/2;limit=Math.max(1,(h-159)/16);
        states.clear();search=null;
        control(w-61,7,51,parent==null?"Close":"Back",()->false,this::onClose);
        control(w-146,7,81,history?"Portfolio":"Profit history",()->false,()->{history=!history;rebuildWidgets();});
        if(history){
            for(int i=0;i<4;i++){
                int n=i,span=(w-16)/4;
                control(10+i*span,32,span-3,PERIOD[i],()->period==n,()->{period=n;refresh();});
            }
        }else{
            search=new EditBox(font,x+26,y+70,w-145,11,Component.literal("Search items"));
            search.setBordered(false);search.setTextShadow(false);search.setTextColor(LIGHT);
            search.setHint(Component.literal("Search items"));search.setMaxLength(70);search.setValue(query);
            search.setResponder(s->{query=s;page=0;update();});addRenderableWidget(search);
            control(w-112,65,18,"x",()->false,()->{search.setValue("");setFocused(search);});
            control(w-90,65,80,"Sort: "+SORT[sort],()->false,()->{sort=(sort+1)%3;page=0;rebuildWidgets();});
            String[] names={"All","Bazaar","Crafting","Auction House"};
            int span=(w-16)/4;
            for(int i=0;i<4;i++){
                int n=i-1;
                control(10+i*span,86,span-3,names[i],()->filter==n,()->{filter=n;page=0;update();});
            }
            nav(10,"<<",-2);nav(36,"<",-1);nav(w-59,">",1);nav(w-33,">>",2);
        }
        refresh();
    }
    private void text(GuiGraphicsExtractor g,String s,int l,int t,int col){g.text(font,s,x+l,y+t,col,false);}
    private void right(GuiGraphicsExtractor g,String s,int r,int t,int col){text(g,s,r-font.width(s),t,col);}
    private void rect(GuiGraphicsExtractor g,int l,int t,int width,int height,int col){g.fill(x+l,y+t,x+l+width,y+t+height,col);}
    private void big(GuiGraphicsExtractor g,String s,int l,int t,int col){
        var p=g.pose();p.pushMatrix();p.translate((float)(x+l),(float)(y+t));p.scale(2f,2f);
        g.text(font,s,0,0,col,false);p.popMatrix();
    }
    private void icon(GuiGraphicsExtractor g,int l,int t,int col,int type){
        // Shop awning, crafting grid, auction gavel and rising bars.
        String pattern=switch(type){
            case 0->"0111110"+"1111111"+"1010101"+"0000000"+"0100010"+"0111110"+"0111110";
            case 1->"1111111"+"1001001"+"1001001"+"1111111"+"1001001"+"1001001"+"1111111";
            case 2->"0010000"+"0111010"+"1111100"+"0100110"+"0000011"+"1111001"+"1111000";
            default->"0000011"+"0000011"+"0011011"+"0011011"+"1011011"+"1011011"+"1011011";
        };
        for(int i=0;i<49;i++)if(pattern.charAt(i)=='1')rect(g,l+i%7*2,t+i/7*2,2,2,col);
    }
    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float dt){
        super.extractBackground(g,mx,my,dt);
        g.fillGradient(0,0,width,height,0xc5061019,0xe5081923);
        rect(g,0,0,w,h,BG);g.outline(x,y,w,h,LINE);rect(g,1,1,w-2,1,GOLD);
        icon(g,11,9,GOLD,history?3:1);
        text(g,history?"PROFIT HISTORY":"PORTFOLIO",32,12,LIGHT);
        if(history)drawHistory(g,mx,my);else drawPositions(g,mx,my);
    }
    private void tip(GuiGraphicsExtractor g,String s,int mx,int my){
        g.setTooltipForNextFrame(font,Component.literal(s),mx,my);
    }
    private void drawHistory(GuiGraphicsExtractor g,int mx,int my){
        double total=Arrays.stream(totals).mapToDouble(Result::coins).sum();
        int step=(h-126)/3;
        rect(g,10,56,w-20,42,0xff142c36);rect(g,10,56,2,42,color(total));
        text(g,"Net profit",20,62,DIM);
        big(g,signed(total),20,76,color(total));
        right(g,PERIOD[period],w-20,64,GOLD);
        right(g,"After recorded costs",w-20,80,DIM);
        if(my>=y+56&&my<y+98&&mx>x&&mx<x+w)tip(g,exact(total)+" coins",mx,my);
        for(int i=0;i<3;i++){
            int t=104+i*step;
            var r=totals[i];double v=r.coins();
            rect(g,10,t,w-20,step-3,PANEL);
            icon(g,19,t+(step-17)/2,TINT[i],i);
            int line=t+(step-22)/2;
            text(g,LABEL[i],43,line,LIGHT);
            text(g,r.count()==0?"No matched sales":r.count()+" matched sale"+(r.count()==1?"":"s"),43,line+11,DIM);
            right(g,signed(v),w-20,line,color(v));
            right(g,v<0?"Loss":v>0?"Profit":r.count()==0?"No trades counted":"Break-even",w-20,line+11,DIM);
            if(mx>x&&mx<x+w&&my>=y+t&&my<y+t+step-3)tip(g,LABEL[i]+" · "+exact(v)+" coins",mx,my);
        }
        text(g,"Only sales with a recorded cost count here.",12,h-15,DIM);
    }
    private void drawPositions(GuiGraphicsExtractor g,int mx,int my){
        rect(g,10,30,w-20,30,PANEL);
        text(g,"Recorded cost",17,35,DIM);text(g,money(cost)+(unknown>0?" + ?":""),17,47,GOLD);
        int mid=w/3+7;
        rect(g,mid,35,1,20,LINE);text(g,"Item rows",mid+8,35,DIM);text(g,""+rows.size(),mid+8,47,LIGHT);
        mid=2*w/3;
        rect(g,mid,35,1,20,LINE);text(g,"Missing cost",mid+8,35,DIM);text(g,""+unknown,mid+8,47,unknown>0?GOLD:MINT);
        if(mx>x&&mx<x+w&&my>=y+30&&my<y+60)tip(g,"Known costs in view: "+exact(cost)+" coins",mx,my);
        rect(g,10,65,w-122,17,0xff071119);g.outline(x+10,y+65,w-122,17,search.isFocused()?MINT:LINE);
        g.outline(x+15,y+70,5,5,DIM);rect(g,20,75,2,2,DIM);
        int qty=w-126,age=w-79;
        text(g,"Item",15,109,DIM);right(g,"Qty",qty,109,DIM);right(g,"Added",age,109,DIM);right(g,"Cost",w-16,109,DIM);
        long now=System.currentTimeMillis();
        for(int i=0;i<limit&&i+page*limit<rows.size();i++){
            var p=rows.get(i+page*limit);int t=121+i*16;
            boolean hot=mx>=x+10&&mx<x+w-10&&my>=y+t&&my<y+t+16;
            rect(g,10,t,w-20,15,hot?0xff254354:i%2==0?PANEL:0xff0f1e29);
            int src=p.source();
            text(g,SHORT[src],15,t+4,TINT[src]);
            String name=p.name();
            int room=qty-103;
            if(font.width(name)>room)name=font.plainSubstrByWidth(name,room-font.width("..."))+"...";
            text(g,name,48,t+4,LIGHT);
            String count=String.format(Locale.US,"%,d",p.quantity());
            right(g,font.width(count)>47?money(p.quantity()):count,qty,t+4,LIGHT);
            right(g,age(p.latest(),now),age,t+4,DIM);
            right(g,p.missing()?(p.cost()>0?money(p.cost())+"+?":"Unknown"):money(p.cost()),w-16,t+4,GOLD);
            if(hot)tip(g,p.name()+" · "+LABEL[src]+"\nQuantity: "+p.quantity()+"\nRecorded cost: "+exact(p.cost())
                +(p.missing()?" + unknown":"")+"\nLast added: "+DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(p.latest())),mx,my);
        }
        if(rows.isEmpty())text(g,all.isEmpty()?"No unmatched purchases or crafts.":"No matches. Try another name or market.",15,129,DIM);
        text(g,"Missed sales or transfers can leave old entries.",11,h-36,DIM);
        String s="Page "+(page+1)+" of "+pages();
        text(g,s,(w-font.width(s))/2,h-19,LIGHT);
    }
}
