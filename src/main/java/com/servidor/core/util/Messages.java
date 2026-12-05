package com.servidor.core.util;

import com.google.gson.reflect.TypeToken;
import com.servidor.core.ServerCore;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.StringTextComponent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** Mensagens editaveis em config/servercore/messages.json. Use & para cores (ex.: &a verde). */
public class Messages {
    private static final Pattern COLOR = Pattern.compile("(?i)&([0-9a-fk-or])");
    private static final Map<String, String> DEFAULTS = new LinkedHashMap<>();

    static {
        d("prefix", "&8[&6Servidor&8]&r ");

        d("economy.welcome", "{prefix}&7Bem-vindo! Voc\u00ea recebeu &a{money} &7iniciais.");
        d("economy.balance", "{prefix}&7Seu saldo: &a{money}");
        d("economy.pay.sent", "{prefix}&7Voc\u00ea enviou &a{money} &7para &e{player}&7.{taxnote}");
        d("economy.pay.taxnote", " &8(taxa: {tax})");
        d("economy.pay.received", "{prefix}&7Voc\u00ea recebeu &a{money} &7de &e{player}&7.");
        d("economy.pay.self", "{prefix}&cVoc\u00ea n\u00e3o pode pagar a si mesmo.");
        d("economy.pay.too_small", "{prefix}&cValor m\u00ednimo para transfer\u00eancia: {min}.");
        d("economy.insufficient", "{prefix}&cSaldo insuficiente. Voc\u00ea tem {money}.");
        d("economy.limit", "{prefix}&cO saldo de {player} atingiria o limite m\u00e1ximo.");
        d("economy.player_unknown", "{prefix}&cJogador '{player}' n\u00e3o encontrado (ele precisa ter entrado no servidor ao menos uma vez).");
        d("economy.top.header", "&6&l=== Mais ricos do servidor ===");
        d("economy.top.line", "&e{pos}. &f{player} &8- &a{money}");
        d("economy.top.you", "{prefix}&7Sua posi\u00e7\u00e3o: &e#{pos}");
        d("economy.top.empty", "{prefix}&7Ainda n\u00e3o h\u00e1 jogadores no ranking.");

        d("admin.reloaded", "{prefix}&aConfigura\u00e7\u00f5es e mensagens recarregadas. (Ativar/desativar m\u00f3dulos exige reiniciar o servidor.)");
        d("admin.modules.header", "&6&lM\u00f3dulos:");
        d("admin.modules.line", "&7 - &f{module}&7: {state}");
        d("admin.economy.give", "{prefix}&aAdicionado &e{money} &aa &e{player}&a. Novo saldo: &e{balance}");
        d("admin.economy.take", "{prefix}&aRemovido &e{money} &ade &e{player}&a. Novo saldo: &e{balance}");
        d("admin.economy.set", "{prefix}&aSaldo de &e{player} &adefinido para &e{balance}&a.");
        d("admin.economy.view", "{prefix}&7Saldo de &e{player}&7: &a{money}");
        d("admin.economy.limit", "{prefix}&cA opera\u00e7\u00e3o ultrapassaria o limite m\u00e1ximo de saldo.");
        d("admin.economy.insufficient", "{prefix}&c{player} n\u00e3o tem saldo suficiente ({money}).");
        d("admin.economy.notify_give", "{prefix}&7Voc\u00ea recebeu &a{money} &7da administra\u00e7\u00e3o.");
        d("admin.economy.notify_take", "{prefix}&7Foram removidos &c{money} &7do seu saldo pela administra\u00e7\u00e3o.");
        d("admin.economy.notify_set", "{prefix}&7Seu saldo foi definido para &a{money} &7pela administra\u00e7\u00e3o.");
    }

    private static void d(String k, String v) { DEFAULTS.put(k, v); }

    private final Path file;
    private Map<String, String> map = new LinkedHashMap<>(DEFAULTS);

    public Messages(Path file) {
        this.file = file;
    }

    public synchronized void load() {
        Map<String, String> loaded = null;
        if (Files.exists(file)) {
            try {
                java.io.Reader r = Files.newBufferedReader(file, java.nio.charset.StandardCharsets.UTF_8);
                try {
                    loaded = JsonStore.GSON.fromJson(r, new TypeToken<Map<String, String>>() {}.getType());
                } finally {
                    r.close();
                }
            } catch (Exception e) {
                ServerCore.LOGGER.error("messages.json invalido ({}). Usando padroes.", e.toString());
            }
        }
        Map<String, String> merged = new LinkedHashMap<>(DEFAULTS);
        if (loaded != null) merged.putAll(loaded);
        map = merged;
        try {
            JsonStore.writeAtomic(file, map);
        } catch (Exception e) {
            ServerCore.LOGGER.error("Nao foi possivel salvar messages.json", e);
        }
    }

    /** Texto cru com placeholders trocados. Pares: chave, valor, chave, valor... */
    public synchronized String raw(String key, String... kv) {
        String s = map.containsKey(key) ? map.get(key) : (DEFAULTS.containsKey(key) ? DEFAULTS.get(key) : key);
        String prefix = map.containsKey("prefix") ? map.get("prefix") : "";
        s = s.replace("{prefix}", prefix);
        for (int i = 0; i + 1 < kv.length; i += 2) {
            s = s.replace("{" + kv[i] + "}", kv[i + 1]);
        }
        return s;
    }

    public ITextComponent get(String key, String... kv) {
        return text(raw(key, kv));
    }

    public static ITextComponent text(String raw) {
        return new StringTextComponent(COLOR.matcher(raw).replaceAll("\u00a7$1"));
    }
}
