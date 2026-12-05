package com.servidor.core;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.servidor.core.config.CoreConfig;
import com.servidor.core.economy.EconomyManager;
import com.servidor.core.economy.EconomyModule;
import com.servidor.core.util.AuditLog;
import com.servidor.core.util.Messages;
import net.minecraft.command.CommandSource;
import net.minecraft.command.Commands;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ExtensionPoint;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.server.FMLServerStartingEvent;
import net.minecraftforge.fml.event.server.FMLServerStoppingEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.network.FMLNetworkConstants;
import net.minecraftforge.fml.server.ServerLifecycleHooks;
import org.apache.commons.lang3.tuple.Pair;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@Mod(ServerCore.MOD_ID)
public class ServerCore {
    public static final String MOD_ID = "servercore";
    public static final Logger LOGGER = LogManager.getLogger("ServerCore");

    private static volatile CoreConfig config;
    private static Messages messages;
    private static AuditLog audit;
    private static EconomyManager economy;
    private static Path configDir;
    private static Path dataDir;

    private final List<ServerModule> modules = new ArrayList<>();

    public ServerCore() {
        // Mod somente de servidor: o jogador NAO precisa instalar nada.
        ModLoadingContext.get().registerExtensionPoint(ExtensionPoint.DISPLAYTEST,
                () -> Pair.of(() -> FMLNetworkConstants.IGNORESERVERONLY, (remote, isServer) -> true));

        configDir = FMLPaths.CONFIGDIR.get().resolve(MOD_ID);   // config/servercore/
        dataDir = FMLPaths.GAMEDIR.get().resolve(MOD_ID);        // servercore/ (dados + logs)

        config = CoreConfig.load(configDir.resolve("config.json"));
        messages = new Messages(configDir.resolve("messages.json"));
        messages.load();
        audit = new AuditLog(dataDir.resolve("logs").resolve("acoes.log"));
        economy = new EconomyManager(dataDir.resolve("economy.json"));

        if (config.isEnabled("economy")) {
            modules.add(new EconomyModule(economy));
        }

        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("Server Core carregado. Modulos ativos: {}", modules.size());
    }

    public static CoreConfig config() { return config; }
    public static Messages messages() { return messages; }
    public static AuditLog audit() { return audit; }
    public static EconomyManager economy() { return economy; }

    @SubscribeEvent
    public void onServerStarting(FMLServerStartingEvent event) {
        economy.load();
        for (ServerModule m : modules) {
            m.onServerStart(event.getServer());
        }
    }

    @SubscribeEvent
    public void onServerStopping(FMLServerStoppingEvent event) {
        for (ServerModule m : modules) {
            m.onServerStop(event.getServer());
        }
        economy.save();
    }

    @SubscribeEvent
    public void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        for (ServerModule m : modules) {
            m.onTick(server);
        }
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayerEntity)) return;
        ServerPlayerEntity player = (ServerPlayerEntity) event.getPlayer();
        for (ServerModule m : modules) {
            m.onPlayerJoin(player);
        }
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSource> dispatcher = event.getDispatcher();
        for (ServerModule m : modules) {
            m.registerCommands(dispatcher);
        }

        LiteralArgumentBuilder<CommandSource> admin = Commands.literal("admin")
                .requires(s -> s.hasPermission(2)); // OP

        admin.then(Commands.literal("recarregar").executes(ctx -> {
            config = CoreConfig.load(configDir.resolve("config.json"));
            messages.load();
            for (ServerModule m : modules) m.reload();
            ctx.getSource().sendSuccess(messages.get("admin.reloaded"), false);
            audit.log("ADMIN", ctx.getSource().getTextName() + " recarregou as configuracoes");
            return 1;
        }));

        admin.then(Commands.literal("modulos").executes(ctx -> {
            ctx.getSource().sendSuccess(messages.get("admin.modules.header"), false);
            config.modules.forEach((id, on) -> ctx.getSource().sendSuccess(
                    messages.get("admin.modules.line", "module", id, "state", on ? "&aATIVO" : "&cDESATIVADO"), false));
            return 1;
        }));

        for (ServerModule m : modules) {
            LiteralArgumentBuilder<CommandSource> node = m.adminNode();
            if (node != null) admin.then(node);
        }
        dispatcher.register(admin);
    }
}
