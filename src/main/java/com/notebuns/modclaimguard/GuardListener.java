/*
 * © 2026 milkydev.xyz · Inflexus.world · All Rights Reserved in original contributions.
 * No unauthorised copying, decompilation, reverse engineering, derivatives or AI/LLM
 * scraping and adaptation. Prior grants, upstream rights and legal exceptions apply.
 * https://inflexus.world/abuse
 */
package com.notebuns.modclaimguard;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.StructureGrowEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * Все проверки плагина. Каждый обработчик висит на действии игрока, а не на
 * тике мира: пока никто ничего не делает, плагин не стоит серверу ничего.
 *
 * Намеренно НЕ слушаем EntitySpawnEvent, BlockFromToEvent и BlockFormEvent:
 * они срабатывают тысячи раз в секунду, а всё, что нам от них нужно, уже
 * закрыто обработчиками применения предмета и снарядов.
 *
 * Взрывы тоже не трогаем: по ним идёт отдельное расследование, не хочу
 * смешивать два изменения поведения.
 */
final class GuardListener implements Listener {

    private final ModClaimGuard plugin;

    /** Переиспользуемая точка для проверки вдоль взгляда, чтобы не мусорить в heap. */
    private final Location probe = new Location(null, 0, 0, 0);

    GuardListener(ModClaimGuard plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        ItemStack item = event.getItem();
        if (!plugin.rules().isGriefCapable(item)) {
            return;
        }
        Player player = event.getPlayer();
        if (plugin.isExempt(player)) {
            return;
        }

        Location target;
        Block clicked = event.getClickedBlock();
        if (clicked != null) {
            target = protectedAt(player, clicked, event.getBlockFace());
        } else {
            target = protectedAhead(player, item);
        }
        if (target == null) {
            return;
        }

        if (plugin.deny(player, item, "применение предмета", target)) {
            event.setCancelled(true);
            // Одного setCancelled мало: без этих двух строк гибридное ядро всё
            // ещё может дать моду отработать Item.use.
            event.setUseItemInHand(Event.Result.DENY);
            event.setUseInteractedBlock(Event.Result.DENY);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        ItemStack item = event.getHand() == EquipmentSlot.OFF_HAND
                ? player.getInventory().getItemInOffHand()
                : player.getInventory().getItemInMainHand();
        if (!plugin.rules().isGriefCapable(item) || plugin.isExempt(player)) {
            return;
        }
        Location where = event.getRightClicked().getLocation();
        if (plugin.claims().canBuild(player, where)) {
            return;
        }
        if (plugin.deny(player, item, "применение по сущности", where)) {
            event.setCancelled(true);
        }
    }

    /** Ловит и BlockMultiPlaceEvent: он наследник и делит тот же список обработчиков. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent event) {
        ItemStack item = event.getItemInHand();
        if (!plugin.rules().isGriefCapable(item)) {
            return;
        }
        Player player = event.getPlayer();
        if (plugin.isExempt(player)) {
            return;
        }
        Location where = event.getBlock().getLocation();
        if (plugin.claims().canBuild(player, where)) {
            return;
        }
        if (plugin.deny(player, item, "установка блока", where)) {
            event.setCancelled(true);
        }
    }

    /**
     * Ставим ограничение только на сущности из списка. Иначе плагин начал бы
     * запрещать то, что WorldGuard флагами разрешает: лодки, вагонетки.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onEntityPlace(EntityPlaceEvent event) {
        Player player = event.getPlayer();
        if (player == null || !plugin.rules().isDeniedEntity(event.getEntity()) || plugin.isExempt(player)) {
            return;
        }
        Location where = event.getEntity().getLocation();
        if (plugin.claims().canBuild(player, where)) {
            return;
        }
        if (plugin.deny(player, null, "установка сущности", where)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onProjectileLaunch(ProjectileLaunchEvent event) {
        if (!plugin.config().guardProjectiles) {
            return;
        }
        Projectile projectile = event.getEntity();
        if (!plugin.rules().isDeniedEntity(projectile)) {
            return;
        }
        Player shooter = shooterOf(projectile);
        if (shooter == null || plugin.isExempt(shooter)) {
            return;
        }
        Location where = projectile.getLocation();
        if (plugin.claims().canBuild(shooter, where)) {
            return;
        }
        if (plugin.deny(shooter, null, "запуск снаряда", where)) {
            event.setCancelled(true);
        }
    }

    /**
     * Главная защита от стрельбы через забор: сам выстрел снаружи законен,
     * а вот попадание в чужой участок уже нет.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onProjectileHit(ProjectileHitEvent event) {
        if (!plugin.config().guardProjectiles) {
            return;
        }
        Projectile projectile = event.getEntity();
        if (!plugin.rules().isDeniedEntity(projectile)) {
            return;
        }
        Player shooter = shooterOf(projectile);
        if (shooter == null || plugin.isExempt(shooter)) {
            return;
        }
        Location where;
        if (event.getHitBlock() != null) {
            where = event.getHitBlock().getLocation();
        } else if (event.getHitEntity() != null) {
            where = event.getHitEntity().getLocation();
        } else {
            where = projectile.getLocation();
        }
        if (plugin.claims().canBuild(shooter, where)) {
            return;
        }
        if (plugin.deny(shooter, null, "попадание снаряда", where)) {
            event.setCancelled(true);
            projectile.remove();
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onStructureGrow(StructureGrowEvent event) {
        if (!plugin.config().guardStructureGrow) {
            return;
        }
        Player player = event.getPlayer();
        if (player == null || plugin.isExempt(player)) {
            return;
        }
        Location where = event.getLocation();
        if (plugin.claims().canBuild(player, where)) {
            return;
        }
        if (plugin.deny(player, null, "рост дерева", where)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        plugin.forget(event.getPlayer().getUniqueId());
    }

    private Player shooterOf(Projectile projectile) {
        ProjectileSource source = projectile.getShooter();
        return source instanceof Player ? (Player) source : null;
    }

    /** Кликнули по блоку: смотрим и сам блок, и клетку, куда предмет мог бы поставить. */
    private Location protectedAt(Player player, Block clicked, BlockFace face) {
        Location at = clicked.getLocation();
        if (!plugin.claims().canBuild(player, at)) {
            return at;
        }
        if (face == null) {
            return null;
        }
        Location side = clicked.getRelative(face).getLocation();
        return plugin.claims().canBuild(player, side) ? null : side;
    }

    /**
     * Кликнули в воздух, и цели в событии нет. Сначала короткий луч по блокам,
     * а для дальнобойных предметов ещё редкая цепочка точек вдоль взгляда.
     * Точки проверяются без обращения к миру: WorldGuard спрашивают о координатах.
     */
    private Location protectedAhead(Player player, ItemStack item) {
        GuardConfig config = plugin.config();
        RayTraceResult hit = player.rayTraceBlocks(config.rayDistance, FluidCollisionMode.NEVER);
        if (hit != null && hit.getHitBlock() != null) {
            // Упёрлись в блок, дальше луч всё равно не летит.
            return protectedAt(player, hit.getHitBlock(), hit.getHitBlockFace());
        }

        Location eye = player.getEyeLocation();
        if (!plugin.claims().canBuild(player, eye)) {
            return eye;
        }
        if (config.rangedDistance <= 0 || !plugin.rules().isRanged(item)) {
            return null;
        }

        Vector direction = eye.getDirection();
        probe.setWorld(eye.getWorld());
        for (double distance = config.rangedStep; distance <= config.rangedDistance; distance += config.rangedStep) {
            probe.setX(eye.getX() + direction.getX() * distance);
            probe.setY(eye.getY() + direction.getY() * distance);
            probe.setZ(eye.getZ() + direction.getZ() * distance);
            if (!plugin.claims().canBuild(player, probe)) {
                return probe.clone();
            }
        }
        return null;
    }
}
