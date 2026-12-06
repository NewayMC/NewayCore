package ru.newaymc.newaycore;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ru.newaymc.newaycore.files.ZstdFileCompressor;
import ru.newaymc.newaycore.register.ModEntities;

import java.io.File;

@Mod("newaycore")
public class NewaycoreMod {
    public static final String MODID = "newaycore";
    public static final String MOD_DIR = (FMLPaths.GAMEDIR.get().toString() + "/newaycore");

    public static final Logger LOGGER = LogManager.getLogger(MODID);

    public NewaycoreMod(IEventBus modEventBus) {
        prepareModDirectories();

        ModEntities.REGISTRY.register(modEventBus);
    }

    private void prepareModDirectories() {
        ZstdFileCompressor.prepareDirectory(MOD_DIR);
        new File(MOD_DIR + "/saves/data/").mkdirs();
    }
}