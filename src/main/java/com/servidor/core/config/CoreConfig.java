package com.servidor.core.config;

import com.servidor.core.ServerCore;
import com.servidor.core.util.JsonStore;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/** config/servercore/config.json. Campos novos sao adicionados automaticamente ao arquivo. */
public class CoreConfig {

    public Map<String, Boolean> modules = new LinkedHashMap<>();
    public CurrencyCfg currency = new CurrencyCfg();
    public EconomyCfg economy = new EconomyCfg();

    public static class CurrencyCfg {
        public String symbol = "$";
        public String name = "Moedas";
    }

    public static class EconomyCfg {
        /** Saldo dado na primeira vez que o jogador entra. */
        public long startingBalance = 500;
        /** Taxa (%) cobrada em /pagar. 0 = sem taxa. O valor da taxa some da economia (money sink). */
        public double payTaxPercent = 0;
        public long minPayAmount = 1;
        public long maxBalance = 1_000_000_000_000L;
        public int topSize = 10;
        public int saveIntervalSeconds = 30;
    }

    public boolean isEnabled(String id) {
        Boolean b = modules.get(id);
        return b != null && b;
    }

    public static CoreConfig load(Path file) {
        CoreConfig cfg = null;
        if (Files.exists(file)) {
            try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                cfg = JsonStore.GSON.fromJson(r, CoreConfig.class);
            } catch (Exception e) {
                ServerCore.LOGGER.error("config.json invalido ({}). Usando padroes; o arquivo antigo foi guardado como .quebrado", e.toString());
                try {
                    Files.move(file, file.resolveSibling("config.json.quebrado"), StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception ignored) { }
            }
        }
        if (cfg == null) cfg = new CoreConfig();
        if (cfg.modules == null) cfg.modules = new LinkedHashMap<>();
        if (cfg.currency == null) cfg.currency = new CurrencyCfg();
        if (cfg.economy == null) cfg.economy = new EconomyCfg();
        if (cfg.currency.symbol == null) cfg.currency.symbol = "$";
        if (cfg.economy.saveIntervalSeconds < 5) cfg.economy.saveIntervalSeconds = 5;

        cfg.modules.putIfAbsent("economy", true);

        try {
            JsonStore.writeAtomic(file, cfg);
        } catch (Exception e) {
            ServerCore.LOGGER.error("Nao foi possivel salvar config.json", e);
        }
        return cfg;
    }
}
