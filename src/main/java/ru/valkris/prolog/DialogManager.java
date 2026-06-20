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
        }
    }

    public void removePlayer(UUID uuid) {
        waitingForChoice.remove(uuid);
    }
}
