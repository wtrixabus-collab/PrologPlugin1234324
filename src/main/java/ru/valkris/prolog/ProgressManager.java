package ru.valkris.prolog;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.UUID;

public class ProgressManager {
    private final PrologPlugin plugin;
    private File file;
    private YamlConfiguration config;

    public ProgressManager(PrologPlugin plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "players.yml");
        if (!file.exists()) {
            try { file.createNewFile(); } catch (IOException ignored) {}
        }
        config = YamlConfiguration.loadConfiguration(file);
    }

    public void setPhase(UUID uuid, String phase) {
        config.set(uuid.toString() + ".phase", phase);
        try { config.save(file); } catch (IOException ignored) {}
    }

    public String getPhase(UUID uuid) {
        if (plugin.getPrologManager().hasCompleted(uuid)) return "COMPLETED";
        return config.getString(uuid.toString() + ".phase", "NONE");
    }

    public boolean hasFoundSecret(UUID uuid, String secretName) {
        java.util.List<String> found = config.getStringList(uuid.toString() + ".secrets");
        return found.contains(secretName);
    }

    public void addFoundSecret(UUID uuid, String secretName) {
        java.util.List<String> found = config.getStringList(uuid.toString() + ".secrets");
        if (!found.contains(secretName)) {
            found.add(secretName);
            config.set(uuid.toString() + ".secrets", found);
            try { config.save(file); } catch (IOException ignored) {}
        }
    }

    public void restoreProgress(Player player) {
        String phase = getPhase(player.getUniqueId());
        PrologManager pm = plugin.getPrologManager();
        ExploreManager em = plugin.getExploreManager();
        UUID uuid = player.getUniqueId();

        if (phase.equals("COMPLETED")) {
            // Если пролог уже пройден, сразу локально ставим имя Wynas
            new BukkitRunnable() {
                @Override
                public void run() {
                    pm.renameNPCLocal(player, plugin.getConfig().getInt("npc.stranger_id", 1), "Wynas");
                }
            }.runTaskLater(plugin, 40L);
            return;
        }

        if (phase.equals("NONE")) {
            new BukkitRunnable() {
                @Override
                public void run() {
                    pm.startProlog(player);
                }
            }.runTaskLater(plugin, 40L);
            return;
        }

        // Восстановление общих переменных пролога
        pm.getInProlog().add(uuid);
        pm.getFreeMove().add(uuid);

        if (!phase.equals("START")) {
            pm.getMetStranger().add(uuid);
            new BukkitRunnable() {
                @Override
                public void run() {
                    pm.renameNPCLocal(player, plugin.getConfig().getInt("npc.stranger_id", 1), "Wynas");
                }
            }.runTaskLater(plugin, 40L);
        } else {
            new BukkitRunnable() {
                @Override
                public void run() {
                    pm.renameNPCLocal(player, plugin.getConfig().getInt("npc.stranger_id", 1), "Незнакомец");
                }
            }.runTaskLater(plugin, 40L);
        }

        switch (phase) {
            case "START":
                pm.getFreeMove().remove(uuid);
                new BukkitRunnable() {
                    @Override
                    public void run() {
                        pm.startProlog(player);
                    }
                }.runTaskLater(plugin, 40L);
                break;
            case "GO_TO_ELDER":
                pm.startNpcBar(player, "elder");
                break;
            case "WAIT_POTION":
                pm.getWaitingPotion().add(uuid);
                if (!hasItem(player, org.bukkit.Material.POTION)) {
                    pm.giveHealingPotion(player);
                }
                pm.startPotionTimer(player);
                break;
            case "EXPLORE":
                em.startExplore(player);
                break;
            case "DIG":
                em.getExploreComplete().add(uuid);
                em.startDigQuest(player);
                break;
            case "HAS_PICKAXE":
                em.getExploreComplete().add(uuid);
                em.getDigComplete().add(uuid);
                em.getHasPickaxe().add(uuid);
                player.setGameMode(org.bukkit.GameMode.SURVIVAL);
                if (!hasItem(player, org.bukkit.Material.IRON_PICKAXE)) {
                    player.getInventory().addItem(em.makePickaxe());
                }
                em.spawnElderArrowForPickaxe(player);
                break;
            case "JAIL":
                startJailTimer(player);
                break;
        }
    }

    public void jailPlayer(Player player) {
        jailPlayer(player, "MINE_CRYSTALS", -1);
    }
    
    public void jailPlayer(Player player, String returnPhase, int customMinutes) {
        UUID uuid = player.getUniqueId();
        int jailCount = config.getInt(uuid + ".jail_count", 0);
        int[] times = {3, 5, 20, 60}; // Время в минутах
        int minutes = customMinutes > 0 ? customMinutes : (jailCount < times.length ? times[jailCount] : times[times.length - 1]);
        
        if (customMinutes <= 0) config.set(uuid + ".jail_count", jailCount + 1);
        
        long releaseTime = System.currentTimeMillis() + (minutes * 60 * 1000L);
        config.set(uuid + ".jail_release", releaseTime);
        config.set(uuid + ".jail_return", returnPhase);
        setPhase(uuid, "JAIL");
        try { config.save(file); } catch (IOException ignored) {}
        
        plugin.getCrystalManager().cleanupPlayer(player);
        player.getInventory().clear();
        player.setGameMode(org.bukkit.GameMode.ADVENTURE);
        
        player.playSound(player.getLocation(), org.bukkit.Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.5f);
        player.sendTitle(org.bukkit.ChatColor.DARK_RED + "ТЮРЬМА", org.bukkit.ChatColor.GRAY + "Старейшина в ярости!", 10, 60, 20);
        
        org.bukkit.Location jailLoc = null;
        if (plugin.getConfig().contains("jail")) {
            org.bukkit.World w = Bukkit.getWorld(plugin.getConfig().getString("jail.world"));
            if (w != null) jailLoc = new org.bukkit.Location(w, plugin.getConfig().getDouble("jail.x"), plugin.getConfig().getDouble("jail.y"), plugin.getConfig().getDouble("jail.z"), (float) plugin.getConfig().getDouble("jail.yaw"), (float) plugin.getConfig().getDouble("jail.pitch"));
        }
        if (jailLoc != null) {
            player.teleport(jailLoc);
        } else {
            player.sendMessage(org.bukkit.ChatColor.RED + "[ОШИБКА] Точка тюрьмы не установлена! Админы, пропишите /prolog setjail");
        }
        
        startJailTimer(player);
    }

    public void startJailTimer(Player player) {
        UUID uuid = player.getUniqueId();
        
        // Скрываем игрока от всех, чтобы в тюрьме он был один (и нельзя было толкаться)
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.equals(player)) {
                player.hidePlayer(plugin, online);
                online.hidePlayer(plugin, player);
            }
        }
        
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!player.isOnline() || !getPhase(uuid).equals("JAIL")) {
                    cancel();
                    return;
                }
                long release = config.getLong(uuid + ".jail_release", 0);
                long left = release - System.currentTimeMillis();
                if (left <= 0) {
                    releaseFromJail(player);
                    cancel();
                } else {
                    long secs = left / 1000;
                    player.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR, new net.md_5.bungee.api.chat.TextComponent(org.bukkit.ChatColor.RED + "Тюрьма: " + (secs / 60) + "м " + (secs % 60) + "с"));
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    public void releaseFromJail(Player player) {
        UUID uuid = player.getUniqueId();
        
        // Восстанавливаем видимость согласно настройкам
        boolean wantsHidden = plugin.getMenuManager().isHidden(uuid);
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.equals(player)) {
                if (!wantsHidden && !plugin.getProgressManager().getPhase(online.getUniqueId()).equals("JAIL")) {
                    player.showPlayer(plugin, online);
                }
                if (!plugin.getMenuManager().isHidden(online.getUniqueId()) && !plugin.getProgressManager().getPhase(online.getUniqueId()).equals("JAIL")) {
                    online.showPlayer(plugin, player);
                }
            }
        }
        
        setPhase(uuid, "MINE_CRYSTALS");
        player.sendMessage(org.bukkit.ChatColor.GREEN + "Старейшина сжалился над тобой. Не вздумай подрывать наш лагерь!");
        player.playSound(player.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
        
        org.bukkit.Location spawnLoc = null;
        if (plugin.getConfig().contains("objects.dig")) {
            org.bukkit.World w = Bukkit.getWorld(plugin.getConfig().getString("objects.dig.world"));
            if (w != null) spawnLoc = new org.bukkit.Location(w, plugin.getConfig().getDouble("objects.dig.x"), plugin.getConfig().getDouble("objects.dig.y")+1, plugin.getConfig().getDouble("objects.dig.z"));
        }
        if (spawnLoc != null) {
            player.teleport(spawnLoc);
        }
        
        player.setGameMode(org.bukkit.GameMode.SURVIVAL);
        player.getInventory().addItem(plugin.getExploreManager().makePickaxe());
        plugin.getCrystalManager().showDisplaysFor(player);
    }

    private boolean hasItem(Player p, org.bukkit.Material mat) {
        for (ItemStack i : p.getInventory().getContents()) {
            if (i != null && i.getType() == mat) return true;
        }
        return false;
    }
}
