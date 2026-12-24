package com.reclaimedmarket.alerts;
import java.nio.file.*;
import java.util.*;
import static com.reclaimedmarket.alerts.ProfitCoach.*;
public class SkillChecks {
 public static void main(String[] args)throws Exception{
    var dir=Files.createTempDirectory("skill");
    var core=new AlertsCore(null,dir.resolve("config"));
    var t=new BzTracker(dir.resolve("history"),System.currentTimeMillis());
    var file=dir.resolve("goal");
    var c=new ProfitCoach(file,t,core,null);
    var account=UUID.randomUUID();
    c.profiles.connect(account,c);
    var juju=CollectionBook.need("JUJU_SHORTBOW","Juju Shortbow");
    assert SkillAccess.slayer(juju.key());
    assert !SkillAccess.slayer("craft/BAYOU_WATER_ORB");
    c.toggle(juju);c.toggle(BAZAAR);
    c.setLevel("Gemstone",7);
    c.profiles.select("Apple",true,c);
    assert c.confirmed.contains(juju.key())&&c.levels.size()==1;
    var pet=new Access("kat/PET;RABBIT;MYTHIC;L1/Legendary/Mythic","Rabbit","test");
    c.toggle(pet);
    assert SkillAccess.read("Your Skills","Taming XXV")==25;
    assert SkillAccess.read("My Skills","Taming 25")==25;
    assert SkillAccess.read("Your Skills","Taming 61")==-1;
    assert SkillAccess.read("Auction House","Taming 25")==-1;
    c.taming(24);assert !CollectionBook.available(pet,c);
    c.taming(25);assert CollectionBook.available(pet,c);
    c=new ProfitCoach(file,t,core,null);
    c.profiles.connect(account,c);c.profiles.select("apple",true,c);
    assert c.taming==25&&c.confirmed.equals(Set.of(juju.key(),BAZAAR.key(),pet.key()))&&CollectionBook.available(pet,c);
    c.profiles.select("lemon",true,c);
    assert c.taming==-1&&c.confirmed.isEmpty();
    c.profiles.select("apple",true,c);c.toggle(juju);
    c.profiles.connect(null,c);c.profiles.connect(account,c);c.profiles.select("apple",true,c);
    assert !c.confirmed.contains(juju.key());
    System.out.println("Slayer confirmations, undo, profile isolation and Taming checks passed");
 }
}
