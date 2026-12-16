package com.minecraftcitiesnetwork.pollster.config;

import java.nio.file.Path;
import java.util.logging.Logger;

final class ConfigTestSupport {

    private ConfigTestSupport() {
    }

    /** Loads the bundled resources exactly as the plugin does. */
    static ConfigLoader loader(Path dataFolder) {
        return loader(dataFolder, Logger.getLogger("test"));
    }

    static ConfigLoader loader(Path dataFolder, Logger log) {
        return new ConfigLoader(dataFolder, ConfigLoader.class.getClassLoader(), log);
    }
}
