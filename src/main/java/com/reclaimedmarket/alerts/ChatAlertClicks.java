package com.reclaimedmarket.alerts;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.ClickEvent;

import java.util.LinkedHashMap;
import java.util.UUID;

/** Routes clicks on locally generated market links through Minecraft's chat screen. */
final class ChatAlertClicks {
    private static final String PREFIX = "/rm alert-link ";
    private static final int HISTORY_LIMIT = 128;

    private record Target(String command, boolean fill) {}

    private final LinkedHashMap<String, Target> links = new LinkedHashMap<>();
    private ClientPacketListener connection;

    void registerScreenEvents() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (screen instanceof ChatScreen)
                ScreenMouseEvents.allowMouseClick(screen).register((current, event) ->
                        !(current instanceof ChatScreen chat) || !click(client, chat, event));
        });
    }

    ClickEvent registerLink(ClientPacketListener source, String command, boolean fill) {
        String marketCommand = AlertsCore.marketCommand(command);
        if (source == null || marketCommand == null) return null;
        connectionChanged(source);
        String link = PREFIX + UUID.randomUUID();
        links.put(link, new Target("/" + marketCommand, fill));
        if (links.size() > HISTORY_LIMIT) links.pollFirstEntry();
        return new ClickEvent.SuggestCommand(link);
    }

    void connectionChanged(ClientPacketListener current) {
        if (current != connection) {
            connection = current;
            links.clear();
        }
    }

    boolean click(Minecraft client, ChatScreen screen, MouseButtonEvent event) {
        if ((event.button() != 0 && event.button() != 1) || links.isEmpty() || client.player == null) return false;
        var abilities = client.player.chatAbilities();
        var mode = abilities.hasAnyRestrictions()
                ? ChatComponent.DisplayMode.FOREGROUND_RESTRICTED : ChatComponent.DisplayMode.FOREGROUND;
        var finder = new ActiveTextCollector.ClickableStyleFinder(client.font, (int) event.x(), (int) event.y());
        var hud = client.gui.hud;
        hud.getChat().captureClickableText(finder, screen.height, hud.getGuiTicks(), mode);
        var style = finder.result();
        return style != null && useLink(client, screen, style.getClickEvent());
    }

    boolean useLink(Minecraft client, ChatScreen screen, ClickEvent event) {
        if (!(event instanceof ClickEvent.SuggestCommand suggestion) || !suggestion.command().startsWith(PREFIX))
            return false;
        Target target = links.get(suggestion.command());
        if (target != null && connection != null && client.getConnection() == connection
                && client.player != null && client.player.chatAbilities().canSendCommands() && ItemTips.onHypixel()) {
            if (target.fill()) {
                screen.insertText(target.command(), true);
            } else {
                screen.handleChatInput(target.command(), true);
                if (client.gui.screen() == screen) screen.onClose();
            }
        }
        return true;
    }
}
