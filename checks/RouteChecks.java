package com.reclaimedmarket.alerts;
import com.google.gson.*;
import java.nio.file.*;
import java.util.*;
import static com.reclaimedmarket.alerts.ProfitCoach.*;
public class RouteChecks {
 public static void main(String[] args)throws Exception{
    Path tmp=Files.createTempDirectory("routes");
    var f=tmp.resolve("goal");
    var core=new AlertsCore(null,tmp.resolve("config"));
    var t=new BzTracker(tmp.resolve("log"),System.currentTimeMillis());
    var c=new ProfitCoach(f,t,core,null);
    assert c.goal.mask==OFFER&&c.goal.risk==0;
    Files.writeString(f,"{\"target\":10000000,\"capital\":50000000,\"hours\":6,\"mask\":7,\"risk\":1}");
    c=new ProfitCoach(f,t,core,null);
    assert c.goal.mask==103;
    c.start(1e7,5e7,6,0,OFFER,true);
    assert new ProfitCoach(f,t,core,null).goal.mask==OFFER;
    for(int feed=1;feed<=3;feed++){
      int bit=new int[]{0,OFFER,INSTANT,BIN}[feed];
      String source="""
        {"entries":[{"id":"TEST","name":"Test","confidence":95,"updated_at":100000,"out_count":1,"volume":50000,"buy_week":175000,"sell_week":50000,"buy":1000,"sell":1100,"typical":1100,"lowest":1200,"sold_24h":10,"tax_each":15,"fees":15,"profit":85,"plan":{"lines":[{"qty":2,"name":"Item","source":"Bazaar buy order","price":500,"stamp":100000}],"steps":[{"id":"TEST","name":"Test","output":1}]}}]}
        """;
      for(int test=0;test<5;test++){
        var picks=new ArrayList<Pick>();
        var data=JsonParser.parseString(switch(test){
            case 1->source.replace("Bazaar buy order","Auction BIN");
            case 2->source.replace("\"output\":1","\"output\":2");
            default->source;}).getAsJsonObject();
        CoachMarkets.parse(feed,test==3?127^bit:bit,data,test==4?500000:100001,picks);
        assert picks.size()==(test==0?1:0);
        if(test==0){var pick=picks.getFirst();assert pick.routeBit()==bit&&pick.gain()==85&&pick.cost()==1000;}
      }
      if(args.length>0){
          var data=JsonParser.parseString(Files.readString(Path.of(args[feed-1]))).getAsJsonObject();
          var picks=new ArrayList<Pick>();
          long now=data.getAsJsonArray("entries").get(0).getAsJsonObject().get("updated_at").getAsLong();
          for(var row:data.getAsJsonArray("entries"))
              for(var input:row.getAsJsonObject().getAsJsonObject("plan").getAsJsonArray("lines"))
                  now=Math.max(now,input.getAsJsonObject().get("stamp").getAsLong());
          CoachMarkets.parse(feed,bit,data,now,picks);
          System.out.println(feed+" "+picks.size()+" eligible quotes before personal filters");
          assert !picks.isEmpty()&&picks.stream().allMatch(p->p.routeBit()==bit);
          if(feed==1)System.out.println(picks.stream().filter(p->p.id().equals("ENCHANTED_GOLD_BLOCK")).findFirst());
      }
    }
    System.out.println("Craft route checks passed");
 }
}
