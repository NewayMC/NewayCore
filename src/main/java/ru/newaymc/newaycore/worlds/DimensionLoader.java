package ru.newaymc.newaycore.worlds;

import lombok.Getter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.apache.commons.io.FileUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ru.newaymc.newaycore.NewaycoreMod;
import ru.newaymc.newaycore.files.ZstdFileCompressor;
import ru.newaymc.newaycore.worlds.build.WorldRegister;
import ru.newaymc.newaycore.worlds.build.WorldTemplate;

import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.util.Optional;

@EventBusSubscriber
public class DimensionLoader {
    private static final Logger LOGGER = LogManager.getLogger(NewaycoreMod.MODID + "/DimensionLoader");

    @Getter
    private static File currentWorld;
    private static MinecraftServer SERVER;

    @SubscribeEvent
    public static void onServerStartup(ServerStartedEvent event) {
        SERVER = event.getServer();
        currentWorld = event.getServer().getWorldPath(LevelResource.ROOT).toFile().getParentFile();
    }

    @SubscribeEvent
    public static void onServerShutdown(ServerStoppedEvent event) {
        SERVER = null;
    }

    public static void teleportToWorld(Player player, Vec3 pos, ResourceLocation target, boolean autoLoad) {
        Level level = player.level();
        if (!level.isClientSide) {

            if (WorldRegister.getDimensionOrNull(target.getPath()) == null) {
                return;
            }

            ServerPlayer serverPlayer = (ServerPlayer) player;
            ServerLevel load = player.getServer().getLevel(WorldRegister.findDimension(NewaycoreMod.MODID, "load").get().getLevelKey());

            Optional<WorldTemplate> targetLevelTemplate = WorldRegister.findDimension(target);
            ServerLevel targetLevel = null;

            if (targetLevelTemplate.isPresent())
                targetLevel = player.getServer().getLevel(targetLevelTemplate.get().getLevelKey());

            if (targetLevel == null) return;

            if (autoLoad) {
                serverPlayer.teleportTo(load, pos.x(), pos.y(), pos.z(), serverPlayer.getXRot(), serverPlayer.getYRot());
                if (loadDimension(target)) {
                    serverPlayer.teleportTo(targetLevel, pos.x(), pos.y(), pos.z(), player.getXRot(), player.getYRot());
                } else {
                    if (level instanceof ServerLevel serverLevel) {
                        serverPlayer.teleportTo(serverLevel, pos.x(), pos.y(), pos.z(), player.getXRot(), player.getYRot());
                    }
                }
            } else {
                serverPlayer.teleportTo(targetLevel, pos.x(), pos.y(), pos.z(), player.getXRot(), player.getYRot());
            }
        }
    }

    public static void archiveDimension(ResourceLocation dimension) {
        LOGGER.info("Preparing dimension {} ", dimension);
        File mainDir = new File(ZstdFileCompressor.getZstdCompressDir().getPath() + "/" + dimension.getPath());
        if (mainDir.exists()) {
            try {
                Path targetDir = Paths.get(NewaycoreMod.MOD_DIR + "/saves/data/" + dimension.getPath());
                if (Files.exists(targetDir)) {
                    LOGGER.warn("Directory {} already exists", targetDir.toString());
                    return;
                }

                Files.createDirectory(targetDir);
                ZstdFileCompressor compressor = new ZstdFileCompressor();

                Path mainDirPath = mainDir.toPath();
                compressor.compressFolderStreaming(mainDir, true, 1024 * 1024, true);

                Files.move(mainDirPath, targetDir, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                LOGGER.error(e);
            }
        } else {
            LOGGER.warn("Directory not found");
        }
    }

    public static boolean loadDimension(ResourceLocation dimension) {
        Optional<WorldTemplate> worldTemplate = WorldRegister.findDimension(dimension);
        if (worldTemplate.isEmpty()) {
            LOGGER.warn("Dimension {} not found", dimension.getPath());
            return false;
        }

        ServerLevel serverLevel = SERVER.getLevel(worldTemplate.get().getLevelKey());
        File mainDir = new File(NewaycoreMod.MOD_DIR + "/saves/data/" + dimension.getPath());

        if (!mainDir.exists()) {
            LOGGER.warn("Dimension directory not found: {}", dimension);
            return false;
        }

        File regionDir = new File(mainDir.getPath() + "/region");
        if (regionDir.exists()) {
            LOGGER.error("Dimension {} already loaded", dimension);
            return false;
        }

        if (serverLevel == null) {
            LOGGER.warn("ServerLevel is null for dimension: {}", dimension);
            return false;
        }

        try {
            ZstdFileCompressor compressor = new ZstdFileCompressor();
            compressor.decompressFolder(mainDir, true);

            File save = new File(currentWorld.getPath() + "/dimensions/" + dimension.getNamespace() + "/" + dimension.getPath());

            LOGGER.debug("Copying directory");
            FileUtils.copyDirectory(mainDir, save);
            FileUtils.deleteDirectory(mainDir);

            LOGGER.info("Dimension {} successfully loaded", dimension.toString());
        } catch (IOException e) {
            LOGGER.error(e);
            return false;
        }
        return true;
    }
}
