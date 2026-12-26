/*
 * © 2026 milkydev.xyz · Inflexus.world · All Rights Reserved in original contributions.
 * No unauthorised copying, decompilation, reverse engineering, derivatives or AI/LLM
 * scraping and adaptation. Prior grants, upstream rights and legal exceptions apply.
 * https://inflexus.world/abuse
 */
package com.notebuns.modclaimguard;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Единственное место, где плагин разговаривает с WorldGuard.
 *
 * Вызывается только с главного потока. Обёртка LocalPlayer кэшируется на время
 * сессии игрока: wrapPlayer создаёт новый объект на каждый вызов, а мы спрашиваем
 * по несколько точек за одно действие.
 */
final class ClaimCheck {

    private static final long COMPLAIN_INTERVAL_MS = 60_000L;

    private final ModClaimGuard plugin;
    private final Map<UUID, LocalPlayer> wrapped = new ConcurrentHashMap<>();
    private RegionContainer container;
    private long lastComplaint;

    ClaimCheck(ModClaimGuard plugin) {
        this.plugin = plugin;
    }

    /** true, если игроку можно строить в этой точке (или проверить не удалось и включён fail-open). */
    boolean canBuild(Player player, Location location) {
        if (location == null || location.getWorld() == null) {
            return true;
        }
        try {
            LocalPlayer local = wrapped.get(player.getUniqueId());
            if (local == null) {
                local = WorldGuardPlugin.inst().wrapPlayer(player);
                wrapped.put(player.getUniqueId(), local);
            }
            if (container == null) {
                container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            }
            return container.createQuery().testBuild(BukkitAdapter.adapt(location), local);
        } catch (Throwable failure) {
            container = null;
            complain(failure);
            return plugin.config().failOpen;
        }
    }

    void forget(UUID id) {
        wrapped.remove(id);
    }

    void reset() {
        wrapped.clear();
        container = null;
    }

    /**
     * Молчаливый отказ WorldGuard: ровно тот случай, когда сервер думает,
     * что защищён, а на деле нет. Поэтому жалуемся в консоль, но не чаще раза
     * в минуту, чтобы не залить лог.
     */
    private void complain(Throwable failure) {
        long now = System.currentTimeMillis();
        if (now - lastComplaint < COMPLAIN_INTERVAL_MS) {
            return;
        }
        lastComplaint = now;
        plugin.getLogger().log(Level.SEVERE, "WorldGuard недоступен, приваты сейчас "
                + (plugin.config().failOpen ? "НЕ защищены" : "закрыты для гриф-предметов")
                + ": " + failure, failure);
    }
}
