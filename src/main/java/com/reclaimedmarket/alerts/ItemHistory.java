package com.reclaimedmarket.alerts;

import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** One explicitly requested item. No redirects, credentials, inventory data or bulk requests. */
final class ItemHistory {
    private static final Pattern ID=Pattern.compile("(?i)(?:[a-f0-9]{32}|[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12})");
    static String normalize(String s){
        if(s==null || !ID.matcher(s).matches()) return "";
        String h=s.replace("-","").toLowerCase(Locale.ROOT);
        if(h.chars().distinct().count()<2)return "";
        return h.substring(0,8)+"-"+h.substring(8,12)+"-"+h.substring(12,16)+"-"+h.substring(16,20)+"-"+h.substring(20);
    }
    static String summary(String body){
        var rows=JsonParser.parseString(body).getAsJsonArray();
        Set<String> auctions=new HashSet<>();
        Set<Instant> times=new HashSet<>();
        boolean overlap=false;
        for(var element:rows){
            var sale=element.getAsJsonObject();
            String auction=normalize(sale.get("uuid").getAsString());
            if(auction.isEmpty())throw new IllegalArgumentException();
            if(!auctions.add(auction))continue;
            String stamp=sale.get("timestamp").getAsString();
            Instant time;
            try { time=OffsetDateTime.parse(stamp).toInstant(); }
            catch(java.time.format.DateTimeParseException e){ time=LocalDateTime.parse(stamp).toInstant(ZoneOffset.UTC); }
            if(!times.add(time))overlap=true;
        }
        if(auctions.isEmpty())return "SkyCofl: no recorded sales. History unknown.";
        return "SkyCofl: "+auctions.size()+" sale"+(auctions.size()==1?"":"s")+
            (overlap?" | Same sale time. Review.":" | No identical sale times.");
    }

    private static final class Client {
        static final HttpClient HTTP=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4))
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }
    private static volatile long next;
    private static volatile boolean busy;
    static synchronized void check(String id,Consumer<String> done){
        if(id.isEmpty()||!normalize(id).equals(id))return;
        if(busy||System.currentTimeMillis()<next){done.accept("SkyCofl: wait before another check.");return;}
        busy=true;
        CompletableFuture.supplyAsync(()->{
            try {
                var req=HttpRequest.newBuilder(URI.create("https://sky.coflnet.com/api/auctions/uid/"+id+"/sold"))
                    .timeout(Duration.ofSeconds(7)).header("User-Agent","ReclaimedFlip/0.8.43").GET().build();
                var result=Client.HTTP.send(req,HttpResponse.BodyHandlers.ofString());
                if(result.statusCode()==429){ next=System.currentTimeMillis()+60000;return "SkyCofl rate limit. Try again in 1 min."; }
                if(result.statusCode()==200 && result.body().length()<1000000)return summary(result.body());
            }catch(Exception ignored){}
            return "SkyCofl unavailable. History unknown.";
        }).whenComplete((s,e)->{
            next=Math.max(next,System.currentTimeMillis()+1800);
            busy=false;
            done.accept(e==null?s:"History unavailable.");
        });
    }
}
