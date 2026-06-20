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
                if (!hasItem(player, org.bukkit.Material.IRON_PICKAXE)) {
                    player.getInventory().addItem(em.makePickaxe());
                }
                player.setGameMode(org.bukkit.GameMode.SURVIVAL);
                em.spawnElderArrowForPickaxe(player);
                break;
        }
    }

    private boolean hasItem(Player p, org.bukkit.Material mat) {
        for (ItemStack i : p.getInventory().getContents()) {
            if (i != null && i.getType() == mat) return true;
        }
        return false;
    }
}
