package ru.valkris.prolog;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class DialogManager implements Listener {


    private final PrologPlugin plugin;
    private final Map<UUID, String> waitingForChoice = new HashMap<>();

    public DialogManager(PrologPlugin plugin) {
        this.plugin = plugin;
    }

    public void openGiveCrystalsMenu(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, ChatColor.DARK_GRAY + "Отдать кристаллы?");
        
        ItemStack glass = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta gMeta = glass.getItemMeta();
        gMeta.setDisplayName(" ");
        glass.setItemMeta(gMeta);
        for (int i = 0; i < 27; i++) inv.setItem(i, glass);
        
        ItemStack give = new ItemStack(Material.EMERALD);
        ItemMeta gM = give.getItemMeta();
        gM.setDisplayName(ChatColor.GREEN.toString() + ChatColor.BOLD + "Отдать честно");
        gM.setLore(Arrays.asList(ChatColor.GRAY + "Отдать все 5 кристаллов."));
        give.setItemMeta(gM);
        
        ItemStack lie = new ItemStack(Material.REDSTONE);
        ItemMeta lM = lie.getItemMeta();
        lM.setDisplayName(ChatColor.RED.toString() + ChatColor.BOLD + "Обмануть");
        lM.setLore(Arrays.asList(
            ChatColor.GRAY + "Спрятать 1 кристалл на продажу.",
            ChatColor.YELLOW + "Шанс успеха: 50%",
            ChatColor.DARK_RED + "В случае провала — ТЮРЬМА!"
        ));
        lie.setItemMeta(lM);
        
        inv.setItem(11, give);
        inv.setItem(15, lie);
        
        player.openInventory(inv);
        player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.5f);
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
        
        // Открытие инвентаря с задержкой в 1 тик решает рассинхрон клиента и сервера
        player.closeInventory();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;
            player.openInventory(inv);
            
            new org.bukkit.scheduler.BukkitRunnable() {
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
                    player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1f);
                    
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

    public void waitForChoice(Player player, String stage) {
        waitingForChoice.put(player.getUniqueId(), stage);
    }

    public boolean isWaitingForChoice(UUID uuid) {
        return waitingForChoice.containsKey(uuid);
    }

    public void openStrangerChoice(Player player) {
        waitingForChoice.put(player.getUniqueId(), "stranger_intro");
        
        Inventory inv = Bukkit.createInventory(null, 27, ChatColor.DARK_GRAY + "Выбери ответ:");

        // Фон меню
        ItemStack glass = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta gMeta = glass.getItemMeta();
        if (gMeta != null) {
            gMeta.setDisplayName(" ");
            glass.setItemMeta(gMeta);
        }
        for (int i = 0; i < 27; i++) inv.setItem(i, glass);

        // Кнопка 1
        ItemStack choice1 = new ItemStack(Material.BOOK);
        ItemMeta meta1 = choice1.getItemMeta();
        if (meta1 != null) {
            meta1.setDisplayName(ChatColor.GREEN.toString() + ChatColor.BOLD + "1. Кто ты? Что это за место?");
            meta1.setLore(Arrays.asList(ChatColor.GRAY + "Нажми ЛКМ, чтобы выбрать"));
            choice1.setItemMeta(meta1);
        }
        
        // Кнопка 2
        ItemStack choice2 = new ItemStack(Material.BOOK);
        ItemMeta meta2 = choice2.getItemMeta();
        if (meta2 != null) {
            meta2.setDisplayName(ChatColor.AQUA.toString() + ChatColor.BOLD + "2. Как долго ты здесь?");
            meta2.setLore(Arrays.asList(ChatColor.GRAY + "Нажми ЛКМ, чтобы выбрать"));
            choice2.setItemMeta(meta2);
        }
        
        inv.setItem(11, choice1);
        inv.setItem(15, choice2);
        
        player.openInventory(inv);
        player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.5f);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();
        String title = ChatColor.stripColor(event.getView().getTitle());

        if (title.equals("Выбери ответ:")) {
            event.setCancelled(true);
            if (!waitingForChoice.containsKey(player.getUniqueId())) return;
            
            ItemStack item = event.getCurrentItem();
            if (item != null && item.getType() == Material.BOOK) {
                if (item.getItemMeta() != null) {
                    String name = item.getItemMeta().getDisplayName();
                    String choice = name.contains("1.") ? "1" : "2";
                    
                    player.closeInventory();
                    waitingForChoice.remove(player.getUniqueId());
                    player.playSound(player.getLocation(), org.bukkit.Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
                    plugin.getPrologManager().continueStrangerDialog(player, choice);
                }
            }
        } else if (title.equals("Отдать кристаллы?")) {
            event.setCancelled(true);
            if (event.getCurrentItem() != null) {
                if (event.getCurrentItem().getType() == Material.EMERALD) {
                    plugin.getProgressManager().setPhase(player.getUniqueId(), "HAS_DYNAMITE");
                    player.closeInventory();
                    plugin.getPrologManager().giveCrystalsHonestly(player);
                } else if (event.getCurrentItem().getType() == Material.REDSTONE) {
                    plugin.getProgressManager().setPhase(player.getUniqueId(), "ROULETTE");
                    startRoulette(player);
                }
            }
        } else if (title.equals("Рулетка...")) {
            event.setCancelled(true);
        }
    }
    
    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player)) return;
        Player player = (Player) event.getPlayer();
        String title = ChatColor.stripColor(event.getView().getTitle());

        // Запрещаем закрывать меню диалога кнопкой ESC (откроется заново через тик)
        if (title.equals("Выбери ответ:") && waitingForChoice.containsKey(player.getUniqueId())) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline() && waitingForChoice.containsKey(player.getUniqueId())) {
                    openStrangerChoice(player);
                }
            }, 1L);
        } else if (title.equals("Отдать кристаллы?")) {
            if (plugin.getProgressManager().getPhase(player.getUniqueId()).equals("CRYSTALS_COLLECTED")) {
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline() && plugin.getProgressManager().getPhase(player.getUniqueId()).equals("CRYSTALS_COLLECTED")) {
                        openGiveCrystalsMenu(player);
                    }
                }, 1L);
            }
        } else if (title.equals("Рулетка...")) {
            // Если игрок закрывает рулетку во время анимации - он автоматически проигрывает!
            if (plugin.getProgressManager().getPhase(player.getUniqueId()).equals("ROULETTE")) {
                plugin.getProgressManager().setPhase(player.getUniqueId(), "LOSING_ROULETTE");
                plugin.getPrologManager().loseDeception(player);
            }
        }
    }
    
    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player)) return;
        Player player = (Player) event.getPlayer();
        String title = ChatColor.stripColor(event.getView().getTitle());

        // Запрещаем закрывать меню диалога кнопкой ESC (откроется заново через тик)
        if (title.equals("Выбери ответ:") && waitingForChoice.containsKey(player.getUniqueId())) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline() && waitingForChoice.containsKey(player.getUniqueId())) {
                    openStrangerChoice(player);
                }
            }, 1L);
        } else if (title.equals("Отдать кристаллы?")) {
            if (plugin.getProgressManager().getPhase(player.getUniqueId()).equals("CRYSTALS_COLLECTED")) {
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (player.isOnline() && plugin.getProgressManager().getPhase(player.getUniqueId()).equals("CRYSTALS_COLLECTED")) {
                        openGiveCrystalsMenu(player);
                    }
                }, 1L);
            }
        } else if (title.equals("Рулетка...")) {
            // Если игрок закрывает рулетку во время анимации - он автоматически проигрывает!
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
