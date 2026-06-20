package ru.valkris.prolog;

import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class DialogManager implements Listener {

    private final PrologPlugin plugin;
    private final Map<UUID, String> waitingForChoice = new HashMap<>();

    public DialogManager(PrologPlugin plugin) {
        this.plugin = plugin;
    }

    public void playTypewriter(Player player, String npcName, String text) {
        new BukkitRunnable() {
            int i = 0;
            StringBuilder current = new StringBuilder();
            @Override
            public void run() {
                if (!player.isOnline() || !plugin.getPrologManager().isInDialog(player.getUniqueId())) {
                    cancel(); return;
                }
                if (i < text.length()) {
                    current.append(text.charAt(i));
                    // Печатаем текст на экране
                    player.sendTitle(ChatColor.GOLD + npcName, ChatColor.WHITE + current.toString(), 0, 20, 0);
                    // Звук печатания
                    if (i % 2 == 0) player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.4f, 1.8f);
                    i++;
                } else {
                    player.sendTitle(ChatColor.GOLD + npcName, ChatColor.WHITE + text, 0, 40, 10);
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    public void sendChoices(Player player, String stage, String... idAndText) {
        player.sendTitle(" ", " ", 0, 1, 0); // Очищаем субтитры-тайптер
        player.sendMessage("");
        player.sendMessage(ChatColor.YELLOW + "▼ Выберите ответ (нажмите в чате) ▼");
        for (int i = 0; i < idAndText.length; i += 2) {
            String id = idAndText[i];
            String text = idAndText[i+1];
            
            TextComponent comp = new TextComponent("▶ [" + text + "]");
            comp.setColor(net.md_5.bungee.api.ChatColor.GREEN);
            comp.setBold(true);
            comp.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/prolog choice " + stage + " " + id));
            comp.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new ComponentBuilder("Нажмите, чтобы выбрать").color(net.md_5.bungee.api.ChatColor.GRAY).create()));
            
            player.spigot().sendMessage(comp);
        }
        player.sendMessage("");
        waitingForChoice.put(player.getUniqueId(), stage);
    }

    public void handleChoice(Player player, String stage, String choiceId) {
        if (!stage.equals(waitingForChoice.get(player.getUniqueId()))) return;
        waitingForChoice.remove(player.getUniqueId());
        
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1f);
        
        if (stage.equals("stranger_intro")) {
            plugin.getPrologManager().continueStrangerDialog(player, choiceId);
        } else if (stage.equals("give_crystals")) {
            if (choiceId.equals("honest")) {
                plugin.getProgressManager().setPhase(player.getUniqueId(), "HAS_DYNAMITE");
                plugin.getPrologManager().giveCrystalsHonestly(player);
            } else if (choiceId.equals("lie")) {
                plugin.getProgressManager().setPhase(player.getUniqueId(), "ROULETTE");
                startRoulette(player);
            }
        }
    }

    public void startRoulette(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, ChatColor.DARK_GRAY + "Рулетка...");
        
        ItemStack glass = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta gMeta = glass.getItemMeta(); gMeta.setDisplayName(" "); glass.setItemMeta(gMeta);
        for (int i = 0; i < 27; i++) inv.setItem(i, glass);
        
        ItemStack pointer = new ItemStack(Material.HOPPER);
        ItemMeta pMeta = pointer.getItemMeta(); pMeta.setDisplayName(ChatColor.YELLOW + "▼ ВАШ РЕЗУЛЬТАТ ▼"); pointer.setItemMeta(pMeta);
        inv.setItem(4, pointer);
        
        ItemStack winItem = new ItemStack(Material.LIME_STAINED_GLASS_PANE);
        ItemMeta wM = winItem.getItemMeta(); wM.setDisplayName(ChatColor.GREEN + "УСПЕХ"); winItem.setItemMeta(wM);
        
        ItemStack loseItem = new ItemStack(Material.RED_STAINED_GLASS_PANE);
        ItemMeta lM = loseItem.getItemMeta(); lM.setDisplayName(ChatColor.RED + "ПРОВАЛ"); loseItem.setItemMeta(lM);
        
        java.util.List<ItemStack> track = new java.util.ArrayList<>();
        java.util.Random r = new java.util.Random();
        for(int i=0; i<50; i++) {
            track.add(r.nextBoolean() ? winItem : loseItem);
        }
        
        player.closeInventory();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            player.openInventory(inv);
            
            new BukkitRunnable() {
                int ticks = 0;
                int offset = 0;
                int delay = 1;
                int wait = 0;
                @Override
                public void run() {
                    if (!player.isOnline()) { cancel(); return; }
                    String openTitle = ChatColor.stripColor(player.getOpenInventory().getTitle());
                    if (!openTitle.equals("Рулетка...")) { cancel(); return; }
                    
                    if (wait > 0) { wait--; return; }
                    
                    for (int i = 0; i < 9; i++) {
                        inv.setItem(9 + i, track.get((offset + i) % track.size()));
                    }
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1f);
                    
                    offset++;
                    ticks++;
                    
                    if (ticks > 30) delay = 2;
                    if (ticks > 40) delay = 3;
                    if (ticks > 45) delay = 5;
                    
                    if (ticks >= 50) {
                        cancel();
                        ItemStack result = inv.getItem(13);
                        boolean won = result != null && result.getType() == Material.LIME_STAINED_GLASS_PANE;
                        
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (won) {
                                plugin.getProgressManager().setPhase(player.getUniqueId(), "HAS_DYNAMITE");
                                player.closeInventory();
                                plugin.getPrologManager().winDeception(player);
                            } else {
                                plugin.getProgressManager().setPhase(player.getUniqueId(), "LOSING_ROULETTE");
                                player.closeInventory();
                                plugin.getPrologManager().loseDeception(player);
                            }
                        }, 30L);
                    }
                }
            }.runTaskTimer(plugin, 1L, 1L);
        }, 2L);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        String title = ChatColor.stripColor(event.getView().getTitle());
        if (title.equals("Рулетка...")) {
            event.setCancelled(true);
        }
    }
    
    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player)) return;
        Player player = (Player) event.getPlayer();
        String title = ChatColor.stripColor(event.getView().getTitle());

        if (title.equals("Рулетка...")) {
            if (plugin.getProgressManager().getPhase(player.getUniqueId()).equals("ROULETTE")) {
                plugin.getProgressManager().setPhase(player.getUniqueId(), "LOSING_ROULETTE");
                plugin.getPrologManager().loseDeception(player);
            }
        }
    }

    public void removePlayer(UUID uuid) {
        waitingForChoice.remove(uuid);
    }
}