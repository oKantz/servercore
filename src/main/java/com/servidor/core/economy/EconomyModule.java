package com.servidor.core.economy;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.servidor.core.ServerCore;
import com.servidor.core.ServerModule;
import net.minecraft.command.CommandSource;
import net.minecraft.command.Commands;
import net.minecraft.command.ISuggestionProvider;
import net.minecraft.entity.player.ServerPlayerEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;

import java.util.List;
import java.util.UUID;

/** Comandos: /saldo, /pagar, /topdinheiro e /admin economia (dar|remover|definir|ver). */
public class EconomyModule implements ServerModule {

    private final EconomyManager eco;
    private int ticks;

    public EconomyModule(EconomyManager eco) {
        this.eco = eco;
    }

    @Override
    public String id() { return "economy"; }

    @Override
    public void onTick(MinecraftServer server) {
        int interval = Math.max(5, ServerCore.config().economy.saveIntervalSeconds) * 20;
        if (++ticks >= interval) {
            ticks = 0;
            eco.saveIfDirty();
        }
    }

    @Override
    public void onServerStop(MinecraftServer server) {
        eco.save();
    }

    @Override
    public void onPlayerJoin(ServerPlayerEntity player) {
        boolean created = eco.ensureAccount(player.getUUID(), player.getGameProfile().getName());
        if (created) {
            player.sendMessage(ServerCore.messages().get("economy.welcome",
                    "money", eco.format(ServerCore.config().economy.startingBalance)), Util.NIL_UUID);
        }
    }

    // ------------------------------------------------------------------ helpers

    private void msg(CommandSource src, String key, String... kv) {
        src.sendSuccess(ServerCore.messages().get(key, kv), false);
    }

    private void fail(CommandSource src, String key, String... kv) {
        src.sendFailure(ServerCore.messages().get(key, kv));
    }

    private UUID resolve(MinecraftServer server, String name) {
        ServerPlayerEntity online = server.getPlayerList().getPlayerByName(name);
        if (online != null) return online.getUUID();
        return eco.findByName(name);
    }

    private RequiredArgumentBuilder<CommandSource, String> playerArg() {
        return Commands.argument("jogador", StringArgumentType.word())
                .suggests((ctx, builder) -> ISuggestionProvider.suggest(eco.knownNames(), builder));
    }

    // ------------------------------------------------------------------ comandos

    @Override
    public void registerCommands(CommandDispatcher<CommandSource> d) {
        d.register(Commands.literal("saldo").executes(ctx -> {
            ServerPlayerEntity p = ctx.getSource().getPlayerOrException();
            msg(ctx.getSource(), "economy.balance", "money", eco.format(eco.getBalance(p.getUUID())));
            return 1;
        }));

        d.register(Commands.literal("pagar")
                .then(playerArg()
                        .then(Commands.argument("valor", LongArgumentType.longArg(1))
                                .executes(this::pay))));

        d.register(Commands.literal("topdinheiro").executes(this::top));
    }

    private int pay(CommandContext<CommandSource> ctx) throws CommandSyntaxException {
        CommandSource src = ctx.getSource();
        ServerPlayerEntity from = src.getPlayerOrException();
        String targetName = StringArgumentType.getString(ctx, "jogador");
        long amount = LongArgumentType.getLong(ctx, "valor");

        UUID to = resolve(src.getServer(), targetName);
        if (to == null) {
            fail(src, "economy.player_unknown", "player", targetName);
            return 0;
        }
        String toName = eco.getName(to);
        ServerPlayerEntity online = src.getServer().getPlayerList().getPlayer(to);
        if (online != null) toName = online.getGameProfile().getName();

        EconomyManager.Outcome o = eco.transfer(from.getUUID(), to, amount);
        switch (o.result) {
            case SELF:
                fail(src, "economy.pay.self");
                return 0;
            case TOO_SMALL:
                fail(src, "economy.pay.too_small", "min", eco.format(Math.max(1, ServerCore.config().economy.minPayAmount)));
                return 0;
            case INSUFFICIENT:
                fail(src, "economy.insufficient", "money", eco.format(eco.getBalance(from.getUUID())));
                return 0;
            case LIMIT:
                fail(src, "economy.limit", "player", toName);
                return 0;
            default:
                break;
        }

        String taxNote = o.tax > 0 ? ServerCore.messages().raw("economy.pay.taxnote", "tax", eco.format(o.tax)) : "";
        msg(src, "economy.pay.sent", "money", eco.format(amount), "player", toName, "taxnote", taxNote);
        if (online != null) {
            online.sendMessage(ServerCore.messages().get("economy.pay.received",
                    "money", eco.format(o.received), "player", from.getGameProfile().getName()), Util.NIL_UUID);
        }
        return 1;
    }

    private int top(CommandContext<CommandSource> ctx) {
        CommandSource src = ctx.getSource();
        List<EconomyManager.Entry> list = eco.top(Math.max(1, ServerCore.config().economy.topSize));
        if (list.isEmpty()) {
            msg(src, "economy.top.empty");
            return 0;
        }
        msg(src, "economy.top.header");
        int pos = 1;
        for (EconomyManager.Entry e : list) {
            msg(src, "economy.top.line", "pos", String.valueOf(pos++), "player", e.name, "money", eco.format(e.balance));
        }
        if (src.getEntity() instanceof ServerPlayerEntity) {
            UUID me = src.getEntity().getUUID();
            msg(src, "economy.top.you", "pos", String.valueOf(eco.rankOf(me)));
        }
        return 1;
    }

    // ------------------------------------------------------------------ /admin economia

    @Override
    public LiteralArgumentBuilder<CommandSource> adminNode() {
        return Commands.literal("economia")
                .then(Commands.literal("dar")
                        .then(playerArg().then(Commands.argument("valor", LongArgumentType.longArg(1))
                                .executes(c -> adminChange(c, "dar")))))
                .then(Commands.literal("remover")
                        .then(playerArg().then(Commands.argument("valor", LongArgumentType.longArg(1))
                                .executes(c -> adminChange(c, "remover")))))
                .then(Commands.literal("definir")
                        .then(playerArg().then(Commands.argument("valor", LongArgumentType.longArg(0))
                                .executes(c -> adminChange(c, "definir")))))
                .then(Commands.literal("ver")
                        .then(playerArg().executes(this::adminView)));
    }

    private int adminChange(CommandContext<CommandSource> ctx, String mode) {
        CommandSource src = ctx.getSource();
        String name = StringArgumentType.getString(ctx, "jogador");
        long amount = LongArgumentType.getLong(ctx, "valor");
        UUID id = resolve(src.getServer(), name);
        if (id == null) {
            fail(src, "economy.player_unknown", "player", name);
            return 0;
        }
        String shown = eco.getName(id);
        String reason = "admin " + src.getTextName();
        ServerPlayerEntity online = src.getServer().getPlayerList().getPlayer(id);

        if (mode.equals("dar")) {
            if (!eco.deposit(id, amount, reason + " (dar)")) {
                fail(src, "admin.economy.limit");
                return 0;
            }
            msg(src, "admin.economy.give", "money", eco.format(amount), "player", shown, "balance", eco.format(eco.getBalance(id)));
            if (online != null) online.sendMessage(ServerCore.messages().get("admin.economy.notify_give", "money", eco.format(amount)), Util.NIL_UUID);
        } else if (mode.equals("remover")) {
            if (!eco.withdraw(id, amount, reason + " (remover)")) {
                fail(src, "admin.economy.insufficient", "player", shown, "money", eco.format(eco.getBalance(id)));
                return 0;
            }
            msg(src, "admin.economy.take", "money", eco.format(amount), "player", shown, "balance", eco.format(eco.getBalance(id)));
            if (online != null) online.sendMessage(ServerCore.messages().get("admin.economy.notify_take", "money", eco.format(amount)), Util.NIL_UUID);
        } else {
            eco.set(id, amount, reason + " (definir)");
            msg(src, "admin.economy.set", "player", shown, "balance", eco.format(eco.getBalance(id)));
            if (online != null) online.sendMessage(ServerCore.messages().get("admin.economy.notify_set", "money", eco.format(eco.getBalance(id))), Util.NIL_UUID);
        }
        return 1;
    }

    private int adminView(CommandContext<CommandSource> ctx) {
        CommandSource src = ctx.getSource();
        String name = StringArgumentType.getString(ctx, "jogador");
        UUID id = resolve(src.getServer(), name);
        if (id == null) {
            fail(src, "economy.player_unknown", "player", name);
            return 0;
        }
        msg(src, "admin.economy.view", "player", eco.getName(id), "money", eco.format(eco.getBalance(id)));
        return 1;
    }
}
