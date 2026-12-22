package com.reclaimedmarket.alerts;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class PrivacyScreen extends Screen {
    private final AlertsCore core;
    private final BzHud hud;
    private int x,y,w;
    private boolean info;
    PrivacyScreen(AlertsCore core,BzHud hud){
        super(Component.literal("Reclaimed Flip privacy"));
        this.core=core; this.hud=hud;
    }
    private void button(int left,int top,int width,String title,Runnable action){
        addRenderableWidget(Button.builder(Component.literal(title),b->action.run())
            .bounds(x+left,y+top,width,17).build());
    }
    private void toggle(int row,boolean value,Runnable change){
        button(w-56,31+row*27,47,value?"ON":"OFF",()->{change.run();core.save();rebuildWidgets();});
    }
    @Override protected void init(){
        w=Math.min(380,width-12);x=(width-w)/2;y=(height-226)/2;
        button(w-66,6,57,"Close",this::onClose);
        button(9,201,w-18,info?"Back to controls":"What leaves my PC?",()->{info=!info;rebuildWidgets();});
        if(info)return;
        toggle(0,core.uuidTips,()->core.uuidTips=!core.uuidTips);
        toggle(1,core.externalHistory,()->core.externalHistory=!core.externalHistory);
        toggle(2,core.tips,()->core.tips=!core.tips);
        toggle(3,core.listingQuotes,()->core.listingQuotes=!core.listingQuotes);
        toggle(4,hud.auctionProfitOn(),()->hud.setAuctionProfit(!hud.auctionProfitOn()));
        toggle(5,hud.shareOn(),()->hud.setShare(!hud.shareOn()));
    }
    private void line(GuiGraphicsExtractor g,int top,String text,int color){
        g.text(font,font.plainSubstrByWidth(text,w-18),x+9,y+top,color);
    }
    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float dt){
        super.extractBackground(g,mx,my,dt);
        g.fill(x,y,x+w,y+226,0xff0b1923);
        g.fill(x,y,x+w,y+2,0xff69e2cf);
        line(g,11,info?"DATA USE   /   RECLAIMED FLIP":"PRIVACY   /   RECLAIMED FLIP",0xffffce6d);
        String[] rows=info?new String[]{
            "Market server",core.shared()?"reclaimedflip.com":"Custom server. Check config URL.",
            "Prices, alerts, searches and recipes","Item data and queries. Servers see your IP.",
            "Linked auctions on Reclaimed Flip","Player ID, mod key and sometimes item ID.",
            "Local on this PC","Chat matching, logs, coach and UUID copying.",
            "Shift + U checks menu slots","Online sends one UUID to sky.coflnet.com.",
            "GitHub checks for releases","History and slot matches cannot prove dupes."
        }:new String[]{
            "Show item UUID in tooltips","Visible on screen. Off for streaming.",
            "SkyCofl sale history","Shift + U sends the item UUID and IP.",
            "Market tooltips","Sends item name or selected attributes.",
            "Listing quotes","Sends item data. Linked IDs may apply.",
            "Linked auction profit","Uses your player ID and mod key.",
            "Share session totals","Sends totals and key to Reclaimed Flip."
        };
        for(int i=0;i<rows.length;i++)line(g,30+27*(i/2)+11*(i%2),rows[i],i%2==0?0xff6be8d4:0xffbccfd6);
    }
}
