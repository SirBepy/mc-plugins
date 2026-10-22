package dev.sirbepy.mc.almanac;

import dev.sirbepy.mc.almanac.config.AlmanacConfig;
import dev.sirbepy.mc.almanac.gui.AlmanacMenus;
import dev.sirbepy.mc.almanac.model.Catalog;
import dev.sirbepy.mc.almanac.trade.TradeManager;
import dev.sirbepy.mc.core.YamlFiles;

import java.io.File;
import java.io.IOException;
import java.util.logging.Logger;

/**
 * Reads config.yml and sets.yml off disk. A reload applies both or neither: a file that is unreadable or has
 * no usable set leaves the running catalog and settings alone, because an emptied catalog would hide every
 * collection from its owners and make the next save look like a reset.
 */
public final class Reloader {

    private final File folder;
    private final Logger log;
    private final AlmanacService service;
    private final TradeManager trades;

    public Reloader(File folder, Logger log, AlmanacService service, TradeManager trades) {
        this.folder = folder;
        this.log = log;
        this.service = service;
        this.trades = trades;
    }

    /** The catalog from sets.yml; throws when the file is unreadable or defines no usable set. */
    public static Catalog readCatalog(File folder, Logger log) throws IOException {
        Catalog catalog = Catalog.parse(YamlFiles.load(new File(folder, "sets.yml")), log);
        if (catalog.sets().isEmpty()) {
            throw new IOException("sets.yml has no usable set");
        }
        catalog.layoutWarnings(AlmanacMenus.ENTRY_SLOTS.length, AlmanacMenus.ENTRY_SLOTS.length, AlmanacMenus.CATEGORY_SLOTS.length)
                .forEach(log::warning);
        return catalog;
    }

    /** Returns why the reload failed, or null when it worked. */
    public String reload() {
        try {
            AlmanacConfig config = new AlmanacConfig(YamlFiles.load(new File(folder, "config.yml")), log);
            Catalog catalog = readCatalog(folder, log);
            service.reload(catalog, config);
            // An open trade was built from the old catalog and rules.
            trades.cancelAll();
            return null;
        } catch (IOException | RuntimeException e) {
            log.warning("Almanac reload failed, keeping the previous settings: " + e.getMessage());
            return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        }
    }
}
