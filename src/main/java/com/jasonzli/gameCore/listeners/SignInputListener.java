package com.jasonzli.gameCore.listeners;

import com.jasonzli.gameCore.GameCore;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;

public class SignInputListener implements Listener {

    private final GameCore plugin;

    public SignInputListener(GameCore plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSignChange(SignChangeEvent event) {
        if (plugin == null || event == null) return;
    }
}
