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

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();

        cameraUtil     = new CameraUtil(this);
        packetManager  = new PacketManager(this);
        exploreManager = new ExploreManager(this);
        prologManager  = new PrologManager(this);
        dialogManager  = new DialogManager(this);
        menuManager    = new MenuManager(this);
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
}
