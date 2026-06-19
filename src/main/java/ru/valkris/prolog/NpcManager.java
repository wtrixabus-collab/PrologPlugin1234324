package ru.valkris.prolog;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Управляет NPC без зависимостей от сторонних плагинов.
 * Работает с любым NPC плагином (FancyNpcs, Citizens, ZNPCsPlus)
 * через UUID сущности — находит её в мире и слушает клики рядом.
 */
public class NpcManager {

    private final PrologPlugin plugin;

    private UUID strangerUUID = null;
    private UUID elderUUID    = null;

    public NpcManager(PrologPlugin plugin) {
        this.plugin = plugin;
        loadFromConfig();
    }

    // ==============================
    //   ЗАГРУЗКА UUID ИЗ КОНФИГА
    // ==============================
    public void loadFromConfig() {
        String sUUID = plugin.getConfig().getString("npc.stranger_uuid", "");
        String eUUID = plugin.getConfig().getString("npc.elder_uuid", "");

        if (!sUUID.isEmpty()) {
            try { strangerUUID = UUID.fromString(sUUID); } catch (Exception ignored) {}
        }
        if (!eUUID.isEmpty()) {
            try { elderUUID = UUID.fromString(eUUID); } catch (Exception ignored) {}
        }

        if (strangerUUID != null) plugin.getLogger().info("NPC Незнакомец: " + strangerUUID);
        if (elderUUID    != null) plugin.getLogger().info("NPC Старейшина: " + elderUUID);
    }

    // ==============================
    //   РЕГИСТРАЦИЯ NPC
    // ==============================

    /** Найти ближайшую сущность к игроку и назначить роль */
    public boolean registerNearest(Player admin, String role) {
        Entity nearest = findNearestEntity(admin.getLocation(), 5.0);
        if (nearest == null) {
            admin.sendMessage(ChatColor.RED + "Нет NPC рядом! Подойди ближе (в радиусе 5 блоков).");
            return false;
        }

        UUID uuid = nearest.getUniqueId();

        if (role.equals("stranger")) {
            strangerUUID = uuid;
            plugin.getConfig().set("npc.stranger_uuid", uuid.toString());
        } else if (role.equals("elder")) {
            elderUUID = uuid;
            plugin.getConfig().set("npc.elder_uuid", uuid.toString());
        } else {
            admin.sendMessage(ChatColor.RED + "Роль: stranger или elder");
            return false;
        }

        plugin.saveConfig();
        admin.sendMessage(ChatColor.GREEN + "NPC [" + nearest.getName() + "] → роль: " + role);
        admin.sendMessage(ChatColor.GRAY  + "UUID: " + uuid);
        return true;
    }

    // ==============================
    //   ПРОВЕРКА КЛИКА ПО NPC
    // ==============================

    /** Игрок кликнул по сущности — определяем роль */
    public String getRoleByEntity(Entity entity) {
        UUID uuid = entity.getUniqueId();
        if (strangerUUID != null && strangerUUID.equals(uuid)) return "stranger";
        if (elderUUID    != null && elderUUID.equals(uuid))    return "elder";
        return null;
    }

    /** Игрок кликнул по сущности — определяем роль по близости (запасной вариант) */
    public String getRoleByProximity(Location playerLoc) {
        double radius = plugin.getConfig().getDouble("npc_interact_radius", 3.0);

        if (strangerUUID != null) {
            Entity e = Bukkit.getEntity(strangerUUID);
            if (e != null && e.getLocation().distance(playerLoc) <= radius) return "stranger";
        }
        if (elderUUID != null) {
            Entity e = Bukkit.getEntity(elderUUID);
            if (e != null && e.getLocation().distance(playerLoc) <= radius) return "elder";
        }
        return null;
    }

    // ==============================
    //   ПОВОРОТ NPC К ИГРОКУ
    // ==============================
    public void lookAt(String role, Location target) {
        UUID uuid = role.equals("stranger") ? strangerUUID : elderUUID;
        if (uuid == null) return;

        Entity entity = Bukkit.getEntity(uuid);
        if (entity == null) return;

        // Поворачиваем NPC сущность в сторону игрока
        Location npcLoc = entity.getLocation();
        double dx = target.getX() - npcLoc.getX();
        double dz = target.getZ() - npcLoc.getZ();
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        npcLoc.setYaw(yaw);
        entity.teleport(npcLoc);
    }

    // ==============================
    //   КООРДИНАТЫ NPC (для поворота камеры)
    // ==============================
    public Location getNpcLocation(String role) {
        UUID uuid = role.equals("stranger") ? strangerUUID : elderUUID;
        if (uuid == null) return null;
        Entity entity = Bukkit.getEntity(uuid);
        return entity != null ? entity.getLocation() : null;
    }

    // ==============================
    //   ВСПОМОГАТЕЛЬНОЕ
    // ==============================
    private Entity findNearestEntity(Location loc, double radius) {
        Entity nearest = null;
        double minDist = radius;

        for (Entity e : loc.getWorld().getNearbyEntities(loc, radius, radius, radius)) {
            if (e instanceof Player) continue; // пропускаем игроков
            double dist = e.getLocation().distance(loc);
            if (dist < minDist) {
                minDist = dist;
                nearest = e;
            }
        }
        return nearest;
    }

    public boolean isConfigured() {
        return strangerUUID != null && elderUUID != null;
    }
}
