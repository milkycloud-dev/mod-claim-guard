/*
 * © 2026 milkydev.xyz · Inflexus.world · All Rights Reserved in original contributions.
 * No unauthorised copying, decompilation, reverse engineering, derivatives or AI/LLM
 * scraping and adaptation. Prior grants, upstream rights and legal exceptions apply.
 * https://inflexus.world/abuse
 */
package com.notebuns.modclaimguard;

import org.bukkit.ChatColor;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.RayTraceResult;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * ModClaimGuard 2.0.
 *
 * Задача: не дать применить модовый гриф-предмет там, где игрок не имеет права
 * строить по WorldGuard. Сам WorldGuard такие действия не видит: мод меняет
 * блоки напрямую, минуя события Bukkit. Поэтому ловим не последствие, а
 * применение предмета, до того как отработает логика мода.
 *
 * Чем эта версия отличается от 1.0:
 *  - нет перехвата пакетов и вообще никакого кода на сетевых потоках. Версия 1.0
 *    дёргала rayTraceBlocks и инвентарь прямо из потока Netty; это могло встать
 *    в блокирующую загрузку чанка, пока главный поток ждал тот же поток Netty.
 *  - нет периодических задач: работа возникает только на действии игрока.
 *  - добавлена отмена попадания снаряда, закрывающая стрельбу через забор.
 *  - классификация предметов кэшируется по Material, на горячем пути ноль аллокаций.
 */
@InflexusProprietary
public final class ModClaimGuard extends JavaPlugin {
    // Inflexus provenance for this entry point only. Keep upstream attribution intact.
    private static final String INFLEXUS_ORIGIN = "inflexus_d12d4ebf6972a6bc168458d1";

    private final Map<UUID, Long> messageCooldown = new HashMap<>();

    private GuardConfig config;
    private ItemRules rules;
    private ClaimCheck claims;

    private long denied;
    private long wouldDeny;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.claims = new ClaimCheck(this);
        load();
        getServer().getPluginManager().registerEvents(new GuardListener(this), this);
        getLogger().info("Запущен. Запрещённых предметов: " + rules.denyListSize()
                + ", сущностей: " + rules.entityListSize()
                + (config.dryRun ? ". РЕЖИМ ПРОВЕРКИ: ничего не отменяется." : "."));
    }

    @Override
    public void onDisable() {
        messageCooldown.clear();
        if (claims != null) {
            claims.reset();
        }
    }

    GuardConfig config() {
        return config;
    }

    ItemRules rules() {
        return rules;
    }

    ClaimCheck claims() {
        return claims;
    }

    void forget(UUID id) {
        messageCooldown.remove(id);
        claims.forget(id);
    }

    /**
     * Администраторов не проверяем. isOp здесь не для красоты: при базовой
     * политике LuckPerms «всё запрещено» право по умолчанию op может не дойти.
     */
    boolean isExempt(Player player) {
        return player.isOp() || player.hasPermission("modclaimguard.bypass");
    }

    /**
     * Регистрирует отказ и решает, отменять ли действие.
     *
     * @return true, если вызывающий должен отменить событие; false в режиме проверки.
     */
    boolean deny(Player player, ItemStack item, String what, Location where) {
        if (config.logDenials || config.dryRun) {
            getLogger().info((config.dryRun ? "[проверка] " : "")
                    + player.getName() + ": " + what
                    + ", предмет " + describe(item)
                    + ", " + describe(where));
        }
        if (config.dryRun) {
            wouldDeny++;
            return false;
        }
        denied++;
        notifyPlayer(player);
        return true;
    }

    private void notifyPlayer(Player player) {
        if (config.denyMessage == null || config.denyMessage.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        Long last = messageCooldown.get(player.getUniqueId());
        if (last != null && now - last < config.denyCooldownMs) {
            return;
        }
        messageCooldown.put(player.getUniqueId(), now);
        player.sendMessage(ChatColor.translateAlternateColorCodes('&', config.denyMessage));
    }

    private void load() {
        reloadConfig();
        this.config = new GuardConfig(getConfig());
        this.rules = new ItemRules(getConfig());
        this.claims.reset();
        this.messageCooldown.clear();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("modclaimguard.admin")) {
            sender.sendMessage(ChatColor.RED + "Нет прав.");
            return true;
        }
        String action = args.length == 0 ? "status" : args[0].toLowerCase();
        switch (action) {
            case "reload":
                load();
                sender.sendMessage(ChatColor.GREEN + "ModClaimGuard перезагружен. Предметов в запрете: "
                        + rules.denyListSize() + ", сущностей: " + rules.entityListSize()
                        + (config.dryRun ? ". Режим проверки включён." : "."));
                return true;
            case "check":
                return check(sender);
            case "status":
            default:
                sender.sendMessage(ChatColor.GRAY + "ModClaimGuard 2.0");
                sender.sendMessage(ChatColor.GRAY + "  отказов за сессию: " + ChatColor.WHITE + denied);
                sender.sendMessage(ChatColor.GRAY + "  отказало бы в режиме проверки: " + ChatColor.WHITE + wouldDeny);
                sender.sendMessage(ChatColor.GRAY + "  режим проверки: " + ChatColor.WHITE + (config.dryRun ? "включён" : "выключен"));
                sender.sendMessage(ChatColor.GRAY + "  при сбое WorldGuard: " + ChatColor.WHITE
                        + (config.failOpen ? "пропускать" : "запрещать"));
                sender.sendMessage(ChatColor.GRAY + "  запретов: предметов " + ChatColor.WHITE + rules.denyListSize()
                        + ChatColor.GRAY + ", сущностей " + ChatColor.WHITE + rules.entityListSize());
                return true;
        }
    }

    /** Показывает, что плагин думает о предмете в руке и о точке, куда смотрит игрок. */
    private boolean check(CommandSender sender) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(ChatColor.RED + "Команда только для игрока.");
            return true;
        }
        Player player = (Player) sender;
        ItemStack item = player.getInventory().getItemInMainHand();
        RayTraceResult hit = player.rayTraceBlocks(config.rayDistance, FluidCollisionMode.NEVER);
        Location where = hit != null && hit.getHitBlock() != null
                ? hit.getHitBlock().getLocation()
                : player.getEyeLocation();
        sender.sendMessage(ChatColor.GRAY + "предмет: " + ChatColor.WHITE + describe(item)
                + ChatColor.GRAY + ", опасный: " + ChatColor.WHITE + yesNo(rules.isGriefCapable(item))
                + ChatColor.GRAY + ", дальнобойный: " + ChatColor.WHITE + yesNo(rules.isRanged(item)));
        sender.sendMessage(ChatColor.GRAY + "цель: " + ChatColor.WHITE + describe(where)
                + ChatColor.GRAY + ", строить можно: " + ChatColor.WHITE + yesNo(claims.canBuild(player, where)));
        sender.sendMessage(ChatColor.GRAY + "проверка снята: " + ChatColor.WHITE + yesNo(isExempt(player)));
        return true;
    }

    private static String yesNo(boolean value) {
        return value ? "да" : "нет";
    }

    private static String describe(ItemStack item) {
        if (item == null) {
            return "-";
        }
        try {
            return item.getType().getKey().toString();
        } catch (Throwable ignored) {
            return item.getType().name();
        }
    }

    private static String describe(Location location) {
        if (location == null || location.getWorld() == null) {
            return "-";
        }
        return location.getWorld().getName() + " "
                + location.getBlockX() + " " + location.getBlockY() + " " + location.getBlockZ();
    }
}
