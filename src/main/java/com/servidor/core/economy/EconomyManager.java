package com.servidor.core.economy;

import com.servidor.core.ServerCore;
import com.servidor.core.config.CoreConfig;
import com.servidor.core.util.JsonStore;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Economia central do servidor. TODOS os modulos (loja, eventos, bingo...) devem usar esta classe,
 * assim existe um unico saldo por jogador. Dados em servercore/economy.json.
 */
public class EconomyManager {

    public static class Data {
        public Map<String, Long> balances = new LinkedHashMap<>();
        public Map<String, String> names = new LinkedHashMap<>();
    }

    public enum Result { OK, SELF, TOO_SMALL, INSUFFICIENT, LIMIT }

    public static class Outcome {
        public final Result result;
        public final long tax;
        public final long received;
        Outcome(Result result, long tax, long received) {
            this.result = result; this.tax = tax; this.received = received;
        }
    }

    public static class Entry {
        public final UUID id;
        public final String name;
        public final long balance;
        Entry(UUID id, String name, long balance) {
            this.id = id; this.name = name; this.balance = balance;
        }
    }

    private final Path file;
    private Data data = new Data();
    private boolean dirty;

    public EconomyManager(Path file) {
        this.file = file;
    }

    private CoreConfig.EconomyCfg cfg() {
        return ServerCore.config().economy;
    }

    // ---------------------------------------------------------------- persistencia

    public synchronized void load() {
        Data loaded = null;
        if (Files.exists(file)) {
            try {
                loaded = JsonStore.read(file, Data.class);
            } catch (Exception e) {
                ServerCore.LOGGER.error("[Economia] economy.json ilegivel: {}", e.toString());
                try {
                    Files.move(file, file.resolveSibling("economy.json.corrompido-" + System.currentTimeMillis()),
                            StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception ignored) { }
                Path bak = file.resolveSibling("economy.json.bak");
                if (Files.exists(bak)) {
                    try {
                        loaded = JsonStore.read(bak, Data.class);
                        dirty = true;
                        ServerCore.LOGGER.warn("[Economia] Dados restaurados do backup economy.json.bak");
                    } catch (Exception e2) {
                        ServerCore.LOGGER.error("[Economia] Backup tambem ilegivel: {}", e2.toString());
                    }
                }
            }
        }
        if (loaded != null) data = loaded;
        if (data.balances == null) data.balances = new LinkedHashMap<>();
        if (data.names == null) data.names = new LinkedHashMap<>();
        ServerCore.LOGGER.info("[Economia] {} contas carregadas.", data.balances.size());
    }

    public synchronized void saveIfDirty() {
        if (dirty) save();
    }

    public synchronized void save() {
        try {
            JsonStore.writeAtomic(file, data);
            dirty = false;
        } catch (Exception e) {
            ServerCore.LOGGER.error("[Economia] FALHA ao salvar economy.json", e);
        }
    }

    // ---------------------------------------------------------------- contas

    /** Cria a conta se nao existir (com saldo inicial) e atualiza o nome. Retorna true se foi criada agora. */
    public synchronized boolean ensureAccount(UUID id, String name) {
        String key = id.toString();
        boolean created = false;
        if (!data.balances.containsKey(key)) {
            data.balances.put(key, cfg().startingBalance);
            created = true;
            dirty = true;
            ServerCore.audit().log("ECONOMIA", "conta criada: " + name + " (" + key + ") saldo inicial " + cfg().startingBalance);
        }
        if (!name.equals(data.names.get(key))) {
            data.names.put(key, name);
            dirty = true;
        }
        return created;
    }

    public synchronized boolean hasAccount(UUID id) {
        return data.balances.containsKey(id.toString());
    }

    public synchronized long getBalance(UUID id) {
        Long v = data.balances.get(id.toString());
        return v == null ? 0L : v;
    }

    public synchronized String getName(UUID id) {
        String n = data.names.get(id.toString());
        return n == null ? id.toString().substring(0, 8) : n;
    }

    public synchronized UUID findByName(String name) {
        for (Map.Entry<String, String> e : data.names.entrySet()) {
            if (e.getValue().equalsIgnoreCase(name)) {
                try { return UUID.fromString(e.getKey()); } catch (IllegalArgumentException ignored) { }
            }
        }
        return null;
    }

    public synchronized List<String> knownNames() {
        return new ArrayList<>(data.names.values());
    }

    // ---------------------------------------------------------------- operacoes de saldo

    /** Adiciona dinheiro. Retorna false se valor invalido ou se ultrapassar o limite. */
    public synchronized boolean deposit(UUID id, long amount, String reason) {
        if (amount <= 0) return false;
        long cur = getBalance(id);
        if (cur > cfg().maxBalance - amount) return false;
        data.balances.put(id.toString(), cur + amount);
        dirty = true;
        ServerCore.audit().log("ECONOMIA", "+" + amount + " para " + getName(id) + " | " + reason);
        return true;
    }

    /** Remove dinheiro. Retorna false se valor invalido ou saldo insuficiente. */
    public synchronized boolean withdraw(UUID id, long amount, String reason) {
        if (amount <= 0) return false;
        long cur = getBalance(id);
        if (cur < amount) return false;
        data.balances.put(id.toString(), cur - amount);
        dirty = true;
        ServerCore.audit().log("ECONOMIA", "-" + amount + " de " + getName(id) + " | " + reason);
        return true;
    }

    public synchronized void set(UUID id, long amount, String reason) {
        long v = Math.max(0, Math.min(amount, cfg().maxBalance));
        data.balances.put(id.toString(), v);
        dirty = true;
        ServerCore.audit().log("ECONOMIA", "saldo de " + getName(id) + " definido para " + v + " | " + reason);
    }

    /** Transferencia entre jogadores (atomica: ou faz tudo ou nao faz nada). */
    public synchronized Outcome transfer(UUID from, UUID to, long amount) {
        if (from.equals(to)) return new Outcome(Result.SELF, 0, 0);
        long min = Math.max(1, cfg().minPayAmount);
        if (amount < min) return new Outcome(Result.TOO_SMALL, 0, 0);
        long tax = (long) Math.floor(amount * cfg().payTaxPercent / 100.0);
        long received = amount - tax;
        if (getBalance(from) < amount) return new Outcome(Result.INSUFFICIENT, 0, 0);
        if (getBalance(to) > cfg().maxBalance - received) return new Outcome(Result.LIMIT, 0, 0);

        data.balances.put(from.toString(), getBalance(from) - amount);
        data.balances.put(to.toString(), getBalance(to) + received);
        dirty = true;
        ServerCore.audit().log("ECONOMIA", "PAGAR " + getName(from) + " -> " + getName(to)
                + " valor=" + amount + " taxa=" + tax + " recebido=" + received);
        return new Outcome(Result.OK, tax, received);
    }

    // ---------------------------------------------------------------- ranking / formatacao

    public synchronized List<Entry> top(int n) {
        List<Entry> list = new ArrayList<>();
        for (Map.Entry<String, Long> e : data.balances.entrySet()) {
            try {
                UUID id = UUID.fromString(e.getKey());
                list.add(new Entry(id, getName(id), e.getValue()));
            } catch (IllegalArgumentException ignored) { }
        }
        list.sort(Comparator.comparingLong((Entry x) -> x.balance).reversed());
        return list.size() > n ? new ArrayList<>(list.subList(0, n)) : list;
    }

    public synchronized int rankOf(UUID id) {
        long mine = getBalance(id);
        int rank = 1;
        for (Long v : data.balances.values()) {
            if (v > mine) rank++;
        }
        return rank;
    }

    public String format(long value) {
        String symbol = ServerCore.config().currency.symbol;
        return symbol + NumberFormat.getIntegerInstance(new Locale("pt", "BR")).format(value);
    }
}
