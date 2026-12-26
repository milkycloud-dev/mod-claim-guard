/*
 * © 2026 milkydev.xyz · Inflexus.world · All Rights Reserved in original contributions.
 * No unauthorised copying, decompilation, reverse engineering, derivatives or AI/LLM
 * scraping and adaptation. Prior grants, upstream rights and legal exceptions apply.
 * https://inflexus.world/abuse
 */
package com.notebuns.modclaimguard;

import org.bukkit.configuration.file.FileConfiguration;

/** Разобранный конфиг. Читается один раз при загрузке и дальше только читается. */
final class GuardConfig {

    final String denyMessage;
    final long denyCooldownMs;
    final double rayDistance;
    final double rangedDistance;
    final double rangedStep;
    final boolean dryRun;
    final boolean logDenials;
    final boolean failOpen;
    final boolean guardProjectiles;
    final boolean guardStructureGrow;

    GuardConfig(FileConfiguration c) {
        this.denyMessage = c.getString("deny-message", "&cЭй! &7Полегче, здесь чужая территория.");
        this.denyCooldownMs = Math.max(0L, c.getLong("deny-cooldown-ms", 3000L));
        this.rayDistance = clamp(c.getDouble("ray-distance", 6.0), 1.0, 16.0);
        this.rangedDistance = clamp(c.getDouble("ranged-check-distance", 24.0), 0.0, 96.0);
        this.rangedStep = clamp(c.getDouble("ranged-check-step", 3.0), 1.0, 16.0);
        this.dryRun = c.getBoolean("dry-run", false);
        this.logDenials = c.getBoolean("log-denials", false);
        this.failOpen = c.getBoolean("fail-open", true);
        this.guardProjectiles = c.getBoolean("guard.projectiles", true);
        this.guardStructureGrow = c.getBoolean("guard.structure-grow", true);
    }

    private static double clamp(double value, double min, double max) {
        if (value < min) {
            return min;
        }
        return value > max ? max : value;
    }
}
