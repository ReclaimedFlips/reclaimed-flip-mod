package com.reclaimedmarket.alerts;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

import java.net.URI;
import java.util.List;

/**
 * Shows Reclaimed Flip alerts in chat and above the hotbar. The optional auction shortcut
 * requests a listing in response to a key press. /rm commands are handled locally.
 */
public class ReclaimedAlertsClient implements ClientModInitializer {
    private AlertsCore core;
    private BzHud hud;
    private ClientPacketListener auctionConnection;
    private String latestAuctionCommand;
    private boolean auctionKeyHeld;
    private final ChatAlertClicks alertClicks = new ChatAlertClicks();

    @Override
    public void onInitializeClient() {
        Minecraft mc = Minecraft.getInstance();
        java.nio.file.Path debug = FabricLoader.getInstance().getConfigDir().resolve("reclaimedmarket-alerts-debug.txt");
        boolean[] reported = {false};
        KeyMapping openAuction = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.reclaimedmarketalerts.open_auction", InputConstants.UNKNOWN.getValue(),
                KeyMapping.Category.register(Identifier.fromNamespaceAndPath("reclaimedmarketalerts", "controls"))));
        AlertsCore.Output out = new AlertsCore.Output() {
            public boolean ready() { return mc.player != null; }
            private void chat(Component c) {
                mc.execute(() -> { if (mc.player == null) return; if (!Msg.chat(mc.player, mc.gui, c) && !reported[0]) { reported[0] = true; Msg.report(debug, mc.player, mc.gui); } });
            }
            private long lastTone;
            public void tone(double gain) {
                mc.execute(()->{
                    long now=System.currentTimeMillis();
                    if(mc.player==null||now-lastTone<600)return;
                    lastTone=now;
                    mc.player.playSound(net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP,0.45f,
                        gain>=5_000_000?1.9f:gain>=1_000_000?1.4f:0.95f);
                });
            }
            public void say(String text) { chat(prefix().append(Component.literal(text).withStyle(ChatFormatting.WHITE))); }
            public void alert(String title, String detail, String cmd, String hover) {
                ClientPacketListener source = mc.getConnection();
                mc.execute(() -> {
                    if (mc.player == null || mc.getConnection() != source) return;
                    String mode = core.click;
                    boolean fill = mode.equals("fill");
                    Style style;
                    String tip = hover == null ? "" : hover;
                    String badge = "";
                    if (mode.equals("open")) {
                        style = (Style) Msg.styled(Style.EMPTY, "open", core.base,
                                Component.literal(tip + "\n\nOpen Reclaimed Flip in your browser"));
                    } else {
                        var action = ItemTips.onHypixel() ? alertClicks.registerLink(source, cmd, fill) : null;
                        style = Style.EMPTY.withHoverEvent(new HoverEvent.ShowText(Component.literal(
                                action == null ? tip : tip + (fill ? "\n\nClick to fill the command" : "\n\nClick to open in game"))));
                        if (action != null) {
                            style = style.withClickEvent(action);
                            badge = fill ? " [Fill command]" : " [Click to open]";
                        }
                    }
                    String auctionCommand = AlertsCore.auctionCommand(cmd);
                    if (auctionCommand != null && source != null && ItemTips.onHypixel()) {
                        auctionConnection = source;
                        latestAuctionCommand = auctionCommand;
                    }
                    var chat = mc.gui.hud.getChat();
                    chat.addClientSystemMessage(Component.literal("[RM] ").setStyle(style).withStyle(ChatFormatting.AQUA)
                            .append(Component.literal(title + badge).setStyle(style).withStyle(ChatFormatting.GREEN)));
                    chat.addClientSystemMessage(Component.literal("    " + detail).setStyle(style)
                            .withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
                });
            }
            public void bar(String text) {
                mc.execute(() -> { if (mc.player != null) Msg.overlay(mc.player, mc.gui, Component.literal(text).withStyle(ChatFormatting.GOLD)); });
            }
        };
        core = new AlertsCore(out, FabricLoader.getInstance().getConfigDir().resolve("reclaimedmarket-alerts.properties"));

        HoverCheck.register(openAuction.getCategory(),core);
        // /rm ... is handled by this mod and is not sent to the server.
        ClientSendMessageEvents.ALLOW_COMMAND.register(command -> {
            String c = command.trim();
            if (!c.equals("rm") && !c.startsWith("rm ")) return true;
            String args = c.substring(2).trim();
            if(args.split(" +",2)[0].equalsIgnoreCase("orders")){
                if(args.equalsIgnoreCase("orders")){
                    var source=mc.getConnection();
                    java.util.concurrent.CompletableFuture.delayedExecutor(120,java.util.concurrent.TimeUnit.MILLISECONDS).execute(()->mc.execute(()->{
                        if(source==mc.getConnection()&&mc.gui.screen()==null){
                            var page=new CoachScreen(hud.coach);
                            page.mode=6;
                            mc.gui.setScreen(page);
                        }
                    }));
                }else hud.coach.orders.command(args,hud.tracker,out::say);
                return false;
            }
            if(args.equalsIgnoreCase("privacy")){
                var source=mc.getConnection();
                java.util.concurrent.CompletableFuture.delayedExecutor(120,java.util.concurrent.TimeUnit.MILLISECONDS).execute(()->mc.execute(()->{
                    if(source==mc.getConnection()&&mc.gui.screen()==null)mc.gui.setScreen(new PrivacyScreen(core,hud));
                }));
                return false;
            }
            if(args.equalsIgnoreCase("coach")||args.equalsIgnoreCase("goal")||args.toLowerCase(java.util.Locale.ROOT).startsWith("goal ")){
                var source=mc.getConnection();
                java.util.concurrent.CompletableFuture.delayedExecutor(120,java.util.concurrent.TimeUnit.MILLISECONDS).execute(()->mc.execute(()->{
                    if(source==mc.getConnection()&&mc.gui.screen()==null)mc.gui.setScreen(new CoachScreen(hud.coach));
                }));
                return false;
            }
            String tool=args.split(" +",2)[0].toLowerCase(java.util.Locale.ROOT);
            if(List.of("tools","check","craft","portfolio","history","sniper","watch","unwatch","sounds").contains(tool)){
                if(tool.equals("portfolio")||tool.equals("history")){
                    String page=args.substring(tool.length()).strip();
                    int number=page.matches("[0-9]{1,6}")?Integer.parseInt(page):1;
                    var source=mc.getConnection();
                    java.util.concurrent.CompletableFuture.delayedExecutor(120,java.util.concurrent.TimeUnit.MILLISECONDS).execute(()->mc.execute(()->{
                        if(source==mc.getConnection()&&mc.gui.screen()==null)
                            mc.gui.setScreen(new LedgerScreen(hud.tracker,null,tool.equals("history"),number));
                    }));
                    return false;
                }
                var stock=new java.util.HashMap<String,Integer>();
                if(tool.equals("craft")&&mc.player!=null&&ItemTips.onHypixel()){
                    for(int i=0;i<36;i++){
                        var stack=mc.player.getInventory().getItem(i);
                        var data=stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
                        if(data==null)continue;
                        var tag=data.copyTag();
                        String id=tag.getCompound("ExtraAttributes").orElse(tag).getStringOr("id","");
                        if(!id.isBlank())stock.merge(id,stack.getCount(),Integer::sum);
                    }
                }
                var source=mc.getConnection();
                Thread worker=new Thread(()->{
                    try{
                        var lines=core.smart(args,stock);
                        mc.execute(()->{if(mc.getConnection()==source)lines.forEach(out::say);});
                    }catch(Exception e){out.say("Could not load this tool. Check the market feed and try again.");}
                },"reclaimed-tools");
                worker.setDaemon(true);worker.start();
                return false;
            }
            boolean alertsMenu = args.equalsIgnoreCase("alerts");
            boolean blocksMenu = args.equalsIgnoreCase("blocks");
            if (args.isEmpty() || args.equalsIgnoreCase("menu") || args.equalsIgnoreCase("bazaar") || alertsMenu || blocksMenu) {
                // Open the settings menu a moment later, so the chat window does not close it again.
                Thread m = new Thread(() -> {
                    try {
                        java.util.Map<String, String> st = core.settings();
                        Thread.sleep(150);
                        mc.execute(() -> {
                            SettingsScreen scr = new SettingsScreen(core, st, hud, alertsMenu);
                            if (blocksMenu) scr.openBlockList("both");
                            if (Msg.openScreen(mc, mc.gui, scr)) {
                                Msg.probeScreen(FabricLoader.getInstance().getConfigDir().resolve("reclaimedmarket-alerts-ui-probe.txt"), scr);
                            } else {
                                out.say("The menu could not open on this version. A report was saved in your config folder.");
                                Msg.reportScreens(FabricLoader.getInstance().getConfigDir().resolve("reclaimedmarket-alerts-menu-debug.txt"), mc, mc.gui);
                            }
                        });
                    } catch (Exception e) { out.say("Could not reach Reclaimed Flip. Check your internet or the url in the config."); }
                }, "reclaimedmarket-menu-open");
                m.setDaemon(true); m.start();
                return false;
            }
            if (args.trim().equalsIgnoreCase("dev")) {
                Link.open(AlertsCore.DEFAULT_URL + "/flips/dev");
                return false;
            }
            if (args.equalsIgnoreCase("diagnostics")) {
                var connection = mc.getConnection();
                Thread report = new Thread(() -> {
                    List<String> lines = core.alertDiagnostics();
                    mc.execute(() -> {
                        if (mc.getConnection() == connection) lines.forEach(out::say);
                    });
                }, "reclaimedmarket-alert-diagnostics");
                report.setDaemon(true);
                report.start();
                return false;
            }
            String[] historyArgs = args.trim().split("\\s+");
            if (historyArgs[0].equalsIgnoreCase("auctionhistory")) {
                if (historyArgs.length > 2 || (historyArgs.length == 2 && !historyArgs[1].matches("[1-9][0-9]{0,8}"))) {
                    out.say("Use /rm auctionhistory or /rm auctionhistory 2.");
                    return false;
                }
                if (mc.player == null || !ItemTips.onHypixel()) {
                    out.say("Join Hypixel with your linked Minecraft account.");
                    return false;
                }
                String key = hud.modKey();
                if (!key.matches("[A-Za-z0-9_-]{16,80}")) {
                    out.say("Save your website mod key in /rm menu → Profit.");
                    return false;
                }
                var player = mc.player.getUUID();
                var connection = mc.getConnection();
                int page = historyArgs.length == 2 ? Integer.parseInt(historyArgs[1]) : 1;
                Thread worker = new Thread(() -> {
                    List<String> history;
                    try {
                        history = core.auctionHistory(player, page, key);
                    } catch (Exception e) {
                        history = List.of("Auction history is temporarily unavailable.");
                    }
                    List<String> result = history;
                    mc.execute(() -> {
                        if (mc.getConnection() == connection && key.equals(hud.modKey())) result.forEach(out::say);
                    });
                }, "reclaimedmarket-auction-history");
                worker.setDaemon(true);
                worker.start();
                return false;
            }
            if (args.trim().equalsIgnoreCase("stats")) {
                final String me = mc.player == null ? "" : mc.player.getUUID().toString();
                Thread st = new Thread(() -> {
                    try {
                        List<String[]> rows = core.stats(me);
                        if (rows.isEmpty()) out.say("No stats yet.");
                        for (String[] r : rows) out.say(r[0].equals("error") ? r[1] : r[0] + ": " + r[1]);
                    } catch (Exception e) { out.say("Could not reach Reclaimed Flip. Check your internet or the url in the config."); }
                }, "reclaimedmarket-stats");
                st.setDaemon(true); st.start();
                return false;
            }
            Thread t = new Thread(() -> { List<String> lines = core.command(args); for (String l : lines) out.say(l); }, "reclaimedmarket-cmd");
            t.setDaemon(true); t.start();
            return false;
        });
        // Bazaar profit tracker and HUD: local only, reads the Bazaar lines already shown in your chat.
        java.nio.file.Path cfg = FabricLoader.getInstance().getConfigDir();
        hud = new BzHud(cfg.resolve("reclaimedmarket-hud.properties"), new BzTracker(cfg.resolve("reclaimedmarket-bazaar-log.tsv"), System.currentTimeMillis()), core::craftRecipe);
        ListingHud listingHud = new ListingHud(core, hud);
        CraftMenuTracker crafts = new CraftMenuTracker(hud);
        try {
            ClientReceiveMessageEvents.Game trackMessage = (message, overlay) -> {
                if (!overlay) {
                    listingHud.onChat(message.getString());
                    message.getString().lines().forEach(line -> {
                        if(mc.player!=null&&ItemTips.onHypixel()){
                            hud.coach.profiles.connect(mc.player.getUUID(),hud.coach);
                            hud.coach.profiles.message(BzTracker.plain(line),hud.coach);
                        }
                        if (CraftChatTracker.saleReceipt(line)) crafts.finish(mc);
                        hud.onChat(line);
                        hud.coach.orders.chat(line,System.currentTimeMillis());
                        if(mc.player!=null&&ItemTips.onHypixel()&&core.shared()&&hud.trackOn()&&hud.matchPurchases())
                            hud.coach.guideChat(line,System.currentTimeMillis());
                    });
                }
            };
            ClientReceiveMessageEvents.GAME.register(trackMessage);
            ClientReceiveMessageEvents.GAME_CANCELED.register(trackMessage::onReceiveGameMessage);
        } catch (Throwable t) { System.out.println("[Reclaimed Flip] Bazaar tracker could not read chat on this version: " + t); }
        hud.coach=new ProfitCoach(cfg.resolve("rf-goal.json"),hud.tracker,core,out);
        core.trackEstimates(hud.tracker);
        hud.register();
        listingHud.register();
        alertClicks.registerScreenEvents();
        String installedVersion = FabricLoader.getInstance().getModContainer("reclaimedmarketalerts")
                .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("");
        ModUpdates updates = new ModUpdates(installedVersion);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if(client.getConnection()==null)hud.coach.profiles.connect(null,hud.coach);
            else if(client.player!=null)hud.coach.profiles.connect(client.player.getUUID(),hud.coach);
            hud.coach.tracking=hud.trackOn()&&hud.matchPurchases();
            hud.coach.tick(client.player!=null&&ItemTips.onHypixel(),System.currentTimeMillis());
            hud.coach.orders.tick(hud.coach.online&&hud.coach.tracking&&hud.coach.goal.enabled?client.getConnection():null,core,System.currentTimeMillis());
            crafts.tick(client);
            alertClicks.connectionChanged(client.getConnection());
            updates.tick(client, version -> showUpdate(client, installedVersion, version));
            openAuctionOnPress(client, openAuction, out);
            listingHud.tick(client);
            hud.updateAuction(core, client, client.player != null && ItemTips.onHypixel()
                    ? client.player.getUUID() : null);
        });
        hud.startSharing(core);
        core.start();
        core.startWatches(ItemTips::onHypixel);
        core.startBidAlerts(ItemTips::onHypixel);
        if (!ItemTips.register(core)) System.out.println("[Reclaimed Flip] Item tooltips are not available on this version. Alerts still work.");
    }

    private void openAuctionOnPress(Minecraft client, KeyMapping key, AlertsCore.Output out) {
        ClientPacketListener connection = client.getConnection();
        if (connection != auctionConnection) {
            auctionConnection = null;
            latestAuctionCommand = null;
        }
        boolean freshPress = key.consumeClick() && !auctionKeyHeld;
        while (key.consumeClick()) {
            // Discard repeats already queued for this key press.
        }
        auctionKeyHeld = key.isDown();
        if (!freshPress || client.player == null || client.gui.screen() != null || !ItemTips.onHypixel()) return;
        if (latestAuctionCommand == null || connection == null) {
            out.say("No Auction House listing alert received in this session.");
            return;
        }
        connection.sendCommand(latestAuctionCommand);
    }

    private static void showUpdate(Minecraft client, String installedVersion, String latestVersion) {
        var discord = Component.literal("[Join Discord]").withStyle(ChatFormatting.AQUA, ChatFormatting.UNDERLINE)
                .withStyle(style -> style.withClickEvent(new ClickEvent.OpenUrl(URI.create(Link.DISCORD)))
                        .withHoverEvent(new HoverEvent.ShowText(Component.literal(
                                "Open chat and right-click to open Reclaimed Flips Discord."))));
        client.gui.hud.getChat().addClientSystemMessage(prefix()
                .append(Component.literal("Your Reclaimed Flip mod is outdated. Installed v" + installedVersion
                                + " · Latest v" + latestVersion + ". Get the update in Discord. ")
                        .withStyle(ChatFormatting.YELLOW))
                .append(discord));
    }

    private static net.minecraft.network.chat.MutableComponent prefix() {
        return Component.literal("[RM] ").withStyle(ChatFormatting.AQUA);
    }
}
