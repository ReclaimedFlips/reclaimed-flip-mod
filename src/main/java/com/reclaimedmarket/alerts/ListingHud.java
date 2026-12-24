package com.reclaimedmarket.alerts;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Reads the current Hypixel menu and displays a quote beside it. */
final class ListingHud {
    private static final int MENU_WIDTH = 176;
    private static final int REFRESH_MS = 15_000;
    private static final int SIGN_TRANSITION_MS = 5_000;

    private record Item(String name, String attributes, String uuid, int count) {}
    private record Context(boolean auction, Item item, double orderCost, double quantity) {}
    private record Quote(Context context, JsonObject data,long started) {}

    private final AlertsCore core;
    private final BzHud hud;
    private final AuctionPurchases purchases = new AuctionPurchases();
    private UUID quotePlayer;
    private Screen lastPurchaseScreen;
    private Item bazaarProduct;
    private Item auctionItem;
    private Item flippedItem;
    private double flippedCost = Double.NaN;
    private Context context;
    private Context previous;
    private Quote quote;
    private boolean pending;
    private long nextRequest;
    private long lastContainer;
    private Screen previousScreen;
    private int ticks;

    ListingHud(AlertsCore core, BzHud hud) {
        this.core = core;
        this.hud = hud;
    }

    void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof ContainerScreen || screen instanceof AbstractSignEditScreen)
                ScreenEvents.afterExtract(screen).register((current, graphics, x, y, delta) -> draw(current, graphics));
            if (screen instanceof ContainerScreen menu && orders(title(menu)))
                ScreenMouseEvents.beforeMouseClick(screen).register((current, event) -> selectOrder(menu, event.x(), event.y()));
        });
    }

    private long orderRead;
    private List<OrderWatch.Order> lastOrders;
    private void scanOrders(Screen screen){
        if(hud.coach.orders.connection==null||!(screen instanceof ContainerScreen menu)||!title(menu).equalsIgnoreCase("Your Bazaar Orders")){
            lastOrders=null;
            return;
        }
        long now=System.currentTimeMillis();
        if(now<orderRead)return;
        orderRead=now+500;
        var found=new ArrayList<OrderWatch.Order>();
        boolean empty=false;
        for(int i=0;i<menu.getMenu().getRowCount()*9;i++){
            var stack=menu.getMenu().getSlot(i).getItem();
            if(stack.isEmpty())continue;
            String title=name(stack);
            if(title.startsWith("BUY ")||title.startsWith("SELL "))empty=true;
            if(title.equalsIgnoreCase("No orders")||title.equalsIgnoreCase("No active orders"))empty=true;
            var order=OrderWatch.parse(title,lore(stack));
            if(order!=null)found.add(order);
        }
        if((empty||!found.isEmpty())&&found.equals(lastOrders))hud.coach.orders.scan(found,now);
        lastOrders=found;
    }

    private long nextSkillCheck;
    private void readSkills(Screen screen,long now){
        if(!hud.coach.goal.enabled||now<nextSkillCheck||!(screen instanceof ContainerScreen menu))return;
        nextSkillCheck=now+350;
        String title=title(menu).strip();
        if(!title.toLowerCase(java.util.Locale.ROOT).endsWith("skills"))return;
        for(int i=0;i<menu.getMenu().getRowCount()*9;i++){
            int n=SkillAccess.read(title,name(menu.getMenu().getSlot(i).getItem()));
            if(n>=0){hud.coach.taming(n);return;}
        }
    }
    private Screen slayerScreen;
    private String slayerText="";
    private boolean slayerOk;
    private long nextSlayerRead;
    private void readMaddox(Screen screen,long now){
        if(screen!=slayerScreen){slayerScreen=screen;slayerText="";nextSlayerRead=0;}
        if(!(screen instanceof ContainerScreen menu)||now<nextSlayerRead)return;
        nextSlayerRead=now+350;
        slayerText="";
        String header=title(menu);
        boolean rewards=Maddox.menu(header);
        String lower=header.toLowerCase(java.util.Locale.ROOT);
        if(!rewards&&!lower.matches(".*(slayer|revenant horror|tarantula broodfather|sven packmaster|voidgloom seraph|inferno demonlord|riftstalker bloodfiend|maddox).*"))return;
        var found=new java.util.HashSet<String>();
        Maddox.Progress progress=null;
        for(int i=0;i<menu.getMenu().getRowCount()*9;i++){
            var stack=menu.getMenu().getSlot(i).getItem();
            if(stack.isEmpty())continue;
            String text=name(stack);
            var lines=lore(stack);
            if(rewards)found.addAll(Maddox.rewards(header,text,lines));
            else if(progress==null)progress=Maddox.current(text,lines);
        }
        if(!rewards&&progress==null)return;
        hud.coach.recordSlayer(progress,found);
        var profile=hud.coach.profiles;
        String suffix=profile.drafting()?" · Draft saved":profile.active.isEmpty()?" · Session only":" · "+profile.active;
        slayerOk=progress!=null||!found.isEmpty();
        if(progress!=null)slayerText=progress.boss()+" Slayer "+progress.level()+" · Open rewards"+suffix;
        else slayerText=found.isEmpty()?"No claimed recipes read · Check Slayer recipes":"Slayer recipes read: "+found.size()+suffix;
        if(!profile.warning.isEmpty()){slayerOk=false;slayerText=profile.warning;}
    }
    private Screen collectionScreen;
    private final java.util.Set<String> storedLevels=new java.util.HashSet<>();
    private String collectionGroup="";
    private long nextCollectionRead;
    private void collections(Screen screen,long now){
        String group=hud.coach.goal.enabled&&screen instanceof ContainerScreen
            ?CollectionBook.category(title(screen).strip()):"";
        if(screen!=collectionScreen||!group.equals(collectionGroup)){
            collectionScreen=group.isEmpty()?null:screen;
            collectionGroup=group;
            storedLevels.clear();
            nextCollectionRead=0;
        }
        if(group.isEmpty()||now<nextCollectionRead||!(screen instanceof ContainerScreen menu))return;
        nextCollectionRead=now+400;
        var scanned=new java.util.HashMap<String,Integer>();
        for(int i=0;i<menu.getMenu().getRowCount()*9;i++){
            var stack=menu.getMenu().getSlot(i).getItem();
            if(stack.isEmpty())continue;
            var tier=CollectionBook.read(group,name(stack),lore(stack));
            if(tier==null)continue;
            scanned.put(tier.name(),tier.level());
        }
        hud.coach.setLevels(scanned);
        for(var entry:scanned.entrySet()){
            if(java.util.Objects.equals(hud.coach.levels.get(entry.getKey()),entry.getValue()))
                storedLevels.add(entry.getKey());
        }
    }
    private void collectionFeedback(Screen screen,GuiGraphicsExtractor graphics){
        if(screen==slayerScreen&&!slayerText.isEmpty()&&ItemTips.onHypixel()&&core.shared()&&screen instanceof ContainerScreen menu){
            scanBanner(menu,graphics,slayerText,slayerOk);
            return;
        }
        if(screen!=collectionScreen||collectionGroup.isEmpty()||!hud.coach.goal.enabled||
            !ItemTips.onHypixel()||!core.shared()||!(screen instanceof ContainerScreen menu))return;
        var font=Minecraft.getInstance().font;
        String text=CollectionBook.feedback(collectionGroup,storedLevels.size());
        var profiles=hud.coach.profiles;
        if(!storedLevels.isEmpty()&&profiles.connected())
            text=profiles.warning.isEmpty()?collectionGroup+" · Saved to "+(profiles.active.isEmpty()?"draft":profiles.active)+" ("+storedLevels.size()+")":profiles.warning;
        scanBanner(menu,graphics,text,!storedLevels.isEmpty());
    }
    private void scanBanner(ContainerScreen menu,GuiGraphicsExtractor graphics,String text,boolean ok){
        var font=Minecraft.getInstance().font;
        Screen screen=menu;
        if(font.width(text)>screen.width-16)text=font.plainSubstrByWidth(text,screen.width-16);
        int w=font.width(text)+12,x=(screen.width-w)/2;
        int y=Math.max(0,(screen.height-menuHeight(menu))/2-18);
        int color=!ok?0xffffcf68:0xff64efd5;
        graphics.fill(x,y,x+w,y+15,0xf40b1620);
        graphics.fill(x,y,x+2,y+15,color);
        graphics.text(font,text,x+6,y+3,color);
    }
    void tick(Minecraft client) {
        scanOrders(client.gui.screen());
        Screen screen = client.gui.screen();
        if (client.player == null || !core.shared() || !ItemTips.onHypixel()) {
            slayerScreen=null;slayerText="";
            collectionScreen=null;collectionGroup="";storedLevels.clear();
            quotePlayer = null;
            lastPurchaseScreen = null;
            purchases.cancel();
            forget();
            previousScreen = null;
            setContext(null);
            return;
        }
        long now = System.currentTimeMillis();
        readMaddox(screen,now);
        readSkills(screen,now);
        collections(screen,now);
        quotePlayer = client.player.getUUID();
        observePurchase(screen, now);
        if (!hud.part("listing")) {
            setContext(null);
            return;
        }
        boolean changed = screen != previousScreen;
        previousScreen = screen;
        if (!changed && ++ticks % 5 != 0) return;
        if (screen instanceof ContainerScreen menu) {
            if(changed&&hud.coach.goal.guided&&title(menu).equalsIgnoreCase("At what price are you selling?"))
                setContext(null);
            setContext(inspect(menu));
            previous = context;
            lastContainer = now;
        } else if (screen instanceof AbstractSignEditScreen) {
            if (changed) {
                setContext(now - lastContainer <= SIGN_TRANSITION_MS ? previous : null);
                previous = null;
            }
        } else {
            setContext(null);
            if (now - lastContainer > SIGN_TRANSITION_MS) forget();
        }
        if (!core.listingQuotes) { quote=null; return; }
        if (context == null || pending || now < nextRequest) return;
        Context requested = context;
        nextRequest = now + REFRESH_MS;
        pending = true;
        JsonObject request = JsonParser.parseString(requested.item().attributes()).getAsJsonObject();
        request.addProperty("market", requested.auction() ? "auction" : "bazaar");
        String key = hud.modKey();
        if (requested.auction()) {
            request.addProperty("quantity", requested.item().count());
            String uuid = requested.item().uuid();
            String fingerprint = AuctionPurchases.fingerprint(uuid);
            if (!fingerprint.isEmpty()) {
                request.addProperty("exclude_item", fingerprint);
                if (key.matches("[A-Za-z0-9_-]{16,80}")) {
                    request.addProperty("item_uuid", uuid);
                    request.addProperty("player", quotePlayer.toString());
                }
            }
        }
        Thread worker = new Thread(() -> {
            JsonObject data;
            try {
                data = core.listingQuote(request, requested.item().name(), key);
            } catch (Exception ex) {
                data = new JsonObject();
            }
            JsonObject result = data;
            client.execute(() -> {
                pending = false;
                if (requested == context)
                    quote = new Quote(requested, key.equals(hud.modKey()) ? result : new JsonObject(),now);
            });
        }, "reclaimed-listing-quote");
        worker.setDaemon(true);
        worker.start();
    }

    void onChat(String message) {
        var player = Minecraft.getInstance().player;
        if (player == null || !ItemTips.onHypixel()) return;
        var receipt = purchases.accept(player.getUUID(), message, System.currentTimeMillis());
        if (receipt != null) {
            hud.onAuctionPurchase(receipt);
            nextRequest = 0;
            hud.refreshAuction();
        }
    }

    private void observePurchase(Screen screen, long now) {
        boolean changed = screen != lastPurchaseScreen;
        lastPurchaseScreen = screen;
        if (!(screen instanceof ContainerScreen menu)) return;
        String name = title(menu);
        if (name.equalsIgnoreCase("Confirm Purchase")) {
            if (changed) purchases.confirm(quotePlayer, now);
            return;
        }
        if (!name.equalsIgnoreCase("BIN Auction View")) {
            if (changed) purchases.cancel();
            return;
        }
        if (menu.getMenu().getRowCount() * 9 <= 31) return;
        ItemStack button = menu.getMenu().getSlot(31).getItem();
        if (!name(button).equalsIgnoreCase("Buy Item Right Now")) return;
        ItemStack stack = menu.getMenu().getSlot(13).getItem();
        if (stack.isEmpty()) return;
        var custom = stack.get(DataComponents.CUSTOM_DATA);
        CompoundTag tag = custom == null ? new CompoundTag() : custom.copyTag();
        String uuid = tag.getCompound("ExtraAttributes").orElse(tag).getStringOr("uuid", "");
        double price = AuctionPurchases.viewPrice(lore(button));
        if (!Double.isFinite(price)) price = AuctionPurchases.viewPrice(lore(stack));
        purchases.view(quotePlayer, uuid, stack.getCount(), name(stack), price, now);
    }

    private void setContext(Context next) {
        if (java.util.Objects.equals(next, context)) return;
        context = next;
        quote = null;
        nextRequest = 0;
    }

    private void forget() {
        bazaarProduct = null;
        auctionItem = null;
        flippedItem = null;
        flippedCost = Double.NaN;
        previous = null;
    }

    private static String title(Screen screen) { return BzTracker.plain(screen.getTitle().getString()); }

    private static boolean orders(String title) {
        return title.equalsIgnoreCase("Your Bazaar Orders") || title.equalsIgnoreCase("Co-op Bazaar Orders");
    }

    private static List<String> lore(ItemStack stack) {
        var lore = stack.get(DataComponents.LORE);
        return lore == null ? List.of() : lore.lines().stream().map(Component::getString).map(BzTracker::plain).toList();
    }

    private static String name(ItemStack stack) { return BzTracker.plain(stack.getHoverName().getString()); }

    private static Item item(ItemStack stack, String name, boolean auction) {
        if (stack.isEmpty() || name.isBlank() || name.length() > 100) return null;
        var custom = stack.get(DataComponents.CUSTOM_DATA);
        CompoundTag tag = custom == null ? new CompoundTag() : custom.copyTag();
        CompoundTag attributes = tag.getCompound("ExtraAttributes").orElse(tag);
        String payload = ItemTips.tooltipData(tag, auction ? ItemTips.rarityOf(lore(stack)) : "");
        if (payload == null) {
            if (auction) return null;
            payload = "{\"attributes\":{}}";
        }
        if (auction && attributes.getStringOr("id", "").equals("PET")) {
            JsonObject request = JsonParser.parseString(payload).getAsJsonObject();
            JsonObject pet = petPricingFields(attributes.getStringOr("petInfo", ""));
            if (pet != null) request.add("pet", pet);
            payload = request.toString();
        }
        return new Item(ItemNames.display(name), payload, auction ? attributes.getStringOr("uuid", "") : "", stack.getCount());
    }

    private static JsonObject petPricingFields(String raw) {
        if (raw.isEmpty() || raw.length() > 4096) return null;
        try {
            JsonObject source = JsonParser.parseString(raw).getAsJsonObject();
            JsonObject pet = new JsonObject();
            for (String field : List.of("type", "tier", "heldItem", "skin")) {
                var value = source.get(field);
                if (value == null || value.isJsonNull()) continue;
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()
                        || !value.getAsString().matches("[A-Z0-9_]{0,80}")) return null;
                pet.add(field, value);
            }
            for (String field : List.of("exp", "candyUsed")) {
                var value = source.get(field);
                if (value == null || value.isJsonNull()) continue;
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()
                        || !Double.isFinite(value.getAsDouble()) || value.getAsDouble() < 0) return null;
                pet.add(field, value);
            }
            return pet;
        } catch (com.google.gson.JsonParseException | IllegalStateException | NumberFormatException ignored) {
            return null;
        }
    }

    private void selectOrder(ContainerScreen screen, double mouseX, double mouseY) {
        if (!hud.part("listing") || !ItemTips.onHypixel()) return;
        flippedItem = null;
        flippedCost = Double.NaN;
        int left = (screen.width - MENU_WIDTH) / 2;
        int top = (screen.height - menuHeight(screen)) / 2;
        for (int slot = 0; slot < screen.getMenu().getRowCount() * 9; slot++) {
            var target = screen.getMenu().getSlot(slot);
            if (mouseX < left + target.x - 1 || mouseX >= left + target.x + 17
                    || mouseY < top + target.y - 1 || mouseY >= top + target.y + 17)
                continue;
            ItemStack stack = target.getItem();
            var buy = ListingPrices.buyOrder(name(stack), lore(stack));
            if (buy != null) {
                flippedItem = item(stack, buy.name(), false);
                flippedCost = buy.price();
            }
            return;
        }
    }

    private Context inspect(ContainerScreen menu) {
        String title = title(menu);
        int size = menu.getMenu().getRowCount() * 9;
        if (title.equalsIgnoreCase("Create BIN Auction") || title.equalsIgnoreCase("Create Auction")
                || title.equalsIgnoreCase("Confirm BIN Auction") || title.equalsIgnoreCase("Confirm Auction")) {
            bazaarProduct = null;
            flippedItem = null;
            if (title.regionMatches(true, 0, "Create", 0, 6)) {
                ItemStack stack = size > 13 ? menu.getMenu().getSlot(13).getItem() : ItemStack.EMPTY;
                auctionItem = item(stack, name(stack), true);
            }
            return auctionItem == null ? null : new Context(true, auctionItem, Double.NaN, auctionItem.count());
        }
        auctionItem = null;
        if (title.startsWith("Bazaar ➜")) {
            flippedItem = null;
            ItemStack product = size > 13 ? menu.getMenu().getSlot(13).getItem() : ItemStack.EMPTY;
            bazaarProduct = size > 13 && name(menu.getMenu().getSlot(10).getItem()).equalsIgnoreCase("Buy Instantly")
                    ? item(product, name(product), false) : null;
            return null;
        }
        if (orders(title)) {
            bazaarProduct = null;
            return null;
        }
        boolean flip = title.equalsIgnoreCase("Flip Order") || title.equalsIgnoreCase("Order options");
        boolean sell = title.equalsIgnoreCase("At what price are you selling?") || title.equalsIgnoreCase("Confirm Sell Offer")
                || title.equalsIgnoreCase("How many do you want to sell?") || title.equalsIgnoreCase("Create Sell Offer");
        if (flip || sell) {
            Item product = flippedItem == null ? bazaarProduct : flippedItem;
            if (product == null || (flip && flippedItem == null)) return null;
            double quantity = Double.NaN;
            if (title.equalsIgnoreCase("Confirm Sell Offer")) {
                for (int slot = 0; slot < size && Double.isNaN(quantity); slot++)
                    quantity = ListingPrices.quantity(lore(menu.getMenu().getSlot(slot).getItem()));
            }
            return new Context(false, product, flippedItem == null ? Double.NaN : flippedCost, quantity);
        }
        forget();
        return null;
    }

    private static int menuHeight(ContainerScreen menu) { return 114 + menu.getMenu().getRowCount() * 18; }

    private static double amount(JsonObject data, String key) {
        return data.has(key) && !data.get(key).isJsonNull() ? data.get(key).getAsDouble() : Double.NaN;
    }

    private static String coins(double amount) {
        return new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.US)).format(amount);
    }

    private List<String> lines() {
        var lines = new ArrayList<String>();
        lines.add(context.auction() ? "Auction listing · " + context.item().name() : "Bazaar sell offer · " + context.item().name());
        JsonObject data = quote == null ? new JsonObject() : quote.data();
        if (context.auction()) {
            double paid = amount(data, "paid"), bin = amount(data, "bin");
            if (!Double.isFinite(paid) && quotePlayer != null) {
                paid = purchases.paid(quotePlayer, context.item().uuid(), context.item().count(), System.currentTimeMillis());
            }
            if ((!data.has("bin_excludes_item") || !data.get("bin_excludes_item").getAsBoolean())
                    && Double.isFinite(paid) && Double.isFinite(bin)
                    && Math.abs(bin * context.quantity() - paid) <= .01) {
                bin = Double.NaN;
            }
            lines.add(Double.isFinite(paid) ? "Paid: " + coins(paid) : "Paid: untracked");
            String missingBin = data.has("pet_no_match") ? "No matching pet BIN found"
                    : data.has("pet_details_missing") ? "Pet details unavailable" : "Matching BIN unavailable";
            lines.add(Double.isFinite(bin) ? "Matching BIN: " + coins(bin) + (context.quantity() > 1 ? " / item" : "")
                    : quote == null ? "Checking matching BIN…" : missingBin);
            if(Double.isFinite(paid)&&paid>0){
                long floor=SmartTools.breakEven(paid);
                if(floor>0)lines.add("Break-even ~"+String.format("%,d",floor));
                double target=Math.floor(bin*context.quantity())-1;
                if(Double.isFinite(target)&&target>0){
                    double profit=SmartTools.net(target)-paid;
                    lines.add((profit<0?"Loss at ":"Target ")+coins(target)+" · "+BzHud.coins(profit));
                }
                lines.add("Std. fees, excludes duration");
            }
            return lines;
        }
        double paid = context.orderCost(), quantity = context.quantity();
        if (!Double.isFinite(paid) && hud.matchPurchases()) {
            paid = hud.tracker.trackedUnitCost(context.item().name(), Double.isFinite(quantity) ? quantity : 1);
        }
        String costLabel = Double.isFinite(context.orderCost()) ? "Order paid: " : Double.isFinite(quantity) ? "Tracked cost: " : "Next tracked unit: ";
        lines.add(costLabel + (Double.isFinite(paid) ? coins(paid) + " / item" : "untracked"));
        double offer = amount(data, "offer");
        if (!Double.isFinite(offer)) {
            lines.add(quote == null ? "Checking Bazaar price…" : "Bazaar quote unavailable");
            return lines;
        }
        if(hud.coach.goal.guided){
            lines.add("Verify quantity and total after tax.");
            return lines;
        }
        lines.add("Top sell offer: " + coins(offer) + " / item");
        boolean known = Double.isFinite(quantity) || Double.isFinite(context.orderCost());
        var suggested = ListingPrices.suggest(amount(data, "bid"), offer, known ? paid : Double.NaN, amount(data, "tax"));
        if (Double.isFinite(suggested.target())) lines.add((known && Double.isFinite(paid) ? "Suggested sell: " : "Market sell target: ") + coins(suggested.target()) + " / item");
        else if (suggested.crossesBid()) lines.add("Spread too narrow to undercut");
        else if (suggested.belowCost()) lines.add("Break-even: " + coins(suggested.breakEven()) + " / item");
        if(Double.isFinite(suggested.breakEven())&&!suggested.belowCost())
            lines.add("Break-even: "+String.format("%,.1f",suggested.breakEven()));
        if(Double.isFinite(suggested.target())&&known&&Double.isFinite(paid))
            lines.add("Est. net / item: "+BzHud.coins(suggested.target()*(1-amount(data,"tax"))-paid));
        return lines;
    }

    // Called only after the vanilla screen has drawn. Never handles an input event.
    private boolean guide(ContainerScreen menu,GuiGraphicsExtractor g){
        if(!hud.coach.goal.guided||!hud.coach.goal.enabled||context.auction()||
           !title(menu).equalsIgnoreCase("At what price are you selling?")||
           !ItemTips.onHypixel()||!core.shared())return false;
        var font=Minecraft.getInstance().font;
        String item=context.item().name();
        var batch=hud.coach.guide.batches.get(ItemNames.key(item));
        if(batch==null||batch.ready()<=0||flippedItem!=null||!hud.matchPurchases()||!hud.trackOn())return false;
        int left=(menu.width-MENU_WIDTH)/2,top=(menu.height-menuHeight(menu))/2;
        int slot=-1;
        double visible=Double.NaN;
        for(int i=0;i<menu.getMenu().getRowCount()*9;i++){
            var stack=menu.getMenu().getSlot(i).getItem();
            if(!SellGuide.OPTION.matcher(name(stack)).matches())continue;
            if(slot!=-1){slot=-1;visible=Double.NaN;break;}
            slot=i;visible=SellGuide.visiblePrice(lore(stack));
        }
        var advice=new SellGuide.Advice(false,false,"Check menu price");
        int qty=batch.ready();
        double paid=hud.tracker.trackedUnitCost(item,qty);
        if(!Double.isFinite(paid)||Math.abs(paid-batch.unit)>.011)
            advice=new SellGuide.Advice(false,false,"Verify cost");
        else if(slot>=0&&Double.isFinite(visible)&&quote!=null&&core.listingQuotes){
            try{
                var data=quote.data();
                advice=SellGuide.evaluate(qty,paid,visible,amount(data,"bid"),amount(data,"offer"),
                    amount(data,"tax"),System.currentTimeMillis()-quote.started());
            }catch(RuntimeException ignored){ /* Malformed quotes never light a slot. */ }
        }else if(slot>=0&&Double.isFinite(visible))advice=new SellGuide.Advice(false,false,"Check quote");
        int color=advice.green()?0xff65ffbd:advice.loss()?0xffff7979:0xffffcf68;
        int side=left+MENU_WIDTH+4,space=menu.width-side-3;
        String[] text={"SELL GUIDE",item,batch.collected+"/"+batch.total+" claimed",
            (batch.total-batch.collected)+" unclaimed",qty+" to review",advice.text(),
            advice.green()?"Best Offer -0.1":advice.loss()?"Risk of loss":"No suggestion","Verify total"};
        int width=Math.min(space,160);
        boolean readable;
        if(width<108){
            String line=qty+"x "+item+" · "+advice.text()+" · Verify total";
            readable=top>=17&&font.width(line)<=menu.width-16;
            if(top>=17){
                g.fill(3,top-16,menu.width-3,top-2,0xff0b1620);
                g.text(font,font.plainSubstrByWidth(line,menu.width-16),8,top-13,color);
            }else{
                // Use the side margin when there is no room above the chest.
                String[] compact={"Guide",qty+"x",advice.loss()?"Wait":advice.green()?"Check":"Refresh","Verify","total"};
                for(int i=0;i<compact.length;i++)
                    g.text(font,font.plainSubstrByWidth(compact[i],Math.max(0,space)),side,10+i*11,color);
            }
        }else{
            int y=Math.max(3,top);
            g.fill(side,y,side+width,y+99,0xfa0b1620);
            g.fill(side,y,side+width,y+2,color);
            readable=true;
            for(int i=0;i<text.length;i++){
                if(font.width(text[i])>width-8)readable=false;
                g.text(font,font.plainSubstrByWidth(text[i],width-8),side+4,y+6+11*i,i==0||i==5||i==6?color:0xffedfaff);
            }
        }
        if(advice.green()&&slot>=0&&readable){
            var target=menu.getMenu().getSlot(slot);
            int x=left+target.x,sy=top+target.y;
            g.outline(x-2,sy-2,20,20,color);
            g.outline(x-1,sy-1,18,18,color);
        }
        return true;
    }

    private void draw(Screen screen, GuiGraphicsExtractor graphics) {
        collectionFeedback(screen,graphics);
        if (context == null || screen != previousScreen || !hud.part("listing")) return;
        if (quote != null && quote.context() != context) return;
        var font = Minecraft.getInstance().font;
        if(screen instanceof ContainerScreen menu&&guide(menu,graphics))return;
        List<String> lines = lines();
        int width = lines.stream().mapToInt(font::width).max().orElse(0) + 12;
        int height = lines.size() * 11 + 8;
        int x = 5, y = 5;
        if (screen instanceof ContainerScreen menu) {
            int left = (screen.width - MENU_WIDTH) / 2;
            int top = (screen.height - menuHeight(menu)) / 2;
            int side = screen.width - (left + MENU_WIDTH + 10);
            if (side >= width || (top < height + 6 && side >= 120)) {
                x = left + MENU_WIDTH + 5;
                y = Math.max(4, top);
                width = Math.min(width, side);
            } else {
                width = Math.min(width, screen.width - 10);
                x = (screen.width - width) / 2;
                y = Math.max(4, top - height - 3);
            }
        } else width = Math.min(width, screen.width - 10);
        graphics.fill(x, y, x + width, y + height, 0xE6061E22);
        for (int i = 0; i < lines.size(); i++)
            graphics.text(font, font.plainSubstrByWidth(lines.get(i), width - 12), x + 6, y + 4 + 11 * i, i == 0 ? 0xFFF0B93A : 0xFFEDEDED);
    }
}
