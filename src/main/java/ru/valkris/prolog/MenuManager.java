package ru.valkris.prolog;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class MenuManager implements Listener {

    private final PrologPlugin plugin;
    private final Set<UUID> hiddenPlayers = new HashSet<>();
    private final Set<UUID> skipDialogs = new HashSet<>();
    
    public boolean isSkipDialogs(UUID uuid) {
        return skipDialogs.contains(uuid);
    }

    public MenuManager(PrologPlugin plugin) {
        this.plugin = plugin;
    }

    public void giveMenu(Player player) {
        ItemStack menu = new ItemStack(Material.PAPER);
        ItemMeta meta = menu.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.GOLD.toString() + ChatColor.BOLD + "Меню");
            meta.setLore(Arrays.asList(ChatColor.GRAY + "Нажми ПКМ, чтобы открыть"));
            menu.setItemMeta(meta);
        }
        player.getInventory().setItem(8, menu);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        
        // Даем меню в 9 слот с небольшой задержкой
        Bukkit.getScheduler().runTaskLater(plugin, () -> giveMenu(player), 10L);
        
        // Логика скрытия игроков
        for (Player online : Bukkit.getOnlinePlayers()) {
            // Если онлайн игрок скрыл всех, то прячем зашедшего от него
            if (hiddenPlayers.contains(online.getUniqueId()) && !online.equals(player)) {
                online.hidePlayer(plugin, player);
            }
            // Если зашедший игрок скрыл всех, прячем от него онлайн игрока
            if (hiddenPlayers.contains(player.getUniqueId()) && !online.equals(player)) {
                player.hidePlayer(plugin, online);
            }
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK) {
            ItemStack item = player.getInventory().getItemInMainHand();
            if (item.getType() == Material.PAPER && item.hasItemMeta() && 
                item.getItemMeta().getDisplayName().contains("Меню")) {
                openMainMenu(player);
                event.setCancelled(true);
            }
        }
    }

    // Запрещаем выкидывать предмет меню
    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        ItemStack item = event.getItemDrop().getItemStack();
        if (item.getType() == Material.PAPER && item.hasItemMeta() && 
            item.getItemMeta().getDisplayName().contains("Меню")) {
            event.setCancelled(true);
        }
    }

    public void openMainMenu(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, ChatColor.DARK_GRAY + "Меню");

        // Фон меню
        ItemStack glass = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta gMeta = glass.getItemMeta();
        if (gMeta != null) {
            gMeta.setDisplayName(" ");
            glass.setItemMeta(gMeta);
        }
        for (int i = 0; i < 27; i++) inv.setItem(i, glass);

        ItemStack settings = new ItemStack(Material.REDSTONE);
        ItemMeta meta = settings.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.RED.toString() + ChatColor.BOLD + "Настройки");
            meta.setLore(Arrays.asList(ChatColor.GRAY + "Нажми, чтобы открыть настройки"));
            settings.setItemMeta(meta);
        }
        
        inv.setItem(13, settings);
        player.openInventory(inv);
        player.playSound(player.getLocation(), org.bukkit.Sound.BLOCK_NOTE_BLOCK_CHIME, 1.0f, 1.0f);
    }

    public void openSettingsMenu(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, ChatColor.DARK_GRAY + "Настройки");

        ItemStack glass = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta gMeta = glass.getItemMeta();
        if (gMeta != null) {
            gMeta.setDisplayName(" ");
            glass.setItemMeta(gMeta);
        }
        for (int i = 0; i < 27; i++) inv.setItem(i, glass);

        boolean hidden = hiddenPlayers.contains(player.getUniqueId());
        Material dyeMat = hidden ? Material.LIME_DYE : Material.WHITE_DYE;
        String stateStr = hidden ? ChatColor.GREEN + "ВКЛ" : ChatColor.WHITE + "ВЫКЛ";

        ItemStack hideItem = new ItemStack(dyeMat);
        ItemMeta meta = hideItem.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.AQUA + "Скрыть игроков: " + stateStr);
            meta.setLore(Arrays.asList(ChatColor.GRAY + "Скрывает других игроков,", ChatColor.GRAY + "чтобы они не мешали квестам."));
            hideItem.setItemMeta(meta);
        }
        
        boolean skipped = skipDialogs.contains(player.getUniqueId());
        Material skipMat = skipped ? Material.LIME_DYE : Material.WHITE_DYE;
        String skipStr = skipped ? ChatColor.GREEN + "ВКЛ" : ChatColor.WHITE + "ВЫКЛ";
        
        ItemStack skipItem = new ItemStack(skipMat);
        ItemMeta skipMeta = skipItem.getItemMeta();
        if (skipMeta != null) {
            skipMeta.setDisplayName(ChatColor.GOLD + "Скип диалогов: " + skipStr);
            skipMeta.setLore(Arrays.asList(ChatColor.GRAY + "Пропускает болтовню NPC", ChatColor.GRAY + "и сразу выдает задания."));
            skipItem.setItemMeta(skipMeta);
        }
        
        inv.setItem(11, hideItem);
        inv.setItem(15, skipItem);
        player.openInventory(inv);
        player.playSound(player.getLocation(), org.bukkit.Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
    }
        for (int i = 0; i < 27; i++) inv.setItem(i, glass);

        boolean hidden = hiddenPlayers.contains(player.getUniqueId());
        Material dyeMat = hidden ? Material.LIME_DYE : Material.WHITE_DYE;
        String stateStr = hidden ? ChatColor.GREEN + "ВКЛ" : ChatColor.WHITE + "ВЫКЛ";

        ItemStack hideItem = new ItemStack(dyeMat);
        ItemMeta meta = hideItem.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.AQUA + "Скрыть игроков: " + stateStr);
            meta.setLore(Arrays.asList(ChatColor.GRAY + "Скрывает других игроков,", ChatColor.GRAY + "чтобы они не мешали квестам."));
            hideItem.setItemMeta(meta);
        }
        
        inv.setItem(13, hideItem);
        player.openInventory(inv);
        player.playSound(player.getLocation(), org.bukkit.Sound.UI_BUTTON_CLICK, 1.0f, 1.0f);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();
        String title = ChatColor.stripColor(event.getView().getTitle());

        // Запрещаем перемещать предмет "Меню" в инвентаре
        if (event.getCurrentItem() != null && event.getCurrentItem().getType() == Material.PAPER &&
            event.getCurrentItem().hasItemMeta() && event.getCurrentItem().getItemMeta().getDisplayName().contains("Меню")) {
            event.setCancelled(true);
        }

        if (title.equals("Меню")) {
            event.setCancelled(true);
            if (event.getCurrentItem() != null && event.getCurrentItem().getType() == Material.REDSTONE) {
                openSettingsMenu(player);
            }
        } else if (title.equals("Настройки")) {
            event.setCancelled(true);
            if (event.getCurrentItem() != null) {
                UUID uuid = player.getUniqueId();
                if (event.getSlot() == 11) {
                    if (hiddenPlayers.contains(uuid)) {
                        hiddenPlayers.remove(uuid);
                        for (Player online : Bukkit.getOnlinePlayers()) {
                            player.showPlayer(plugin, online);
                        }
                        player.sendMessage(ChatColor.GREEN + "Игроки теперь видимы.");
                        player.playSound(player.getLocation(), org.bukkit.Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.2f);
                    } else {
                        hiddenPlayers.add(uuid);
                        for (Player online : Bukkit.getOnlinePlayers()) {
                            if (!online.equals(player)) {
                                player.hidePlayer(plugin, online);
                            }
                        }
                        player.sendMessage(ChatColor.YELLOW + "Игроки скрыты.");
                        player.playSound(player.getLocation(), org.bukkit.Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 0.8f);
                    }
                    openSettingsMenu(player);
                } else if (event.getSlot() == 15) {
                    if (skipDialogs.contains(uuid)) {
                        skipDialogs.remove(uuid);
                        player.sendMessage(ChatColor.GREEN + "Скип диалогов выключен.");
                        player.playSound(player.getLocation(), org.bukkit.Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.2f);
                    } else {
                        skipDialogs.add(uuid);
                        player.sendMessage(ChatColor.YELLOW + "Скип диалогов включен. Болтовня NPC будет пропускаться.");
                        player.playSound(player.getLocation(), org.bukkit.Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 0.8f);
                    }
                    openSettingsMenu(player);
                }
            }
        }
    }
}
