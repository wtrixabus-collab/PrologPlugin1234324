package ru.valkris.prolog;

import org.bukkit.plugin.java.JavaPlugin;

public class PrologPlugin extends JavaPlugin {

    private static PrologPlugin instance;
    private PrologManager prologManager;
    private DialogManager dialogManager;
    private CameraUtil cameraUtil;
    private ExploreManager exploreManager;
    private PacketManager packetManager;
    private MenuManager menuManager;
    private ProgressManager progressManager;
    private SecretManager secretManager;
    private CrystalManager crystalManager;

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();

        // Очистка старых (забагованных) голограмм от предыдущих запусков
        getServer().getScheduler().runTaskLater(this, () -> {
            for (org.bukkit.World w : getServer().getWorlds()) {
                for (org.bukkit.entity.Entity e : w.getEntities()) {
                    if (e instanceof org.bukkit.entity.ArmorStand) {
                        org.bukkit.entity.ArmorStand stand = (org.bukkit.entity.ArmorStand) e;
                        if (stand.getCustomName() != null) {
                            String name = org.bukkit.ChatColor.stripColor(stand.getCustomName());
                            if (name.contains("Wynas") || name.contains("Незнакомец") || 
                                name.contains("▼") || name.contains("Копай здесь") || name.contains("Ржавая кирка")) {
                                stand.remove();
                            }
                        } else if (stand.isInvisible() && stand.isSmall() && stand.isMarker() && !stand.hasGravity()) {
                            stand.remove();
                        }
                    } else if (e instanceof org.bukkit.entity.BlockDisplay) {
                        if ("PrologSecretGlow".equals(e.getCustomName())) {
                            e.remove();
                        }
                    }
                }
            }
        }, 60L);

        cameraUtil     = new CameraUtil(this);
        packetManager  = new PacketManager(this);
        exploreManager = new ExploreManager(this);
        prologManager  = new PrologManager(this);
        dialogManager  = new DialogManager(this);
        getServer().getPluginManager().registerEvents(dialogManager, this);
        menuManager    = new MenuManager(this);
        progressManager= new ProgressManager(this);
        secretManager  = new SecretManager(this);
        crystalManager = new CrystalManager(this);
        getServer().getPluginManager().registerEvents(menuManager, this);

        // Регистрируем команды
        PrologCommand cmd = new PrologCommand(this);
        getCommand("prolog").setExecutor(cmd);
        getCommand("setobject").setExecutor(cmd);

        getServer().getPluginManager().registerEvents(new PrologListener(this), this);

        getLogger().info("╔══════════════════════════════╗");
        getLogger().info("║   Valkris Prolog  v1.0.0     ║");
        getLogger().info("║   Глава 1: Пробуждение       ║");
        getLogger().info("╚══════════════════════════════╝");
    }

    @Override
    public void onDisable() {
        getLogger().info("Valkris Prolog выключен.");
    }

    public static PrologPlugin getInstance()    { return instance; }
    public PrologManager getPrologManager()     { return prologManager; }
    public DialogManager getDialogManager()     { return dialogManager; }
    public CameraUtil getCameraUtil()           { return cameraUtil; }
    public ExploreManager getExploreManager()   { return exploreManager; }
    public PacketManager getPacketManager()     { return packetManager; }
    public MenuManager getMenuManager()         { return menuManager; }
    public ProgressManager getProgressManager() { return progressManager; }
    public SecretManager getSecretManager()     { return secretManager; }
    public CrystalManager getCrystalManager()   { return crystalManager; }
}
