/*
 * © 2026 milkydev.xyz · Inflexus.world · All Rights Reserved in original contributions.
 * No unauthorised copying, decompilation, reverse engineering, derivatives or AI/LLM
 * scraping and adaptation. Prior grants, upstream rights and legal exceptions apply.
 * https://inflexus.world/abuse
 */
package com.notebuns.modclaimguard;

import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Решает, опасен ли предмет и бьёт ли он на расстоянии.
 *
 * Разбор ключа предмета стоит аллокации NamespacedKey, поэтому ответ для
 * каждого Material считается один раз и дальше берётся из кэша. На горячем
 * пути остаётся один поиск в хэш-таблице и ни одной аллокации.
 */
final class ItemRules {

    private static final String VANILLA = "minecraft";

    private final Set<String> allowExact = new HashSet<>();
    private final Set<String> allowNamespaces = new HashSet<>();
    private final Set<String> denyExact = new HashSet<>();
    private final Set<String> denyNamespaces = new HashSet<>();
    private final Set<String> rangedExact = new HashSet<>();
    private final Set<String> rangedNamespaces = new HashSet<>();
    private final Set<String> deniedEntities = new HashSet<>();
    private final boolean denyUnknownModded;

    private final Map<Material, Boolean> griefCache = new ConcurrentHashMap<>();
    private final Map<Material, Boolean> rangedCache = new ConcurrentHashMap<>();
    private final Map<EntityType, Boolean> entityCache = new ConcurrentHashMap<>();

    ItemRules(FileConfiguration c) {
        fill(c.getStringList("allow-items"), allowExact, allowNamespaces);
        fill(c.getStringList("force-deny-items"), denyExact, denyNamespaces);
        fill(c.getStringList("ranged-items"), rangedExact, rangedNamespaces);
        for (String raw : c.getStringList("force-deny-entities")) {
            String key = normalize(raw);
            if (key != null) {
                deniedEntities.add(key);
            }
        }
        this.denyUnknownModded = !"allow".equalsIgnoreCase(c.getString("unknown-modded-items", "deny"));
    }

    int denyListSize() {
        return denyExact.size() + denyNamespaces.size();
    }

    int entityListSize() {
        return deniedEntities.size();
    }

    boolean isGriefCapable(ItemStack stack) {
        if (stack == null) {
            return false;
        }
        Material material = stack.getType();
        if (material == Material.AIR) {
            return false;
        }
        Boolean cached = griefCache.get(material);
        if (cached != null) {
            return cached;
        }
        boolean value = computeGrief(material);
        griefCache.put(material, value);
        return value;
    }

    boolean isRanged(ItemStack stack) {
        if (stack == null || rangedExact.isEmpty() && rangedNamespaces.isEmpty()) {
            return false;
        }
        Material material = stack.getType();
        Boolean cached = rangedCache.get(material);
        if (cached != null) {
            return cached;
        }
        String key = keyOf(material);
        boolean value = key != null
                && (rangedExact.contains(key) || rangedNamespaces.contains(namespaceOf(key)));
        rangedCache.put(material, value);
        return value;
    }

    boolean isDeniedEntity(Entity entity) {
        if (entity == null || deniedEntities.isEmpty()) {
            return false;
        }
        EntityType type = entity.getType();
        Boolean cached = entityCache.get(type);
        if (cached != null) {
            return cached;
        }
        boolean value = false;
        try {
            value = deniedEntities.contains(type.getKey().toString());
        } catch (Throwable ignored) {
            // Гибридное ядро может не отдать ключ для модовой сущности, тогда пропускаем.
        }
        entityCache.put(type, value);
        return value;
    }

    /**
     * Порядок важен: явные списки из конфига идут первыми, потом ванильные
     * заведомо опасные предметы, потом заведомо безобидные, и только затем
     * общие правила. Иначе, например, плод коруса попал бы в «съедобное»
     * и проскочил бы мимо запрета.
     */
    private boolean computeGrief(Material material) {
        String key = keyOf(material);
        String namespace = key == null ? VANILLA : namespaceOf(key);

        if (key != null && (allowExact.contains(key) || allowNamespaces.contains(namespace))) {
            return false;
        }
        if (key != null && (denyExact.contains(key) || denyNamespaces.contains(namespace))) {
            return true;
        }

        String name = material.name();
        if (name.endsWith("_BUCKET") || name.endsWith("_SPAWN_EGG")) {
            return true;
        }
        switch (material) {
            case FLINT_AND_STEEL:
            case FIRE_CHARGE:
            case BONE_MEAL:
            case END_CRYSTAL:
            case CHORUS_FRUIT:
                return true;
            default:
                break;
        }

        if (name.startsWith("MUSIC_DISC") || name.endsWith("_BOAT") || name.endsWith("_RAFT")) {
            return false;
        }
        if (safeIsEdible(material)) {
            return false;
        }

        if (!VANILLA.equals(namespace)) {
            return denyUnknownModded;
        }
        return safeIsBlock(material);
    }

    private void fill(List<String> raw, Set<String> exact, Set<String> namespaces) {
        for (String line : raw) {
            String key = normalize(line);
            if (key == null) {
                continue;
            }
            if (key.endsWith(":*")) {
                namespaces.add(key.substring(0, key.length() - 2));
            } else {
                exact.add(key);
            }
        }
    }

    private static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String key = raw.trim().toLowerCase(Locale.ROOT);
        if (key.isEmpty()) {
            return null;
        }
        return key.indexOf(':') < 0 ? VANILLA + ':' + key : key;
    }

    private static String namespaceOf(String key) {
        int colon = key.indexOf(':');
        return colon < 0 ? VANILLA : key.substring(0, colon);
    }

    private static String keyOf(Material material) {
        try {
            return material.getKey().toString();
        } catch (Throwable ignored) {
            // Legacy-материалы ключа не имеют.
            return null;
        }
    }

    private static boolean safeIsEdible(Material material) {
        try {
            return material.isEdible();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean safeIsBlock(Material material) {
        try {
            return material.isBlock();
        } catch (Throwable ignored) {
            return false;
        }
    }
}
