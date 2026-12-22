package com.reclaimedmarket.alerts;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.HashSet;
import java.util.Properties;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

/**
 * Everything the mod does that is not Minecraft: ask Reclaimed Flip (running on THIS PC) for new alerts, format them,
 * and pass the commands you type to it. It never talks to Hypixel or anyone else, and it only reads and displays.
 */
public final class AlertsCore {
    /** What the Minecraft side must be able to show. */
    public interface Output {
        boolean ready();                              // true while a world is loaded and messages can be shown
        void say(String text);                        // a plain info line in chat
        void alert(String title, String detail, String cmd, String hover); // a flip alert in chat (two lines). cmd and hover can be empty
        default void tone(double gain) {}
        void bar(String text);                        // a short line above the hotbar
    }

    static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    private static final Pattern AUCTION_COMMAND = Pattern.compile(
            "/viewauction (?:[0-9a-fA-F]{32}|[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12})");

    private static final Pattern MARKET_SEARCH = Pattern.compile("/(?:bz|ahs) [^\\p{C}\\p{Zl}\\p{Zp}§]{1,120}");

    public static final String DEFAULT_URL = "https://reclaimedflip.com";
    public String base = DEFAULT_URL;
    volatile boolean externalHistory,uuidTips,listingQuotes=true;
    public boolean chat = true, bar = true, tips = true;
    public int maxPerPoll = 3, pollSeconds = 1;
    /** "market" opens in game, "fill" fills chat, and "open" opens the website. */
    public volatile String click = "market";
    public boolean seenNotice = false;
    // Your own alert filters. They apply when the mod uses the shared server (reclaimedflip.com), whose settings nobody can change from here.
    public volatile boolean alertsOn = true, kBz = true, kCrb = true;
    public volatile boolean kAh, kCra, kBid;
    public double minProfit = 0, minAhProfit = 0, purse = 0; public int minConf = 0;   // purse: coins you can spend on one flip. Alerts stay off until it is set.
    private boolean warnedPurse = false;
    public volatile String localBlocks = "";                    // names to hide, separated by |

    private final Output out;
    private final Path configFile;
    private long since = -1;
    private boolean warnedDown = false, wasConnected = false;
    private int failStreak = 0;                 // checks that failed in a row
    private long lastWarnAt = 0;                // when the last "cannot reach" line was shown
    private volatile boolean running = false;
    private record FeedStatus(boolean reachable, boolean on, long age, long checkedAt, boolean ready, List<String[]> candidates) {}
    private volatile FeedStatus feedStatus = new FeedStatus(true, false, -1, 0, false, List.of());
    private final BinAlertActivity binActivity = new BinAlertActivity();
    private long nextStatusPoll;
    private long retryDelayMillis;
    private BzTracker tracker;

    void trackEstimates(BzTracker tracker) { this.tracker = tracker; }

    String alertStatus() {
        if (shared() && !purseSet()) return "Set your purse to start alerts.";
        if (shared() && !alertsOn) return "Alerts are off. Turn them on in Alerts.";
        FeedStatus feed = feedStatus;
        if (!feed.reachable()) return "Cannot reach the alert feed.";
        if (feed.checkedAt() == 0) return "Checking the alert feed…";
        if (!feed.on()) return "The server has paused alerts.";
        if (feed.age() == -2) return "Alerts on. This server does not report feed status.";
        if (!feed.ready() || feed.age() < 0) return "Alerts on. Waiting for Bazaar data.";
        if (feed.age() + Math.max(0, System.currentTimeMillis() - feed.checkedAt()) / 1000 >= 120)
            return "Bazaar prices are stale. Bazaar alerts are paused.";
        return feed.candidates().stream().anyMatch(f -> !shared() || passes(f))
                ? "Alerts on. Flips match your filters."
                : "Alerts on. No flips match your filters.";
    }

    public AlertsCore(Output out, Path configFile) {
        this.out = out; this.configFile = configFile; load();
    }

    // ---- config ----
    boolean tonesOn(){return sounds;}
    synchronized void toggleTones(){sounds=!sounds;save();}
    String bidWindow(){return !kBid?"Off":sniperSeconds==0?"All bids":sniperSeconds+"s";}
    synchronized void nextWindow(){
        sniperSeconds=!kBid?60:switch(sniperSeconds){case 60->90;case 90->180;case 180->0;default->-1;};
        kBid=sniperSeconds>=0;
        if(!kBid)sniperSeconds=0;
        save();
    }
    static List<String> check(JsonObject item){
        var lines=new ArrayList<String>();
        lines.add(item.get("name").getAsString()+" · base market risk check");
        long now=item.get("now").getAsLong();
        if(item.get("bazaar") instanceof JsonObject b){
            double bid=b.get("buy_order").getAsDouble(),ask=b.get("sell_offer").getAsDouble();
            long age=now-b.get("updated_at").getAsLong();
            if(age<0||age>=120000||bid<=0||ask<=0)return List.of("Missing or stale Bazaar market.");
            lines.add("Bid "+shortNum(bid)+" · ask "+shortNum(ask)+" · "+age/1000+"s old");
            if(ask>bid*1.3)lines.add("Warning · spread above 30%. Check depth.");
            if(Math.min(b.get("buy_week").getAsDouble(),b.get("sell_week").getAsDouble())<1000)
                lines.add("Warning · fewer than 1k units on one side this week.");
            var prices=new ArrayList<Double>();
            for(var e:b.getAsJsonArray("points")){
                var point=e.getAsJsonObject();
                double price=point.get("sell").getAsDouble();
                if(price>0&&point.get("ts").getAsLong()<now-600000)prices.add(price);
            }
            prices.sort(Double::compare);
            if(prices.size()<5)lines.add("Limited price history.");
            else{
                double median=prices.get(prices.size()/2);
                lines.add("Earlier ask median "+shortNum(median)+" · "+prices.size()+" samples");
                if(ask>median*1.3)lines.add("Warning · ask over 30% above recent median.");
            }
        }else if(item.get("auction") instanceof JsonObject a){
            int sales=a.get("sold_24h").getAsInt(),listings=a.get("listings").getAsInt();
            lines.add(sales+" sales in 24h · "+listings+" listings · check variants");
            if(sales<5||listings<2)lines.add("Warning · thin market.");
            if(!a.has("updated_at")||a.get("updated_at").isJsonNull()||now-a.get("updated_at").getAsLong()>=300000)
                lines.add("Warning · stale or missing listing data.");
            else if(!a.getAsJsonArray("lowest").isEmpty() && a.get("recent_median") instanceof com.google.gson.JsonPrimitive median){
                double bin=a.getAsJsonArray("lowest").get(0).getAsDouble();
                lines.add("BIN "+shortNum(bin)+" · recent median "+shortNum(median.getAsDouble()));
                if(bin>median.getAsDouble()*1.3)lines.add("Warning · BIN over 30% above median.");
            }
            if(a.get("pricing_warning") instanceof com.google.gson.JsonPrimitive warn)lines.add(warn.getAsString());
        }else lines.add("No supported market data.");
        lines.add("Signals only. They cannot rule out manipulation.");
        return lines;
    }
    private volatile int sniperSeconds;
    private volatile boolean sounds;
    private final java.util.concurrent.CopyOnWriteArrayList<SmartTools.Watch> watches=new java.util.concurrent.CopyOnWriteArrayList<>();
    private final java.util.Set<SmartTools.Watch> fired=java.util.concurrent.ConcurrentHashMap.newKeySet();

    private JsonObject detail(String id)throws Exception {
        return JsonParser.parseString(get("/api/items/detail?id="+java.net.URLEncoder.encode(id,StandardCharsets.UTF_8))).getAsJsonObject();
    }
    List<String> smart(String args,java.util.Map<String,Integer> stock) throws Exception {
        String[] fields=args.split(" +",2);
        String cmd=fields[0].toLowerCase(Locale.ROOT), arg=fields.length==1?"":fields[1].trim();
        if(cmd.equals("tools"))return List.of("Reclaimed Flip · /rm commands",
            "goal · check <item> · craft <item> · portfolio [page] · history",
            "sniper 90 (seconds) or off · sounds on/off",
            "watch below 20k Absolute Ender Pearl · watch above 25k Absolute Ender Pearl",
            "watch · unwatch <number> · diagnostics");
        if(cmd.equals("sounds")){
            if(!arg.matches("on|off"))return List.of("Use /rm sounds on or off.");
            sounds=arg.equals("on");save();return List.of("Profit tones "+arg);
        }
        if(cmd.equals("sniper")){
            if(!shared())return List.of("Bid alerts require the shared feed.");
            if(arg.equals("off")){kBid=false;sniperSeconds=0;save();return List.of("Bid alerts off.");}
            if(!arg.matches("[0-9]{2,3}")||Integer.parseInt(arg)<30||Integer.parseInt(arg)>600)
                return List.of("Use /rm sniper 30–600 seconds or off. Current window: "+sniperSeconds+"s.");
            sniperSeconds=Integer.parseInt(arg);kBid=true;save();
            return List.of("Bid alerts · final "+sniperSeconds+"s. Set /rm purse and turn alerts on. Bids are manual.");
        }
        if(cmd.equals("craft")||cmd.equals("check")){
            if(arg.isBlank())return List.of("Use /rm "+cmd+" Greater Backpack");
            var exact=exactCraftItems(arg,"both");
            if(exact.isEmpty())exact=exactCraftItems(arg,"catalog");
            if(exact.size()!=1)return List.of("Use one exact item name. Try /rm find "+arg);
            var item=detail(exact.getFirst()[0]);
            if(cmd.equals("craft"))return SmartTools.plan(item,stock);
            var result=new ArrayList<>(check(item));
            if(tracker!=null && item.get("bazaar") instanceof JsonObject b && item.has("tax_pct")){
                long age=item.get("now").getAsLong()-b.get("updated_at").getAsLong();
                if(age>=0 && age<120000){
                    double net=b.get("buy_order").getAsDouble()*(1-item.get("tax_pct").getAsDouble()/100);
                    String mark=tracker.mark(item.get("name").getAsString(),net);
                    if(!mark.isEmpty())result.add(mark);
                }
            }
            return result;
        }
        if(cmd.equals("unwatch")){
            synchronized(this){
                int n=arg.matches("[1-5]")?Integer.parseInt(arg):0;
                if(n==0||n>watches.size())return List.of("Use /rm watch to find the number.");
                var old=watches.remove(n-1);fired.remove(old);save();return List.of("Removed "+old.label());
            }
        }
        if(arg.isBlank()){
            var rows=new ArrayList<String>();
            for(var w:watches)rows.add((rows.size()+1)+". "+w.label());
            rows.add("/rm watch below 20k Absolute Ender Pearl · above uses instant sell, below uses instant buy.");
            return rows;
        }
        String[] spec=arg.split(" +",3);
        if(spec.length!=3||!spec[0].matches("above|below")||!spec[1].matches("[0-9]+([.][0-9]+)?[kKmMbB]?"))
            return List.of("Use /rm watch above 25k Absolute Ender Pearl");
        double limit=parseCoins(spec[1]);
        if(!(limit>0&&limit<=1e12))return List.of("Invalid price.");
        var matches=exactCraftItems(spec[2],"bazaar");
        if(matches.size()!=1)return List.of("Use the exact Bazaar item name.");
        var m=matches.getFirst();
        var w=new SmartTools.Watch(m[0],m[1],spec[0].equals("below"),limit);
        synchronized(this){
            if(watches.size()>=5)return List.of("Five watches active. Remove one with /rm unwatch <number>.");
            watches.addIfAbsent(w);save();
        }
        return List.of("Watching "+w.label()+" while Hypixel alerts are on.");
    }

    void startWatches(java.util.function.BooleanSupplier online){
        Thread worker=new Thread(()->{
            while(running){
                long delay=60000;
                for(var watch:watches){
                    if(!alertsOn||!out.ready()||!online.getAsBoolean())break;
                    try{
                        double price=watch.quote(detail(watch.id()));
                        if(!Double.isFinite(price)||price<=0)continue;
                        if(!watch.hit(price)){fired.remove(watch);continue;}
                        if(watches.contains(watch)&&alertsOn&&out.ready()&&online.getAsBoolean()&&(chat||bar)&&fired.add(watch)){
                            String msg=watch.label()+" · now "+String.format(Locale.ROOT,"%,.1f",price);
                            if(chat)out.say(msg);if(bar)out.bar(msg);
                            if(sounds)out.tone(0);
                        }
                    }catch(RateLimited e){delay=Math.max(delay,e.delayMillis);break;}
                    catch(Exception ignored){}
                }
                try{Thread.sleep(delay);}catch(InterruptedException done){return;}
            }
        },"reclaimed-watch");
        worker.setDaemon(true);worker.start();
    }

    private void load() {
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(configFile)) { p.load(in); } catch (IOException ignored) { }
        base = p.getProperty("url", base).replaceAll("/+$", "");
        // Before config version 3 the default was the app on this PC. Anyone who never changed it now moves to the shared server.
        if (!"3".equals(p.getProperty("configVersion")) && base.equals("http://127.0.0.1:8765")) base = DEFAULT_URL;
        chat = Boolean.parseBoolean(p.getProperty("chat", "true"));
        bar = Boolean.parseBoolean(p.getProperty("bar", "true"));
        uuidTips=Boolean.parseBoolean(p.getProperty("uuidTips","false"));
        externalHistory=Boolean.parseBoolean(p.getProperty("skyCoflHistory","false"));
        listingQuotes=Boolean.parseBoolean(p.getProperty("listingQuotes","true"));
        tips = Boolean.parseBoolean(p.getProperty("tips", "true"));
        maxPerPoll = clamp(p.getProperty("maxPerPoll", "3"), 1, 10, 3);
        pollSeconds = clamp(p.getProperty("pollSeconds", "1"), 1, 60, 1);
        if (shared() && !p.containsKey("fastAlertDefaults")
                && (pollSeconds == 2 || p.getProperty("configVersion") == null && pollSeconds == 5)) pollSeconds = 1;
        String c = p.getProperty("click", "market").trim().toLowerCase(Locale.ROOT);
        click = clickMode(c);
        seenNotice = Boolean.parseBoolean(p.getProperty("seenNotice", "false"));
        alertsOn = Boolean.parseBoolean(p.getProperty("alertsOn", "true"));
        kBz = Boolean.parseBoolean(p.getProperty("kBz", "true"));
        kCrb = Boolean.parseBoolean(p.getProperty("kCrb", "true"));
        // Older shared-server configs saved true even before users could receive Auction House alerts.
        boolean auctionDefaultsApplied = Boolean.parseBoolean(p.getProperty("auctionDefaultsApplied", "false"));
        kAh = auctionDefaultsApplied && Boolean.parseBoolean(p.getProperty("kAh", "false"));
        kCra = auctionDefaultsApplied && Boolean.parseBoolean(p.getProperty("kCra", "false"));
        sounds=Boolean.parseBoolean(p.getProperty("tones","false"));
        sniperSeconds=clamp(p.getProperty("sniperSeconds","0"),0,600,0);
        try{
            var array=new com.google.gson.Gson().fromJson(p.getProperty("watches","[]"),SmartTools.Watch[].class);
            if(array!=null)for(var w:array)if(w!=null&&w.id()!=null&&w.name()!=null&&w.limit()>0&&watches.size()<5)watches.addIfAbsent(w);
        }catch(RuntimeException ignored){}
        kBid = Boolean.parseBoolean(p.getProperty("kBid", "false"));
        minProfit = p.containsKey("profitUnit") ? parseDouble(p.getProperty("minProfit", "0"), 0) : 0;   // an older config held a whole-batch amount: start again from Any
        minAhProfit = parseDouble(p.getProperty("minAhProfit", "0"), 0);
        minConf = clamp(p.getProperty("minConf", "0"), 0, 100, 0); purse = parseDouble(p.getProperty("purse", "0"), 0); localBlocks = p.getProperty("blocks", "");
        save();
    }

    private static int clamp(String s, int lo, int hi, int def) {
        try { return Math.max(lo, Math.min(hi, Integer.parseInt(s.trim()))); } catch (NumberFormatException e) { return def; }
    }

    synchronized void save() {
        Properties p = new Properties();
        p.setProperty("uuidTips",String.valueOf(uuidTips));
        p.setProperty("skyCoflHistory",String.valueOf(externalHistory));
        p.setProperty("listingQuotes",String.valueOf(listingQuotes));
        p.setProperty("url", base); p.setProperty("chat", String.valueOf(chat)); p.setProperty("bar", String.valueOf(bar)); p.setProperty("tips", String.valueOf(tips));
        p.setProperty("maxPerPoll", String.valueOf(maxPerPoll)); p.setProperty("pollSeconds", String.valueOf(pollSeconds));
        p.setProperty("click", click); p.setProperty("seenNotice", String.valueOf(seenNotice)); p.setProperty("alertsOn", String.valueOf(alertsOn)); p.setProperty("kBz", String.valueOf(kBz)); p.setProperty("kAh", String.valueOf(kAh)); p.setProperty("kCrb", String.valueOf(kCrb)); p.setProperty("kCra", String.valueOf(kCra));
        p.setProperty("profitUnit", "2"); p.setProperty("minProfit", String.valueOf(minProfit)); p.setProperty("minAhProfit", String.valueOf(minAhProfit)); p.setProperty("minConf", String.valueOf(minConf)); p.setProperty("purse", String.valueOf(purse)); p.setProperty("blocks", localBlocks);
        p.setProperty("configVersion", "3");
        if (shared()) p.setProperty("fastAlertDefaults", "true");
        p.setProperty("auctionDefaultsApplied", "true");
        p.setProperty("tones",Boolean.toString(sounds));
        p.setProperty("sniperSeconds",Integer.toString(sniperSeconds));
        p.setProperty("watches",new com.google.gson.Gson().toJson(watches));
        p.setProperty("kBid", String.valueOf(kBid));
        try (OutputStream o = Files.newOutputStream(configFile)) { p.store(o, "Reclaimed Flip Alerts. url is where prices come from: https://reclaimedflip.com by default, or http://127.0.0.1:8765 for Reclaimed Flip running on this PC."); } catch (IOException ignored) { }
    }

    public synchronized void setClick(String mode) {
        click = clickMode(mode);
        save();
    }

    private static String clickMode(String mode) {
        return switch (mode) {
            case "fill", "open" -> mode;
            default -> "market";
        };
    }

    public static String clickLabel(String mode) {
        return switch (mode) {
            case "fill" -> "Fill command";
            case "open" -> "Open page";
            default -> "Click to open";
        };
    }

    // ---- your own filters (shared server) ----
    public boolean shared() { return base.equals(DEFAULT_URL); }

    private enum BinOutcome {
        SHOWN, TYPE_OFF, MIN_PROFIT, CONFIDENCE, PURSE, BLOCKED, PAUSED, DISPLAY_OFF, DISPLAY_LIMIT
    }

    private static final class BinAlertActivity {
        private final java.util.EnumMap<BinOutcome, Long> counts = new java.util.EnumMap<>(BinOutcome.class);
        private long lastFeed;

        synchronized void checked(long now) { lastFeed = now; }
        synchronized void count(BinOutcome outcome) { counts.merge(outcome, 1L, Long::sum); }
        synchronized void reset() { lastFeed = 0; counts.clear(); }

        synchronized List<String> lines() {
            if (lastFeed == 0) return List.of("Waiting for the alert feed for this connection.");
            long seconds = Math.max(0, (System.currentTimeMillis() - lastFeed) / 1000);
            long received = counts.values().stream().mapToLong(Long::longValue).sum();
            return List.of("Last feed reply: " + seconds + "s ago",
                    "BINs this connection: " + received + " received · " + total(BinOutcome.SHOWN) + " displayed",
                    "Skipped locally: " + total(BinOutcome.PURSE) + " purse · "
                            + total(BinOutcome.MIN_PROFIT) + " min profit · " + total(BinOutcome.BLOCKED) + " block rules",
                    "Other skips: " + total(BinOutcome.CONFIDENCE) + " confidence · " + total(BinOutcome.TYPE_OFF)
                            + " BIN alerts off · " + total(BinOutcome.PAUSED) + " paused · "
                            + total(BinOutcome.DISPLAY_OFF) + " display off · " + total(BinOutcome.DISPLAY_LIMIT) + " display limit");
        }

        private long total(BinOutcome outcome) { return counts.getOrDefault(outcome, 0L); }
    }

    /** f is one alert line: id, kind, name, profit, confidence, detail, command and profit on one item. */
    private boolean passes(String[] f) {
        return rejection(f) == null;
    }

    private static boolean isBin(String kind) {
        return kind.equals("auction") || kind.equals("gear");
    }

    private BinOutcome rejection(String[] f) {
        String k = f[1];
        boolean auction = isBin(k);
        if ((k.equals("bazaar") && !kBz) || (auction && !kAh)
                || (k.equals("craft_bz") && !kCrb) || (k.equals("craft_ah") && !kCra)) return BinOutcome.TYPE_OFF;
        boolean bzKind = k.equals("bazaar") || k.equals("craft_bz");
        double profit = parseDouble((bzKind || f[0].equals("preview")) && f.length > 7 ? f[7] : f[3], 0);      // the profit on one item for the Bazaar, the profit of the one item for the Auction
        if ((bzKind && profit < minProfit) || ((auction || k.equals("craft_ah")) && profit < minAhProfit))
            return BinOutcome.MIN_PROFIT;
        if (parseLong(f[4], 0) < minConf) return BinOutcome.CONFIDENCE;
        if (purse > 0 && f.length > 8 && parseDouble(f[8], 0) > purse) return BinOutcome.PURSE;
        String nm = ItemNames.key(f[2]);
        double price = f.length > 8 ? parseDouble(f[8], -1) : -1;
        int itemColumn = f[0].equals("preview") ? 10 : 9;
        String itemId = f.length > itemColumn ? f[itemColumn].toLowerCase(java.util.Locale.ROOT) : "";
        String fields = f.length > itemColumn + 1 ? f[itemColumn + 1] : "";
        var build = AuctionBlockFields.Build.parse(fields);
        for (String b : localBlocks.split("\\|")) if (blockHits(b, k, nm, price, itemId, build)) return BinOutcome.BLOCKED;
        return null;
    }

    /** One block entry against one alert. Understands a bazaar: or auction: start, #ITEM_ID, plain words in the name, and "with:" rules that look for words in the item's description
     *  (reforge, stars, recomb, books, ultimate enchant, gems, runes, skins). A rule like sharpness>=6 works when the description shows a number next to the word. */
    static boolean blockHits(String raw, String kind, String nm, double price, String itemId, AuctionBlockFields.Build build) {
        String b = raw == null ? "" : raw.trim().toLowerCase(java.util.Locale.ROOT);
        if (b.isEmpty()) return false;
        java.util.regex.Matcher um = java.util.regex.Pattern.compile("\\s+under:(\\S+)$").matcher(b);      // "... under:5m": only block when the price is below that
        if (um.find()) {
            double lim = parseAmount(um.group(1));
            if (lim <= 0 || price < 0 || price >= lim) return false;      // no price known or not cheap enough: it still alerts
            b = b.substring(0, um.start()).trim();
            if (b.isEmpty()) return false;
        }
        boolean bz = kind.equals("bazaar") || kind.equals("craft_bz");
        if (b.startsWith("bazaar:")) { if (!bz) return false; b = b.substring(7).trim(); }
        else if (b.startsWith("auction:")) { if (bz) return false; b = b.substring(8).trim(); }
        if (b.isEmpty()) return false;
        int w = b.indexOf("with:");
        if (w < 0) return itemHit(b, nm, itemId);
        String item = b.substring(0, w).trim();
        if (!item.isEmpty() && !itemHit(item, nm, itemId)) return false;
        boolean any = false;
        for (String c : b.substring(w).split("with:")) {
            c = c.trim().replace('_', ' ');
            if (c.isEmpty()) continue;
            any = true;
            if (AuctionBlockFields.structured(c)) {
                if (bz || !AuctionBlockFields.matches(c, build)) return false;
            } else if (!condHit(c, nm)) return false;
        }
        return any;
    }

    /** An item's own name for exact blocking: lower case, without a "(description)" tail, a [Lvl 10] start or star marks. "Ice Rune I" and "Ice Rune II" stay different. */
    public static String exactName(String s) {
        String t = ItemNames.key(s);
        int p = t.indexOf(" ("); if (p > 0) t = t.substring(0, p);
        t = t.replaceAll("^\\[lvl \\d+\\]\\s*", "").replaceAll("[\\u272a\\u278a-\\u278e\\s]+$", "");
        return t.trim();
    }

    private static boolean itemHit(String item, String nm, String itemId) {
        if (item.startsWith("=")) return exactName(nm).equals(exactName(item.substring(1)));      // exactly this item, not others that share words with it
        if (item.startsWith("#")) {
            String blockedId = item.substring(1);
            if (!itemId.isEmpty()) {
                if (itemId.equals(blockedId) || itemId.startsWith(blockedId + ";")) return true;
                String book = "enchanted_book;";
                return itemId.startsWith(book)
                        && blockedId.equals("enchantment_" + itemId.substring(book.length()).replace(';', '_'));
            }
            // Legacy servers only include the display name.
            String[] seg = blockedId.split(";");
            String id = seg[0].equals("pet") && seg.length > 1 ? seg[1] : seg[0];
            return nm.contains(ItemNames.key(id.replace('_', ' ')));
        }
        return nm.contains(ItemNames.key(item));
    }

    private static boolean condHit(String c, String nm) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(.+?)\\s*(>=|<=|=|>|<)\\s*(\\d+)$").matcher(c);
        if (!m.matches()) return nm.contains(c);
        String name = java.util.regex.Pattern.quote(m.group(1).trim()), op = m.group(2); double n = Double.parseDouble(m.group(3));
        for (String re : new String[]{name + "\\s+(\\d+)", "(\\d+)\\s+" + name}) {          // "sharpness 6" or "5 stars"
            java.util.regex.Matcher t = java.util.regex.Pattern.compile(re).matcher(nm);
            while (t.find()) {
                double v = Double.parseDouble(t.group(1));
                if ((op.equals(">=") && v >= n) || (op.equals("<=") && v <= n) || (op.equals("=") && v == n) || (op.equals(">") && v > n) || (op.equals("<") && v < n)) return true;
            }
        }
        return false;
    }

    /** A purse typed by the player: any amount above 0, with k, m or b. Returns -1 when it is not a usable amount. */
    public static double parsePurse(String s) {
        try { double v = parseCoins(s); return (v > 0 && v < 1e13 && !Double.isNaN(v)) ? Math.rint(v) : -1; } catch (Exception e) { return -1; }
    }
    public static double parseAmount(String s) {
        try { double v = parseCoins(s); return (v >= 0 && v < 1e13 && !Double.isNaN(v)) ? Math.rint(v) : -1; } catch (Exception e) { return -1; }
    }
    public boolean purseSet() { return purse > 0; }

    private static double parseCoins(String s) {
        String t = s.trim().toLowerCase().replace(",", ""); double m = 1;
        if (t.endsWith("k")) { m = 1e3; t = t.substring(0, t.length() - 1); } else if (t.endsWith("m")) { m = 1e6; t = t.substring(0, t.length() - 1); } else if (t.endsWith("b")) { m = 1e9; t = t.substring(0, t.length() - 1); }
        return Double.parseDouble(t) * m;
    }

    /** /rm commands for the shared server. Everything here is stored on your PC only and changes nothing on the server. */
    private synchronized List<String> localCommand(String cmd, String arg, List<String> res) {
        switch (cmd) {
            case "purse": {
                if (arg.isEmpty()) { res.add(purse > 0 ? "Your purse: " + shortNum(purse) + ". Change it with /rm purse 20m (k, m and b work, any amount)." : "Your purse is not set. Type /rm purse 50m (any amount, k, m and b work). Alerts stay off until you do."); return res; }
                double v = parsePurse(arg);
                if (v < 0) { res.add("Type an amount above 0, for example /rm purse 50m or /rm purse 12500000."); return res; }
                purse = v; save(); res.add("Purse set to " + shortNum(v) + ". Flips that cost more than this are hidden."); return res;
            }
            case "on": case "off":
                if (cmd.equals("on") && purse <= 0) { res.add("Set your purse first, for example /rm purse 50m. Alerts stay off until you do."); return res; }
                alertsOn = cmd.equals("on"); save(); res.add("Alerts " + cmd + " (only for you)."); return res;
            case "profit": case "ahprofit": {
                boolean bz = cmd.equals("profit");
                if (arg.isEmpty()) { res.add((bz ? "Smallest Bazaar profit: " : "Smallest Auction profit: ") + shortNum(bz ? minProfit : minAhProfit)); return res; }
                try { double v = Math.max(0, parseCoins(arg)); if (bz) minProfit = v; else minAhProfit = v; save(); res.add((bz ? "Smallest Bazaar profit" : "Smallest Auction profit") + " set to " + shortNum(v) + "."); }
                catch (Exception e) { res.add("Use a number, for example /rm " + cmd + " 20000 (k, m and b work: 20k, 1.5m)."); }
                return res;
            }
            case "conf": {
                if (arg.isEmpty()) { res.add("Lowest confidence: " + minConf); return res; }
                try { minConf = Math.max(0, Math.min(100, (int) Math.round(parseCoins(arg)))); save(); res.add("Lowest confidence set to " + minConf + "."); }
                catch (Exception e) { res.add("Use a number from 0 to 100, for example /rm conf 60."); }
                return res;
            }
            case "bazaar": case "auction": case "craftbz": case "craftah": case "bids": {
                if (!arg.equals("on") && !arg.equals("off")) { res.add("Use /rm " + cmd + " on or /rm " + cmd + " off."); return res; }
                boolean v = arg.equals("on");
                if (cmd.equals("bazaar")) kBz = v; else if (cmd.equals("auction")) kAh = v; else if (cmd.equals("craftbz")) kCrb = v; else if (cmd.equals("bids")) kBid = v; else kCra = v;
                save(); res.add(cmd + " alerts " + arg + "."); return res;
            }
            case "block": {
                if (arg.isEmpty()) { res.add("Use /rm block followed by part of an item name, for example /rm block seeds."); return res; }
                if (arg.equalsIgnoreCase("import") || arg.regionMatches(true, 0, "import ", 0, 7)) {
                    int added = addLocalBlocks(BlockListShare.rules(arg.substring(6), "[;|]"));
                    res.add(added == 0 ? "No new entries. Open /rm blocks and use Import list for a shared list."
                            : "Added " + added + " blocked entries. Open Blocked items in /rm menu to review.");
                    return res;
                }
                boolean have = false;
                for (String e : localBlocks.split("\\|")) if (e.trim().equalsIgnoreCase(arg)) have = true;      // exact entry, so "rune" and "with:rune" can both be blocked
                if (!have) localBlocks = localBlocks.isEmpty() ? arg : localBlocks + "|" + arg;
                save(); res.add("Blocked: " + arg + "."); return res;
            }
            case "unblock": {
                StringBuilder sb = new StringBuilder(); boolean found = false;
                for (String b : localBlocks.split("\\|")) { if (b.isBlank()) continue; if (b.equalsIgnoreCase(arg)) { found = true; continue; } if (sb.length() > 0) sb.append('|'); sb.append(b); }
                localBlocks = sb.toString(); save(); res.add(found ? "Unblocked: " + arg + "." : arg + " was not on your block list."); return res;
            }
            case "blocked": case "blocklist":
                res.add("Blocked: " + (localBlocks.isBlank() ? "nothing" : localBlocks.replace("|", ", "))); return res;
            case "status": case "help": case "":
                res.add(alertStatus());
                res.add("Purse: " + (purse > 0 ? shortNum(purse) : "not set (alerts are off until you set it: /rm purse 50m)") + ".");
                res.add("Smallest profit: Bazaar " + shortNum(minProfit) + ", Auction " + shortNum(minAhProfit) + ". Lowest confidence: " + minConf + ".");
                res.add("Commands: /rm privacy, tools, on|off, purse, profit, ahprofit, conf, bazaar|auction|bids|craftbz|craftah on|off, block, unblock, blocked, blocks, find, stats, chat, bar, tips, click, alerts, menu, dev.");
                return res;
            default:
                res.add("That setting is fixed on the shared server (reclaimedflip.com). To change it, run your own Reclaimed Flip and set url=http://127.0.0.1:8765 in the mod config.");
                return res;
        }
    }

    // ---- formatting ----
    public static String shortNum(double n) {
        double a = Math.abs(n);
        if (a >= 1e9) return String.format("%.2fB", n / 1e9);
        if (a >= 1e6) return String.format("%.2fM", n / 1e6);
        if (a >= 1e4) return String.format("%.1fk", n / 1e3);
        if (a >= 100) return String.format("%,.0f", n);
        return String.format("%.1f", n);
    }

    static String kindLabel(String kind) {
        switch (kind) {
            case "bazaar": return "Bazaar";
            case "auction": return "Auction";
            case "craft_bz": return "Craft, Bazaar";
            case "craft_ah": return "Craft, Auction House";
            default: return kind;
        }
    }

    // ---- polling ----
    /** One check. Returns how many new alerts were shown (or counted when the world is not loaded). */
    public int pollOnce() {
        String body;
        long now = System.currentTimeMillis();
        boolean checkStatus = now >= nextStatusPoll;
        if (checkStatus) nextStatusPoll = now + 20_000;
        boolean wait = shared() && since >= 0 && !checkStatus;
        try {
            body = get("/api/alerts/mod?v=2&ids=1&since=" + since + (checkStatus ? "&status=1" : "")
                    + (shared() && (kAh || kCra) ? "&auction=1" : "") + (wait ? "&wait=1" : ""),
                    wait ? 17 : 5);
        } catch (Exception e) {
            nextStatusPoll = 0;
            failStreak++;
            retryDelayMillis = e instanceof RateLimited limit
                    ? limit.delayMillis
                    : Math.min(30_000L, 1_000L << Math.min(failStreak, 5));
            if (failStreak >= 2) feedStatus = new FeedStatus(false, false, -1, 0, false, List.of());                          // one slow or failed check is normal (a server restart, a network blip): only warn after several in a row, and at most once every 10 minutes
            if (!warnedDown && failStreak >= 4 && System.currentTimeMillis() - lastWarnAt > 600_000L && out.ready()) { out.say("Cannot reach Reclaimed Flip (" + base + "), so alerts are paused. They resume by themselves when it is reachable again."); warnedDown = true; lastWarnAt = System.currentTimeMillis(); }
            wasConnected = false; return 0;
        }
        failStreak = 0;
        retryDelayMillis = 0;
        if (warnedDown) { warnedDown = false; if (out.ready()) out.say("Connected to Reclaimed Flip again."); }
        String[] lines = body.split("\n");
        if (lines.length == 0 || !lines[0].startsWith("latest\t")) return 0;
        String[] head = lines[0].split("\t");
        long latest; try { latest = Long.parseLong(head[1]); } catch (Exception e) { return 0; }
        binActivity.checked(System.currentTimeMillis());
        boolean serverOn = head.length > 2 && head[2].equals("on");
        if (checkStatus) updateFeedStatus(head, lines, serverOn, now);
        FeedStatus current = feedStatus;
        boolean staleBazaar = current.checkedAt() != 0 && current.age() >= 0
                && current.age() + Math.max(0, now - current.checkedAt()) / 1000 >= 120;
        boolean on = serverOn && (!shared() || (alertsOn && purse > 0));
        if (shared() && purse <= 0 && !warnedPurse && out.ready()) { warnedPurse = true; out.say("Reclaimed Flip alerts are waiting for your purse. Type /rm purse 50m (any amount you can spend on one flip; k, m and b work) or open /rm menu."); }
        if (!wasConnected) { wasConnected = true; if (since < 0) { since = latest; return 0; } }
        if (latest < since) { since = latest; return 0; }          // the alert list was cleared
        List<String[]> items = new ArrayList<>();
        int eventCount = 0;
        long lastEvent = since;
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].startsWith("preview\t")) continue;
            String[] row = lines[i].split("\t", -1);
            if (row.length < 6) continue;
            eventCount++;
            lastEvent = Math.max(lastEvent, parseLong(row[0], lastEvent));
            boolean bazaar = row[1].equals("bazaar") || row[1].equals("craft_bz");
            BinOutcome rejected = shared() ? rejection(row) : null;
            if (isBin(row[1]) && rejected != null) binActivity.count(rejected);
            if ((!staleBazaar || !bazaar) && rejected == null) items.add(row);
        }
        since = eventCount == 30 ? lastEvent : Math.max(lastEvent, latest);
        if (items.isEmpty()) return 0;
        if (on && out.ready() && !seenNotice) {
            seenNotice = true; save();
            out.say("This is an unofficial mod. It only shows flips from Reclaimed Flip (" + (base.equals(DEFAULT_URL) ? "reclaimedflip.com" : base) + ").");
            out.say("Hypixel does not list it as an approved mod, and unlisted mods count as disallowed by default. Use it at your own risk.");
            out.say("Open chat to click an alert. Set Click to open or Fill command in /rm menu.");
            out.say("Opening an auction or the Bazaar from anywhere needs a Booster Cookie. Without one, go to the Hub's Auction House first.");
        }
        int shown = 0;
        for (String[] f : items) {
            boolean ready = on && out.ready();
            boolean display = ready && shown < maxPerPoll;
            if (isBin(f[1])) {
                BinOutcome outcome = !ready ? BinOutcome.PAUSED : !display ? BinOutcome.DISPLAY_LIMIT
                        : !chat && !bar ? BinOutcome.DISPLAY_OFF : BinOutcome.SHOWN;
                binActivity.count(outcome);
            }
            if (display) { show(f); shown++; }
        }
        int extra = items.size() - shown;
        if (on && out.ready() && extra > 0) out.say("+" + extra + " more flip" + (extra == 1 ? "" : "s") + ". See the Alerts tab in Reclaimed Flip.");
        return items.size();
    }

    List<String> alertDiagnostics() {
        List<String> result = new ArrayList<>(binActivity.lines());
        if (shared()) {
            result.add("BIN alerts " + (kAh ? "on" : "off") + " · Purse "
                    + (purseSet() ? shortNum(purse) : "unset") + " · Min profit " + shortNum(minAhProfit));
        }
        try {
            JsonObject response = JsonParser.parseString(get("/api/status", 4)).getAsJsonObject();
            JsonObject status = response.getAsJsonObject("status");
            JsonObject coverage = status.getAsJsonObject("ah_bin_coverage_full");
            long snapshot = coverage.get("snapshot").getAsLong();
            long age = Math.max(0, (response.get("now").getAsLong() - snapshot) / 1000);
            String eligible = coverage.get("within_listing_age").isJsonNull()
                    ? "unknown" : coverage.get("within_listing_age").getAsString();
            result.add("Server snapshot " + age + "s ago: " + eligible + " fresh BINs · "
                    + coverage.get("passed_pricing_and_server_filters").getAsInt() + " passed · "
                    + coverage.get("published_on_first_full_pass").getAsInt() + " published on the full pass");
            appendServerRejections(result, coverage.getAsJsonObject("rejections"));
        } catch (Exception ex) {
            result.add("Latest server BIN counts are unavailable.");
        }
        return result;
    }

    private static void appendServerRejections(List<String> result, JsonObject reasons) {
        if (reasons == null) return;
        result.add("Server skips: " + count(reasons, "too_few_sales") + " too few sales · "
                + count(reasons, "competition") + " capped by competing BINs · "
                + count(reasons, "no_competitor") + " no comparable BIN");
        result.add("Other server skips: " + count(reasons, "profit") + " net profit · "
                + count(reasons, "unstable_price") + " unstable prices · "
                + count(reasons, "sold") + " already sold before publish");
    }

    private static int count(JsonObject reasons, String reason) {
        return reasons.has(reason) ? reasons.get(reason).getAsInt() : 0;
    }

    private void updateFeedStatus(String[] header, String[] lines, boolean serverOn, long now) {
        long age = -2;
        boolean ready = false;
        for (int i = 3; i < header.length; i++) {
            String field = header[i];
            if (field.startsWith("bazaar_age=")) age = parseLong(field.substring("bazaar_age=".length()), -1);
            if (field.equals("feed_ready=1")) ready = true;
        }
        if (age == -2) {
            feedStatus = new FeedStatus(true, serverOn, -2, now, false, List.of());
            return;
        }
        List<String[]> candidates = new ArrayList<>();
        for (String line : lines) {
            if (!line.startsWith("preview\t")) continue;
            String[] row = line.split("\t", -1);
            if (row.length < 10) continue;
            long quoteAge = parseLong(row[9], -1);
            if ((row[1].equals("bazaar") || row[1].equals("craft_bz")) && (age < 0 || age >= 120)) continue;
            if (row[1].equals("bazaar") && (quoteAge < 0 || quoteAge >= 120)) continue;
            candidates.add(row);
            if (tracker != null && row[1].equals("bazaar")) {
                double value = parseDouble(row[7], Double.NaN);
                if (Double.isFinite(value))
                    tracker.noteEstimate(row[2], value, now - quoteAge * 1000);
            }
        }
        feedStatus = new FeedStatus(true, serverOn, age, now, ready, List.copyOf(candidates));
    }

    private static double parseDouble(String s, double def) { try { return Double.parseDouble(s); } catch (NumberFormatException e) { return def; } }
    private static long parseLong(String s, long def) { try { return Long.parseLong(s); } catch (NumberFormatException e) { return def; } }

    static String auctionCommand(String command) {
        if (command == null || !AUCTION_COMMAND.matcher(command).matches()) return null;
        return command.substring(1);
    }

    static String marketCommand(String command) {
        String auction = auctionCommand(command);
        if (auction != null) return auction;
        if (command == null || !MARKET_SEARCH.matcher(command).matches()
                || command.substring(command.indexOf(' ') + 1).isBlank()) return null;
        return command.substring(1);
    }

    private void show(String[] f) {
        String name = ItemNames.display(f[2]), kind = kindLabel(f[1]), conf = f[4], detail = ItemNames.display(f[5]);
        String cmd = f.length > 6 ? ItemNames.display(f[6].trim()) : "";
        // One profit number: on one item for the Bazaar (when the server sends it), the item's own profit for the Auction.
        boolean bzKind = f[1].equals("bazaar") || f[1].equals("craft_bz");
        String profitTxt = shortNum(bzKind && f.length > 7 ? parseDouble(f[7], 0) : parseLong(f[3], 0));
        String gain = "+" + profitTxt + " est. profit";
        String hover = name + "\n" + kind + "\n" + detail + "\nProfit " + profitTxt + ", confidence " + conf;
        if (f.length > 10 && (f[1].equals("auction") || f[1].equals("gear"))) {
            var build = AuctionBlockFields.Build.parse(f[10]);
            if (!build.rarity().isEmpty()) hover += "\nRarity: " + build.rarity().toUpperCase(Locale.ROOT);
            if (!build.recomb().isEmpty()) hover += "\nRecomb: " + build.recomb();
            if (build.stars() >= 0) hover += " · Stars: " + build.stars();
        }
        double amount=bzKind&&f.length>7?parseDouble(f[7],0):parseDouble(f[3],0);
        String risk=SmartTools.risk((int)parseLong(conf,0),amount,f.length>8?parseDouble(f[8],0):0);
        hover+="\n"+risk+"\nEstimated profit. Verify current competition.";
        detail+=" · "+risk;
        if(sounds&&(chat||bar))out.tone(amount);
        if (chat) out.alert(name + "  " + gain, kind + ": " + detail, cmd, hover);
        if (bar) out.bar(name + ": " + gain);
    }

    // ---- commands typed in game as /rm ... ----
    /** Handles the text after "/rm". Returns the lines to print. Blocks briefly while it asks the app. */
    public List<String> command(String args) {
        String a = args == null ? "" : args.trim();
        String[] parts = a.split("\\s+", 2);
        String cmd = parts[0].toLowerCase(), arg = parts.length > 1 ? parts[1].trim().toLowerCase() : "";
        List<String> res = new ArrayList<>();
        if (cmd.equals("chat") || cmd.equals("bar")) {
            if (!arg.equals("on") && !arg.equals("off")) { res.add("Use /rm " + cmd + " on or /rm " + cmd + " off."); return res; }
            if (cmd.equals("chat")) chat = arg.equals("on"); else bar = arg.equals("on");
            save(); res.add((cmd.equals("chat") ? "Chat alerts " : "On-screen alerts ") + arg + "."); return res;
        }
        if (cmd.equals("tips")) {
            if (!arg.equals("on") && !arg.equals("off")) { res.add("Item tooltips are " + (tips ? "on" : "off") + ". Use /rm tips on or /rm tips off."); return res; }
            tips = arg.equals("on"); save(); res.add("Item tooltips " + arg + ". " + (tips ? "Hover an item on Hypixel to see its buy order, instant buy and craft cost." : "")); return res;
        }
        if (cmd.equals("click")) {
            if (arg.equals("market") || arg.equals("fill") || arg.equals("open")) {
                setClick(arg);
                res.add("Alert click action: " + clickLabel(click) + ".");
            } else {
                res.add("Alert click action: " + clickLabel(click) + ". Use /rm click market, /rm click fill, or /rm click open.");
            }
            return res;
        }
        if (cmd.equals("find") || cmd.equals("search")) {
            if (arg.length() < 2) { res.add("Use /rm find followed by an item name, for example /rm find hyperion."); return res; }
            try {
                List<String[]> hit = items(arg);
                if (hit.isEmpty()) { res.add("No item found for \"" + arg + "\"."); return res; }
                res.add(hit.get(0)[1] + (hit.size() > 1 ? "  (" + (hit.size() - 1) + " more match" + (hit.size() > 2 ? "es" : "") + ": " + hit.get(1)[1] + (hit.size() > 2 ? ", ..." : "") + ")" : ""));
                List<String> t = tip(hit.get(0)[1]); if (t.isEmpty()) res.add("No price data for this item right now."); else res.addAll(t);
            } catch (Exception e) { res.add("Could not reach Reclaimed Flip. Check your internet or the url in the config."); }
            return res;
        }
        if (shared()) return localCommand(cmd, arg, res);
        try { for (String line : post("/api/mod/cmd", a.isEmpty() ? "help" : a).split("\n")) if (!line.isBlank()) res.add(line); }
        catch (Exception e) { res.add("Could not reach Reclaimed Flip. Check your internet or the url in the config."); }
        return res;
    }

    private synchronized int addLocalBlocks(List<String> rules) {
        var seen = new HashSet<String>();
        for (String entry : localBlocks.split("\\|")) seen.add(entry.strip().toLowerCase(Locale.ROOT));
        List<String> added = rules.stream().filter(rule -> seen.add(rule.toLowerCase(Locale.ROOT))).toList();
        if (!added.isEmpty()) {
            localBlocks += (localBlocks.isEmpty() ? "" : "|") + String.join("|", added);
            save();
        }
        return added.size();
    }

    String importBlockList(String text) throws Exception {
        List<String> rules = BlockListShare.fromClipboard(text);
        if (rules.isEmpty()) return "No block rules to paste.";
        if (shared()) {
            int added = addLocalBlocks(rules);
            return added == 0 ? "All pasted rules are already blocked."
                    : "Added " + added + (added == 1 ? " rule." : " rules.");
        }
        String payload = "blockshare\n" + String.join("\n", rules);
        if (payload.getBytes(StandardCharsets.UTF_8).length > 20000) return "Paste a smaller list.";
        String reply = post("/api/mod/cmd", payload).strip();
        return reply.startsWith("Commands:") ? "Update your private server to paste lists." : reply;
    }

    // ---- settings for the menu ----
    /** Current alert settings from the app. "block" entries are collected under the key "blocks", separated by a tab. */
    public java.util.Map<String, String> settings() throws Exception {
        java.util.Map<String, String> m = new java.util.LinkedHashMap<>(); StringBuilder blocks = new StringBuilder();
        try {
            for (String line : get("/api/mod/settings").split("\n")) {
                String[] f = line.split("\t", 2); if (f.length < 2 || f[0].isEmpty()) continue;
                if (f[0].equals("block")) { if (blocks.length() > 0) blocks.append('\t'); blocks.append(f[1]); } else m.put(f[0], f[1].trim());
            }
        } catch (Exception unavailable) {
            if (!shared()) throw unavailable;
            feedStatus = new FeedStatus(false, false, -1, 0, false, List.of());
        }
        if (shared()) {      // on the shared server these are your own settings, kept on your PC
            m.put("alerts_on", (alertsOn && purse > 0) ? "1" : "0"); m.put("bankroll", String.valueOf((long) purse)); m.put("alert_min_profit", String.valueOf((long) minProfit)); m.put("alert_ah_min_profit", String.valueOf((long) minAhProfit));
            m.put("alert_min_conf", String.valueOf(minConf)); m.put("alert_bz", kBz ? "1" : "0"); m.put("alert_ah", kAh ? "1" : "0"); m.put("alert_crb", kCrb ? "1" : "0"); m.put("alert_cra", kCra ? "1" : "0");
            m.put("alert_bids", kBid ? "1" : "0");
            return withBlocks(m, localBlocks.isBlank() ? "" : localBlocks.replace("|", "\t"));
        }
        m.put("blocks", blocks.toString()); return m;
    }

    private static java.util.Map<String, String> withBlocks(java.util.Map<String, String> m, String b) { m.put("blocks", b); return m; }

    /** Known SkyBlock items that match a name or an item id. Each entry is {id, name}. */
    public List<String[]> items(String q) throws Exception { return items(q, "both"); }

    /** "catalog" includes SkyBlock items outside the markets. "bazaar" and "auction" restrict by market. */
    public List<String[]> items(String q, String scope) throws Exception {
        String query = q == null ? "" : q.trim();
        String sc = switch (scope) {
            case "bazaar", "auction", "catalog" -> "&scope=" + scope;
            default -> "";
        };
        List<String[]> out = readItems(query, sc);
        String legacy = ItemNames.legacySearch(query);
        if (!legacy.equals(query) && out.stream().noneMatch(row -> ItemNames.key(row[1]).equals(ItemNames.key(query)))) {
            List<String[]> aliases = readItems(legacy, sc);
            for (String[] row : out) {
                if (aliases.stream().noneMatch(alias -> alias[0].equals(row[0]))) aliases.add(row);
            }
            return aliases;
        }
        return out;
    }

    private List<String[]> readItems(String query, String scope) throws Exception {
        List<String[]> out = new ArrayList<>();
        String enc = java.net.URLEncoder.encode(query, StandardCharsets.UTF_8);
        for (String line : get("/api/mod/items?q=" + enc + scope).split("\n")) {
            String[] f = line.split("\t", 2);
            if (f.length == 2 && !f[0].isEmpty()) {
                f[1] = ItemNames.display(f[1]);
                out.add(f);
            }
        }
        return out;
    }

    CraftChatTracker.Recipe craftRecipe(String name) throws Exception {
        String query = java.net.URLEncoder.encode(name, StandardCharsets.UTF_8);
        try {
            var result = JsonParser.parseString(get("/api/mod/craft-recipe?name=" + query)).getAsJsonObject();
            if (result.has("recipe") && result.get("recipe").isJsonObject())
                return parseCraftRecipe(result.getAsJsonObject("recipe"));
        } catch (IOException e) {
            if (!"HTTP 404".equals(e.getMessage())) throw e;
        }
        // The dedicated endpoint only returns Bazaar recipes.
        List<String[]> exact = exactCraftItems(name, "both");
        if (exact.isEmpty()) exact = exactCraftItems(name, "catalog");
        if (exact.size() != 1) return null;
        String id = java.net.URLEncoder.encode(exact.getFirst()[0], StandardCharsets.UTF_8);
        JsonObject item = JsonParser.parseString(get("/api/items/detail?id=" + id)).getAsJsonObject();
        if (!item.has("recipe") || !item.get("recipe").isJsonObject()) return null;
        return parseCraftRecipe(item.getAsJsonObject("recipe"));
    }

    private List<String[]> exactCraftItems(String name, String scope) throws Exception {
        return items(name, scope).stream()
                .filter(row -> ItemNames.key(BzTracker.plain(row[1])).equals(ItemNames.key(name))).toList();
    }

    private static CraftChatTracker.Recipe parseCraftRecipe(JsonObject recipe) {
        long yield = recipe.get("out_count").getAsLong();
        List<BzTracker.Ingredient> ingredients = new ArrayList<>();
        for (var value : recipe.getAsJsonArray("parts")) {
            JsonObject part = value.getAsJsonObject();
            String ingredient = part.get("name").getAsString();
            double units = part.get("qty").getAsDouble();
            ingredients.add(new BzTracker.Ingredient(ingredient, units));
        }
        return new CraftChatTracker.Recipe(yield, List.copyOf(ingredients));
    }

    /** Your auction stats ({label, value} rows) for a linked Minecraft account. Asks Reclaimed Flip only. A row labelled "error" holds a message. */
    public List<String[]> stats(String uuid) throws Exception {
        List<String[]> out = new ArrayList<>();
        for (String line : get("/api/mod/stats?uuid=" + java.net.URLEncoder.encode(uuid == null ? "" : uuid, StandardCharsets.UTF_8)).split("\n")) {
            String[] f = line.split("\t", 2); if (f.length == 2 && !f[0].isEmpty()) out.add(f);
        }
        return out;
    }

    SessionProfit.Auction auctionSession(java.util.UUID uuid, long since, String key) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(DEFAULT_URL + "/api/mod/auction-session?uuid=" + uuid + "&since=" + since + "&v=2"))
                .timeout(Duration.ofSeconds(8)).header("User-Agent", "ReclaimedFlipMod/0.8.17")
                .header("Authorization", "Bearer " + key).GET().build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return switch (response.statusCode()) {
            case 200 -> SessionProfit.Auction.parse(response.body());
            case 401, 403 -> SessionProfit.Auction.status("Check your mod key and linked Minecraft account.");
            case 404 -> SessionProfit.Auction.status("Server needs the session profit update.");
            default -> throw new IOException("HTTP " + response.statusCode());
        };
    }

    List<String> auctionHistory(java.util.UUID uuid, int page, String key) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(
                        DEFAULT_URL + "/api/mod/auction-history?uuid=" + uuid + "&page=" + page))
                .timeout(Duration.ofSeconds(8)).header("User-Agent", "ReclaimedFlipMod/0.8.29")
                .header("Authorization", "Bearer " + key).GET().build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() == 401 || response.statusCode() == 403)
            return List.of("Check your mod key and linked Minecraft account.");
        if (response.statusCode() == 404)
            return List.of("The server needs the Auction History update.");
        if (response.statusCode() != 200)
            throw new IOException("HTTP " + response.statusCode());
        return formatAuctionHistory(JsonParser.parseString(response.body()).getAsJsonObject());
    }

    static List<String> formatAuctionHistory(JsonObject history) {
        List<String> lines = new ArrayList<>();
        int missing = history.get("missing_cost").getAsInt();
        int flips = history.get("flips").getAsInt();
        lines.add("All-time auction profit " + BzHud.coins(history.get("profit").getAsDouble())
                + " (" + flips + " matched, " + missing + " missing cost)");
        lines.add("Auction history · page " + history.get("page").getAsInt() + " of "
                + history.get("pages").getAsInt() + " · " + history.get("total").getAsInt() + " receipts");
        var date = java.time.format.DateTimeFormatter.ofPattern("MMM d", java.util.Locale.ENGLISH)
                .withZone(java.time.ZoneId.systemDefault());
        for (var entry : history.getAsJsonArray("entries")) {
            JsonObject row = entry.getAsJsonObject();
            boolean bought = row.get("bought").getAsBoolean();
            String when = date.format(java.time.Instant.ofEpochMilli(row.get("ts").getAsLong()));
            String item = row.get("name").getAsString().replaceAll("[\\r\\n\\t]", " ");
            int qty = row.get("quantity").getAsInt();
            double price = row.get("price").getAsDouble();
            lines.add(when + " · " + (bought ? "Bought " : "Sold ") + (qty > 1 ? qty + "× " : "")
                    + item + " for " + BzHud.coins(price));
        }
        if (history.getAsJsonArray("entries").isEmpty()) lines.add("No recorded auction receipts yet.");
        return lines;
    }

    JsonObject listingQuote(JsonObject payload, String itemName, String key) throws Exception {
        JsonObject attrs = payload.getAsJsonObject("attributes");
        if (!attrs.has("id")) {
            List<String[]> exact = items(itemName, "bazaar").stream()
                    .filter(row -> ItemNames.key(BzTracker.plain(row[1])).equals(ItemNames.key(itemName))).toList();
            if (exact.size() != 1) return new JsonObject();
            attrs.addProperty("id", exact.getFirst()[0]);
        }
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base + "/api/mod/listing-quote"))
                .timeout(Duration.ofSeconds(6)).header("User-Agent", "ReclaimedFlipMod/0.8.17")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8));
        if (shared() && key.matches("[A-Za-z0-9_-]{16,80}") && payload.has("item_uuid"))
            request.header("Authorization", "Bearer " + key);
        HttpResponse<String> response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) throw new IOException("HTTP " + response.statusCode());
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }

    /** Price lines for the item whose tooltip is open. Asks Reclaimed Flip only (reclaimedflip.com by default). */
    public List<String> tip(String itemName) throws Exception {
        List<String> out = new ArrayList<>();
        for (String line : get("/api/mod/tip?name=" + java.net.URLEncoder.encode(itemName, StandardCharsets.UTF_8)).split("\n")) if (!line.isBlank()) out.add(line.trim());
        return out;
    }

    /** ID-based tooltip. On older servers retain the Bazaar and recipe lines only. */
    List<String> itemTooltip(String payload, String display) throws Exception {
        try {
            return postJson("/api/mod/tooltip", payload).lines().filter(line -> !line.isBlank()).toList();
        } catch (IOException e) {
            return basicTooltip(display);
        }
    }

    List<String> basicTooltip(String display) throws Exception {
        return tip(display).stream().filter(line -> line.startsWith("Buy order:")
                || line.startsWith("Instant buy:") || line.startsWith("Craft cost")).toList();
    }

    // ---- loop ----
    public void start() {
        if (running) return; running = true;
        Thread t = new Thread(() -> {
            while (running) {
                long started = System.nanoTime();
                if (out.ready()) {
                    try { pollOnce(); } catch (Exception ignored) { }
                } else {
                    if (since >= 0) binActivity.reset();
                    since = -1;
                    nextStatusPoll = 0;
                }
                long elapsed = (System.nanoTime() - started) / 1_000_000L;
                long delay = Math.max(retryDelayMillis, pollSeconds * 1000L - elapsed);
                try {
                    if (delay > 0) Thread.sleep(delay + ThreadLocalRandom.current().nextLong(200));
                } catch (InterruptedException e) { return; }
            }
        }, "reclaimedmarket-alerts");
        t.setDaemon(true); t.start();
    }

    void startBidAlerts(java.util.function.BooleanSupplier onHypixel) {
        if (!shared()) return;
        Thread worker = new Thread(() -> {
            var shown = new java.util.HashMap<String, Long>();
            while (running) {
                long delay = 15_000;
                if (kBid && alertsOn && purse > 0 && out.ready() && onHypixel.getAsBoolean()) {
                    try {
                        var rows = JsonParser.parseString(get("/api/mod/regular-auctions", 4))
                                .getAsJsonObject().getAsJsonArray("entries");
                        if (kBid && alertsOn && out.ready() && onHypixel.getAsBoolean())
                            showBidAlerts(rows, shown, System.currentTimeMillis());
                    } catch (RateLimited limit) {
                        delay = Math.max(delay, limit.delayMillis);
                    } catch (Exception ignored) { }
                }
                try { Thread.sleep(delay); }
                catch (InterruptedException e) { return; }
            }
        }, "reclaimedmarket-regular-bids");
        worker.setDaemon(true);
        worker.start();
    }

    private void showBidAlerts(com.google.gson.JsonArray rows, java.util.Map<String, Long> shown, long now) {
        shown.values().removeIf(ends -> ends <= now);
        int displayed = 0;
        for (var entry : rows) {
            JsonObject row = entry.getAsJsonObject();
            String uuid = row.get("uuid").getAsString();
            String command = "/viewauction " + uuid;
            long ends = row.get("ends").getAsLong();
            if ((sniperSeconds>0 && ends-now>sniperSeconds*1000L) || ends <= now || shown.containsKey(uuid) || auctionCommand(command) == null) continue;
            double amount = row.get("amount").getAsDouble();
            double ceiling = Math.floor(Math.min(purse, row.get("net").getAsDouble() - Math.max(1, minAhProfit)));
            if (!Double.isFinite(ceiling) || !Double.isFinite(amount) || ceiling <= amount
                    || row.get("confidence").getAsInt() < minConf) continue;
            String name = ItemNames.display(row.get("name").getAsString());
            String id = row.get("id").getAsString().toLowerCase(java.util.Locale.ROOT);
            var build = AuctionBlockFields.Build.parse(row.has("rarity") ? row.get("rarity").getAsString() + ",no,0,none" : "");
            if (java.util.Arrays.stream(localBlocks.split("\\|")).anyMatch(
                    rule -> blockHits(rule, "bid", ItemNames.key(name), amount, id, build))) continue;
            if (!chat && !bar) return;
            long seconds = Math.max(1, (ends - now + 999) / 1000);
            String detail = (row.get("has_bid").getAsBoolean() ? "Current bid " : "Starting bid ")
                    + shortNum(amount) + " · Max bid " + shortNum(ceiling) + " · " + seconds + "s left";
            detail+=" · "+row.get("confidence").getAsInt()+"/100";
            if(sounds)out.tone(row.get("net").getAsDouble()-amount);
            if (chat) out.alert(name + " · Bid auction", detail, command,
                    "Estimated bid ceiling based on comparable BIN sales after fees. Check the next bid in game.");
            if (bar) out.bar(name + " · Max bid " + shortNum(ceiling));
            shown.put(uuid, ends);
            if (++displayed >= maxPerPoll) break;
        }
    }

    // ---- http ----
    static final class RateLimited extends IOException {
        final long delayMillis;

        private RateLimited(String retryAfter) {
            super("HTTP 429");
            delayMillis = clamp(retryAfter, 1, 3600, 60) * 1000L;
        }
    }

    private String get(String path) throws Exception { return get(path, 5); }

    String get(String path, int timeoutSeconds) throws Exception {
        HttpRequest r = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(timeoutSeconds)).header("User-Agent", "ReclaimedFlipMod/0.6").GET().build();
        HttpResponse<String> resp = HTTP.send(r, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() == 429) throw new RateLimited(resp.headers().firstValue("Retry-After").orElse("60"));
        if (resp.statusCode() != 200) throw new IOException("HTTP " + resp.statusCode());
        return resp.body();
    }

    /** Sends a small JSON body (used for the opt-in Bazaar session sharing). */
    public String postJson(String path, String json) throws Exception {
        HttpRequest r = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(8)).header("User-Agent", "ReclaimedFlipMod/0.8")
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8)).build();
        HttpResponse<String> resp = HTTP.send(r, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() != 200) throw new IOException("HTTP " + resp.statusCode());
        return resp.body();
    }

    private String post(String path, String text) throws Exception {
        HttpRequest r = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(5)).header("User-Agent", "ReclaimedFlipMod/0.6")
                .header("Content-Type", "text/plain; charset=utf-8").POST(HttpRequest.BodyPublishers.ofString(text, StandardCharsets.UTF_8)).build();
        HttpResponse<String> resp = HTTP.send(r, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() != 200) throw new IOException("HTTP " + resp.statusCode());
        return resp.body();
    }
}
