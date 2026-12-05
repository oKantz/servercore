package com.servidor.core;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.command.CommandSource;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.server.MinecraftServer;

/** Contrato de todo modulo do mod. Cada modulo pode ser ligado/desligado no config.json. */
public interface ServerModule {
    String id();

    default void onServerStart(MinecraftServer server) {}
    default void onServerStop(MinecraftServer server) {}
    default void onTick(MinecraftServer server) {}
    default void onPlayerJoin(ServerPlayerEntity player) {}
    default void reload() {}

    /** Comandos proprios do modulo (/saldo, /loja...). */
    default void registerCommands(CommandDispatcher<CommandSource> dispatcher) {}

    /** Subcomando de /admin (ex.: "economia"). Retorne null se nao houver. */
    default LiteralArgumentBuilder<CommandSource> adminNode() { return null; }
}
