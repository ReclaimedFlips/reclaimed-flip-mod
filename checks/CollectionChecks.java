package com.reclaimedmarket.alerts;
import java.nio.file.*;
import java.util.*;
import static com.reclaimedmarket.alerts.ProfitCoach.*;

public class CollectionChecks {
    static Pick pick(Access... needs){
        return new Pick(1,"EXAMPLE","Example",OFFER_NAME,1,1800000,280000,99,Long.MAX_VALUE,0,"",List.of(),List.of(needs));
    }
    public static void main(String[] args)throws Exception{
        assert CollectionBook.feedback("Fishing",0).contains("Unlocks")&&!CollectionBook.feedback("Fishing",0).contains("stored");
        assert CollectionBook.feedback("Fishing",1).equals("Fishing · 1 level stored this session");
        assert CollectionBook.feedback("Fishing",7).equals("Fishing · 7 levels stored this session");
        var tmp=Files.createTempDirectory("collections");
        var now=System.currentTimeMillis();
        var c=new ProfitCoach(tmp.resolve("g"),new BzTracker(tmp.resolve("t"),now),new AlertsCore(null,tmp.resolve("cfg")),null);
        c.start(1e6,2e7,2,0,OFFER,true);
        var free=CollectionBook.need("PRECURSOR_APPARATUS","Precursor Apparatus");
        var sponge=CollectionBook.need("ENCHANTED_SPONGE","Enchanted Sponge");
        var wet=CollectionBook.need("ENCHANTED_WET_SPONGE","Enchanted Wet Sponge");
        assert CollectionBook.path(sponge.label()).equals("Fishing > Sponge");
        assert sponge.note().equals("Sponge III")&&wet.note().equals("Sponge VII");
        assert !CollectionBook.manualRecipe("craft/ENCHANTED_SPONGE");
        assert !CollectionBook.manualRecipe("craft/ENCHANTED_WET_SPONGE");
        assert !CollectionBook.manualRecipe("craft/BOWL");
        assert CollectionBook.manualRecipe("craft/UNKNOWN");
        var other=CollectionBook.need("UNKNOWN","Unknown");
        assert !pick(free).allowed(c);
        c.toggle(BAZAAR);
        var wood=CollectionBook.need("WOOD","Oak Planks");
        var bowl=CollectionBook.need("BOWL","Bowl");
        var melon=CollectionBook.need("MELON_BLOCK","Melon");
        c.pool=List.of(pick(wood,bowl),pick(melon));
        assert pick(wood,bowl,melon).allowed(c);
        assert !c.accessList(now).contains(CollectionBook.OTHER);
        assert !pick(wood,bowl,CollectionBook.need("SMALL_FISH_BOWL","Small Fish Bowl")).allowed(c);
        assert !pick(melon,CollectionBook.need("ENCHANTED_MELON_BLOCK","Enchanted Melon")).allowed(c);
        assert !pick(CollectionBook.need("UNKNOWN","Oak Planks")).allowed(c);
        assert pick(free).allowed(c)&&!pick(other).allowed(c);
        assert !pick(sponge).allowed(c)&&!pick().allowed(c);
        assert CollectionBook.read("Mining","Sponge VII",List.of())==null;
        assert CollectionBook.read("Fishing","Sponge VII",List.of("Progress to Level IV: 35%"))==null;
        assert CollectionBook.read("Fishing","Sponge",List.of())==null;
        assert CollectionBook.read("Fishing","Sponge",List.of("Progress to Level IV: 35%")).level()==3;
        var t=CollectionBook.read(CollectionBook.category("Fishing Collection"),"Sponge VII",List.of());
        c.setLevel("Sponge",3);assert pick(sponge).allowed(c)&&!pick(sponge,wet).allowed(c);
        c.setLevel(t.name(),t.level());assert pick(sponge,wet).allowed(c);
        assert !pick(sponge,other).allowed(c);
        c.pool=List.of(pick(free),pick(sponge),pick(wet),pick(other));
        assert c.accessList(now).equals(List.of(BAZAAR,CollectionBook.LEVELS,CollectionBook.OTHER));
        c.clearAccess();c.toggle(BAZAAR);assert !pick(sponge).allowed(c);
        System.out.println("Collection checks passed: "+CollectionBook.recipes.size()+" mapped recipes");
    }
}
