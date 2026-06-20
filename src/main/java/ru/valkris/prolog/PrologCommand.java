package ru.valkris.prolog;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;

public class PrologCommand implements CommandExecutor {

    private final PrologPlugin plugin;

    public PrologCommand(PrologPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {

        if (!sender.hasPermission("valkris.admin")) {
            sender.sendMessage(ChatColor.RED + "❌ У тебя нет прав на эту команду!");
            return true;
        }

        // ==============================
        //   /setobject <lantern|skull>
        // ==============================
        if (command.getName().equalsIgnoreCase("setobject")) {
            if (!(sender instanceof Player)) {
                sender.sendMessage(ChatColor.RED + "Только для игроков!");
                return true;
            }
            if (args.length == 0) {
                sender.sendMessage(ChatColor.RED + "Использование: /setobject <lantern|skull>");
                return true;
            }
            String obj = args[0].toLowerCase();
            if (!obj.equals("lantern") && !obj.equals("skull")
                    && !obj.equals("dig") && !obj.equals("chest")) {
                sender.sendMessage(ChatColor.RED + "Допустимые объекты: lantern, skull, dig, chest");
                return true;
            }

            Player p = (Player) sender;

            // Raycast — берём блок на который смотрит игрок (до 10 блоков)
            org.bukkit.block.Block target = p.getTargetBlockExact(10);
            org.bukkit.Location loc;

            if (target != null) {
                // Используем центр блока на который смотришь
                loc = target.getLocation().add(0.5, 0, 0.5);
                sender.sendMessage(ChatColor.GRAY + "Цель: блок " + target.getType()
                        + " X:" + target.getX() + " Y:" + target.getY() + " Z:" + target.getZ());
            } else {
                // Если ни в что не смотришь — берём позицию игрока
                loc = p.getLocation();
                sender.sendMessage(ChatColor.GRAY + "Блок не найден, используются твои координаты.");
            }

            // Сохраняем ЦЕЛЫЕ координаты блока (getBlockX — всегда int)
            plugin.getConfig().set("objects." + obj + ".world", loc.getWorld().getName());
            plugin.getConfig().set("objects." + obj + ".x", (double) loc.getBlockX());
            plugin.getConfig().set("objects." + obj + ".y", (double) loc.getBlockY());
            plugin.getConfig().set("objects." + obj + ".z", (double) loc.getBlockZ());
            plugin.saveConfig();

            String name = obj.equals("lantern") ? "Фонарь"
                    : obj.equals("skull")   ? "Останки"
                    : obj.equals("dig")     ? "Верхний блок дёрна"
                    : "Сундук с киркой";
            sender.sendMessage(ChatColor.GREEN + "✔ " + name + " установлен!");
            sender.sendMessage(ChatColor.GRAY + "Блок: X:" + loc.getBlockX()
                    + " Y:" + loc.getBlockY() + " Z:" + loc.getBlockZ());
            return true;
        }

        // ==============================
        //   /prolog <sub> [игрок]
        // ==============================
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "choice": {
                if (!(sender instanceof Player)) return true;
                if (args.length < 3) return true;
                plugin.getDialogManager().handleChoice((Player) sender, args[1], args[2]);
                return true;
            }
            case "setjail": {
                if (!(sender instanceof Player)) return true;
                Player p = (Player) sender;
                org.bukkit.Location l = p.getLocation();
                plugin.getConfig().set("jail.world", l.getWorld().getName());
                plugin.getConfig().set("jail.x", l.getX());
                plugin.getConfig().set("jail.y", l.getY());
                plugin.getConfig().set("jail.z", l.getZ());
                plugin.getConfig().set("jail.yaw", l.getYaw());
                plugin.getConfig().set("jail.pitch", l.getPitch());
                plugin.saveConfig();
                p.sendMessage(org.bukkit.ChatColor.GREEN + "✔ Точка тюрьмы установлена!");
                return true;
            }
            case "crystal_add": {
                if (!(sender instanceof Player)) return true;
                Player p = (Player) sender;
                org.bukkit.block.Block target = p.getTargetBlockExact(10);
                if (target == null) {
                    sender.sendMessage(org.bukkit.ChatColor.RED + "Смотри на блок!");
                    return true;
                }
                plugin.getCrystalManager().addCrystal(target.getLocation());
                sender.sendMessage(org.bukkit.ChatColor.GREEN + "Кристалл добавлен!");
                return true;
            }
            case "crystal_remove": {
                if (!(sender instanceof Player)) return true;
                Player p = (Player) sender;
                org.bukkit.block.Block target = p.getTargetBlockExact(10);
                org.bukkit.Location loc = target != null ? target.getLocation() : p.getLocation();
                if (plugin.getCrystalManager().removeNearestCrystal(loc)) {
                    sender.sendMessage(org.bukkit.ChatColor.GREEN + "Ближайший кристалл удален!");
                } else {
                    sender.sendMessage(org.bukkit.ChatColor.RED + "Рядом нет кристаллов.");
                }
                return true;
            }

            case "secret_add": {
                if (!(sender instanceof Player)) return true;
                if (args.length < 2) {
                    sender.sendMessage(ChatColor.RED + "Использование: /prolog secret_add <имя...>");
                    return true;
                }
                Player p = (Player) sender;
                org.bukkit.block.Block target = p.getTargetBlockExact(5);
                if (target == null) {
                    sender.sendMessage(ChatColor.RED + "Посмотри на блок, чтобы сделать его секреткой!");
                    return true;
                }
                String name = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
                plugin.getSecretManager().addSecret(name, target.getLocation());
                sender.sendMessage(ChatColor.GREEN + "✔ Секретка '" + name + "' добавлена!");
                return true;
            }
            case "secret_remove": {
                if (!(sender instanceof Player)) return true;
                Player p = (Player) sender;
                org.bukkit.block.Block target = p.getTargetBlockExact(5);
                if (target == null) {
                    sender.sendMessage(ChatColor.RED + "Посмотри на блок (секретку), чтобы удалить!");
                    return true;
                }
                if (plugin.getSecretManager().removeSecret(target.getLocation())) {
                    sender.sendMessage(ChatColor.GREEN + "✔ Секретка удалена!");
                } else {
                    sender.sendMessage(ChatColor.RED + "Этот блок не является секреткой.");
                }
                return true;
            }

            case "cam_add": {
                if (!(sender instanceof Player)) return true;
                Player p = (Player) sender;
                java.util.List<String> points = plugin.getConfig().getStringList("cinematic.points");
                org.bukkit.Location l = p.getLocation();
                String formatted = String.format(java.util.Locale.US, "%.2f,%.2f,%.2f,%.1f,%.1f", l.getX(), l.getY(), l.getZ(), l.getYaw(), l.getPitch());
                points.add(formatted);
                plugin.getConfig().set("cinematic.points", points);
                plugin.saveConfig();
                p.sendMessage(ChatColor.GREEN + "✔ Точка добавлена! Всего точек: " + points.size());
                return true;
            }
            case "cam_clear": {
                plugin.getConfig().set("cinematic.points", new java.util.ArrayList<String>());
                plugin.saveConfig();
                sender.sendMessage(ChatColor.YELLOW + "Все точки камеры удалены! Камера будет просто плавно поворачивать голову.");
                return true;
            }

            case "glava1": {
                Player target = getTarget(sender, args);
                if (target == null) return true;
                
                plugin.getPrologManager().resetPlayer(target);
                plugin.getExploreManager().cleanupPlayer(target.getUniqueId());
                plugin.getPacketManager().cleanupPlayer(target);
                
                plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                    plugin.getPrologManager().startProlog(target);
                }, 10L);
                sender.sendMessage(ChatColor.GREEN + "Пролог перезапущен для " + target.getName());
                return true;
            }

            case "start": {
                Player target = getTarget(sender, args);
                if (target == null) return true;
                plugin.getPrologManager().resetProlog(target.getUniqueId());
                plugin.getExploreManager().cleanupPlayer(target.getUniqueId());
                plugin.getPrologManager().startProlog(target);
                sender.sendMessage(ChatColor.GREEN + "✔ Пролог запущен для " + target.getName());
                return true;
            }

            case "stop": {
                Player target = getTarget(sender, args);
                if (target == null) return true;
                clearEffects(target);
                plugin.getPrologManager().resetProlog(target.getUniqueId());
                plugin.getDialogManager().removePlayer(target.getUniqueId());
                plugin.getExploreManager().cleanupPlayer(target.getUniqueId());
                // Восстанавливаем дёрн локально для игрока
                plugin.getExploreManager().restoreDirt(target);
                // Очищаем все локальные пакеты
                plugin.getPacketManager().cleanupPlayer(target);
                target.setGameMode(GameMode.SURVIVAL);
                sender.sendMessage(ChatColor.RED + "⏹ Пролог остановлен для " + target.getName());
                target.sendMessage(ChatColor.RED + "⏹ Администратор остановил твой пролог.");
                return true;
            }

            case "reset": {
                Player target = getTarget(sender, args);
                if (target == null) return true;
                clearEffects(target);
                plugin.getPrologManager().resetProlog(target.getUniqueId());
                plugin.getDialogManager().removePlayer(target.getUniqueId());
                plugin.getExploreManager().cleanupPlayer(target.getUniqueId());
                sender.sendMessage(ChatColor.YELLOW + "↺ Пролог сброшен для " + target.getName());
                target.sendMessage(ChatColor.YELLOW + "Твой пролог был сброшен. Зайди снова чтобы начать.");
                return true;
            }

            case "raskopki": {
                Player target = getTarget(sender, args);
                if (target == null) return true;

                // Сбрасываем всё
                clearEffects(target);
                plugin.getPrologManager().resetPlayer(target);

                // Помечаем стадии
                java.util.UUID uuid = target.getUniqueId();
                plugin.getPrologManager().getInProlog().add(uuid);
                plugin.getPrologManager().getFreeMove().add(uuid);
                plugin.getPrologManager().getMetStranger().add(uuid);
                plugin.getPrologManager().getWaitingPotion().add(uuid);
                plugin.getExploreManager().getExploreComplete().add(uuid);
                
                // Переименовываем непися
                plugin.getPrologManager().renameNPCLocal(target, plugin.getConfig().getInt("npc.stranger_id", 1), "Wynas");

                // Телепортируем к месту раскопки
                String worldName = plugin.getConfig().getString("objects.dig.world", "world");
                org.bukkit.World world = org.bukkit.Bukkit.getWorld(worldName);
                if (world == null) {
                    sender.sendMessage(org.bukkit.ChatColor.RED + "Мир не найден! Сначала сделай /setobject dig");
                    return true;
                }
                double x = plugin.getConfig().getDouble("objects.dig.x");
                double y = plugin.getConfig().getDouble("objects.dig.y");
                double z = plugin.getConfig().getDouble("objects.dig.z");
                target.teleport(new org.bukkit.Location(world, x + 0.5, y + 1, z + 0.5));
                
                // Запускаем квест раскопки
                plugin.getExploreManager().startDigQuest(target);

                sender.sendMessage(org.bukkit.ChatColor.GREEN + "✔ " + target.getName() + " → квест раскопки!");
                target.sendMessage(org.bukkit.ChatColor.GOLD + "[ Пролог пропущен — раскопай останки ]");
                return true;
            }

            default:
                sendHelp(sender);
                return true;
        }
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(ChatColor.DARK_PURPLE + "━━━ Valkris Prolog ━━━");
        sender.sendMessage(ChatColor.AQUA   + "/prolog start "  + ChatColor.GRAY + "[игрок] — запустить пролог");
        sender.sendMessage(ChatColor.AQUA   + "/prolog glava1 " + ChatColor.GRAY + "[игрок] — перезапустить пролог с нуля");
        sender.sendMessage(ChatColor.YELLOW + "/setobject <lantern|skull|dig|chest> " + ChatColor.GRAY + "— установить объект");
        sender.sendMessage(ChatColor.GOLD   + "/prolog cam_add " + ChatColor.GRAY + "— добавить точку камеры");
        sender.sendMessage(ChatColor.GOLD   + "/prolog cam_clear " + ChatColor.GRAY + "— очистить точки камеры");
        sender.sendMessage(ChatColor.GOLD   + "/prolog secret_add <текст...> " + ChatColor.GRAY + "— добавить секретку");
        sender.sendMessage(ChatColor.GOLD   + "/prolog secret_remove " + ChatColor.GRAY + "— удалить секретку");
        sender.sendMessage(ChatColor.AQUA   + "/prolog crystal_add " + ChatColor.GRAY + "— добавить кристалл");
        sender.sendMessage(ChatColor.AQUA   + "/prolog crystal_remove " + ChatColor.GRAY + "— удалить кристалл");
        sender.sendMessage(ChatColor.DARK_RED + "/prolog setjail " + ChatColor.GRAY + "— установить тюрьму");
    }

    private Player getTarget(CommandSender sender, String[] args) {
        if (args.length >= 2) {
            Player t = Bukkit.getPlayer(args[1]);
            if (t == null) sender.sendMessage(ChatColor.RED + "Игрок " + args[1] + " не найден!");
            return t;
        } else if (sender instanceof Player) {
            return (Player) sender;
        } else {
            sender.sendMessage(ChatColor.RED + "Укажи имя игрока!");
            return null;
        }
    }

    private void clearEffects(Player p) {
        p.removePotionEffect(PotionEffectType.BLINDNESS);
        p.removePotionEffect(PotionEffectType.SLOW);
        p.removePotionEffect(PotionEffectType.JUMP);
        p.removePotionEffect(PotionEffectType.CONFUSION);
    }
}
