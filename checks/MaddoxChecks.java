package com.reclaimedmarket.alerts;
import java.util.*;
import java.nio.file.*;
public class MaddoxChecks {
 public static void main(String[] args)throws Exception{
    var current=Maddox.current("Boss Leveling Rewards",List.of("Zombie Slayer LVL","1. Kill boss to get XP","2. Gain LVL from XP","3. Unlock rewards per LVL","Current LVL: 5","Zombie Slayer XP to LVL 6:","5,140/20k","Click to view levels!"));
    assert current!=null&&current.boss().equals("zombie")&&current.level()==5;
    assert Maddox.current("Boss Leveling Rewards",List.of("Zombie Slayer LVL","Zombie Slayer XP to LVL 6:"))==null;
    for(String boss:Maddox.TYPES){
        assert Maddox.menu(boss+" Slayer LVL Rewards");
        assert Maddox.current("Boss Leveling Rewards",List.of(boss+" Slayer LVL","Current LVL: 2")).level()==2;
    }
    String title="Zombie Slayer LVL Rewards",name="Zombie Slayer LVL 1";
    var lore=List.of("Noob","","Rewards:"," +2❤ Health"," +1✯ Magic Find on Revenant Horror",
        " Wand of Healing Recipe"," +15 SkyBlock XP","","Right-Click to preview item!","Rewards claimed!",
        "Reclaimed Flip","Base craft cost (estimated): 249","Base craft cost (instant): 252");
    var preview=new ArrayList<>(lore);
    preview.remove("Rewards claimed!");
    assert Maddox.rewards(title,name,preview).isEmpty();
    var found=Maddox.rewards(title,name,lore);
    assert found.equals(Set.of("craft/WAND_OF_HEALING"));
    assert Maddox.rewards("Auction House",name,lore).isEmpty();
    for(String status:List.of("Locked","Click to claim!","Not claimed","")){
        assert Maddox.rewards(title,name,List.of("Wand of Healing Recipe",status)).isEmpty();
    }
    assert Maddox.rewards(title,name,List.of("Wand of Healing","Claimed")).isEmpty();
    var dir=Files.createTempDirectory("maddox");
    var core=new AlertsCore(null,dir.resolve("config"));
    var t=new BzTracker(dir.resolve("history"),System.currentTimeMillis());
    var c=new ProfitCoach(dir.resolve("goal"),t,core,null);
    var id=UUID.randomUUID();
    c.profiles.connect(id,c);c.profiles.select("Apple",true,c);
    c.recordSlayer(current,Set.of());assert c.confirmed.isEmpty();
    c.recordSlayer(null,found);c.recordSlayer(null,found);
    assert c.confirmed.equals(found);
    var need=CollectionBook.need("WAND_OF_HEALING","Wand of Healing");
    System.out.println("Detected "+found+"; Coach key "+need.key());
    assert CollectionBook.available(need,c);
    c.profiles.connect(null,c);c.profiles.connect(id,c);c.profiles.select("Apple",true,c);
    assert c.slayerLevels.get("zombie")==5&&c.confirmed.equals(found);
    c.profiles.select("Lime",true,c);
    assert c.slayerLevels.isEmpty()&&c.confirmed.isEmpty();
    System.out.println("Maddox level, claimed rewards and profile checks passed");
 }
}
