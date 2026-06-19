package ru.valkris.prolog;

import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class DialogManager {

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

    public boolean handleChoice(Player player, String message) {
        UUID uuid = player.getUniqueId();
        if (!waitingForChoice.containsKey(uuid)) return false;

        String stage = waitingForChoice.remove(uuid);

        switch (stage) {
            case "stranger_intro":
                if (message.equals("1") || message.equals("2")) {
                    plugin.getPrologManager().continueStrangerDialog(player, message);
                } else {
                    player.sendMessage(ChatColor.RED + "Введи 1 или 2!");
                    waitForChoice(player, stage);
                }
                return true;

            default:
                return false;
        }
    }

    public void removePlayer(UUID uuid) {
        waitingForChoice.remove(uuid);
    }
}
