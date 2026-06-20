package ru.valkris.prolog;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class SecretManager {
    private final PrologPlugin plugin;
    
    public static class SecretData {
        public final Location loc;
        public final String displayName;
        public SecretData(Location loc, String displayName) {
            this.loc = loc;
            this.displayName = displayName;
        }
    }
    
    private final Map<String, SecretData> secrets = new HashMap<>();
    private final Map<UUID, BlockDisplay> activeGlows = new HashMap<>();

    public SecretManager(PrologPlugin plugin) {
        this.plugin = plugin;
        loadSecrets();
        startHoverTask();
    }

    public void loadSecrets() {
        secrets.clear();
        if (plugin.getConfig().contains("secrets")) {
            for (String key : plugin.getConfig().getConfigurationSection("secrets").getKeys(false)) {
                String worldName = plugin.getConfig().getString("secrets." + key + ".world", "world");
                org.bukkit.World world = Bukkit.getWorld(worldName);
                if (world != null) {
                    double x = plugin.getConfig().getDouble("secrets." + key + ".x");
                    double y = plugin.getConfig().getDouble("secrets." + key + ".y");
                    double z = plugin.getConfig().getDouble("secrets." + key + ".z");
                    String name = plugin.getConfig().getString("secrets." + key + ".name", key);
                    secrets.put(key, new SecretData(new Location(world, x, y, z), name));
                }
            }
        }
    }

    public void addSecret(String displayName, Location loc) {
        String key = loc.getWorld().getName() + "_" + loc.getBlockX() + "_" + loc.getBlockY() + "_" + loc.getBlockZ();
        plugin.getConfig().set("secrets." + key + ".world", loc.getWorld().getName());
        plugin.getConfig().set("secrets." + key + ".x", loc.getBlockX());
        plugin.getConfig().set("secrets." + key + ".y", loc.getBlockY());
        plugin.getConfig().set("secrets." + key + ".z", loc.getBlockZ());
        plugin.getConfig().set("secrets." + key + ".name", displayName);
        plugin.saveConfig();
        secrets.put(key, new SecretData(new Location(loc.getWorld(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()), displayName));
    }
    
    public boolean removeSecret(Location loc) {
        String id = getSecretIdAt(loc);
        if (id != null) {
            plugin.getConfig().set("secrets." + id, null);
            plugin.saveConfig();
            secrets.remove(id);
            
            // Удаляем активные подсветки, чтобы они не зависли
            for (BlockDisplay bd : activeGlows.values()) {
                if (bd != null) bd.remove();
            }
            activeGlows.clear();
            return true;
        }
        return false;
    }

    public String getSecretIdAt(Location loc) {
        for (Map.Entry<String, SecretData> entry : secrets.entrySet()) {
            Location sLoc = entry.getValue().loc;
            if (sLoc.getWorld().equals(loc.getWorld()) &&
                sLoc.getBlockX() == loc.getBlockX() &&
                sLoc.getBlockY() == loc.getBlockY() &&
                sLoc.getBlockZ() == loc.getBlockZ()) {
                return entry.getKey();
            }
        }
        return null;
    }

    private void startHoverTask() {
        new BukkitRunnable() {
            @Override
            public void run() {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    org.bukkit.block.Block target = player.getTargetBlockExact(4);
                    String secretId = null;

                    if (target != null) {
                        Location bLoc = target.getLocation();
                        if (bLoc.clone().add(0.5, 0.5, 0.5).distance(player.getEyeLocation()) <= 3.5) {
                            secretId = getSecretIdAt(bLoc);
                        }
                    }

                    UUID uuid = player.getUniqueId();
                    boolean found = secretId != null && plugin.getProgressManager().hasFoundSecret(uuid, secretId);

                    if (secretId != null && !found) {
                        BlockDisplay current = activeGlows.get(uuid);
                        if (current == null || !current.getLocation().getBlock().equals(target)) {
                            if (current != null) current.remove();

                            Location spawnLoc = target.getLocation();
                            BlockDisplay display = (BlockDisplay) spawnLoc.getWorld().spawnEntity(spawnLoc, EntityType.BLOCK_DISPLAY);
                            display.setBlock(target.getBlockData());
                            display.setGlowing(true);
                            display.setPersistent(false);
                            display.setCustomName("PrologSecretGlow");
                            
                            // ФИКС ЧЕРНОГО БЛОКА:
                            // Целые блоки внутри имеют уровень освещения 0. 
                            // Переопределяем яркость нашей голограммы на максимум, чтобы она светилась!
                            display.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
                            
                            // Делаем обводку чуть-чуть больше блока, чтобы не было мерцания текстур (Z-fighting)
                            try {
                                display.setTransformation(new Transformation(
                                    new Vector3f(-0.005f, -0.005f, -0.005f),
                                    new Quaternionf(),
                                    new Vector3f(1.01f, 1.01f, 1.01f),
                                    new Quaternionf()
                                ));
                            } catch (Throwable ignored) {} 

                            for (Player other : Bukkit.getOnlinePlayers()) {
                                if (!other.equals(player)) {
                                    other.hideEntity(plugin, display);
                                }
                            }
                            activeGlows.put(uuid, display);
                        }
                    } else {
                        BlockDisplay current = activeGlows.remove(uuid);
                        if (current != null) current.remove();
                    }
                }
            }
        }.runTaskTimer(plugin, 0L, 3L);
    }

    public boolean onInteract(Player player, org.bukkit.block.Block block) {
        String secretId = getSecretIdAt(block.getLocation());
        if (secretId != null) {
            UUID uuid = player.getUniqueId();
            if (!plugin.getProgressManager().hasFoundSecret(uuid, secretId)) {
                plugin.getProgressManager().addFoundSecret(uuid, secretId);
                
                String displayName = secrets.get(secretId).displayName;
                
                player.sendTitle(ChatColor.GOLD + "✦ СЕКРЕТ НАЙДЕН ✦", ChatColor.GREEN + "+2000 Денег", 10, 60, 20);
                
                player.sendMessage("");
                player.sendMessage(ChatColor.GOLD + " ✦ " + ChatColor.WHITE + "Вы открыли секрет: " + ChatColor.YELLOW + displayName);
                player.sendMessage(ChatColor.GREEN + " ✦ " + ChatColor.WHITE + "Награда: " + ChatColor.GREEN + "2000 Денег " + ChatColor.GRAY + "(будет выдаваться в будущем)");
                player.sendMessage("");
                
                player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.5f, 1.5f);
                
                Location loc = block.getLocation().add(0.5, 0.5, 0.5);
                player.spawnParticle(org.bukkit.Particle.TOTEM, loc, 50, 0.3, 0.3, 0.3, 0.1);
                player.spawnParticle(org.bukkit.Particle.END_ROD, loc, 30, 0.2, 0.5, 0.2, 0.05);
                player.spawnParticle(org.bukkit.Particle.VILLAGER_HAPPY, loc, 20, 0.5, 0.5, 0.5, 0);
                
                BlockDisplay current = activeGlows.remove(uuid);
                if (current != null) current.remove();
            } else {
                player.sendMessage(ChatColor.GRAY + "Вы уже находили эту секретку.");
            }
            return true;
        }
        return false;
    }
    
    public void cleanupPlayer(Player player) {
        BlockDisplay current = activeGlows.remove(player.getUniqueId());
        if (current != null) current.remove();
    }
}
