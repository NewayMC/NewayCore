package ru.newaymc.newaycore.worlds;

import lombok.Getter;
import net.minecraft.Util;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.parsing.packrat.Atom;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

@EventBusSubscriber
public class DimensionLoader {
    private static final Logger LOGGER = LogManager.getLogger(NewaycoreMod.MODID + "/DimensionLoader");

    @Getter
    private static File currentWorld;
    private static MinecraftServer SERVER;

    private static final List<ResourceLocation> FOR_DELETE = new ArrayList<>();

    @SubscribeEvent
    public static void onServerStartup(ServerStartedEvent event) {
        SERVER = event.getServer();
        currentWorld = event.getServer().getWorldPath(LevelResource.ROOT).toFile().getParentFile();
    }

    @SubscribeEvent
    public static void onServerShutdown(ServerStoppedEvent event) {
        SERVER = null;

        delete();
    }

    public static void teleportToWorld(Player player, Vec3 pos, ResourceLocation target, boolean autoLoad) {
        Level level = player.level();
        if (!level.isClientSide) {

            if (WorldRegister.getWorldTemplate(target) == null) {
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
        Util.ioPool().execute(() -> {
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
                    LOGGER.error("Loading error for dimension {}", dimension, e);
                }
            } else {
                LOGGER.warn("Directory not found");
            }
        });
    }

    /**
     * Required: {@code archiveDimension(...)}
     */
    public static boolean loadDimension(ResourceLocation dimension) {
        ExecutorService executorService = Util.ioPool();

        if (SERVER == null) {
            LOGGER.error("Server is not running");
            return false;
        }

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

        File save = new File(currentWorld.getPath() + "/dimensions/" + dimension.getNamespace() + "/" + dimension.getPath());
        File regionDir = new File(save.getPath() + "/region");
        if (regionDir.exists()) {
            LOGGER.warn("Dimension {} already loaded", dimension);
            return false;
        }

        if (serverLevel == null) {
            LOGGER.warn("ServerLevel is null for dimension: {}", dimension);
            return false;
        }

        AtomicBoolean executeResult = new AtomicBoolean(false);
        executorService.execute(() -> {
            try {
                ZstdFileCompressor compressor = new ZstdFileCompressor();
                compressor.decompressFolder(mainDir, true);

                LOGGER.debug("Copying directory");
                FileUtils.copyDirectory(mainDir, save);
                FileUtils.deleteDirectory(mainDir);

                LOGGER.info("Dimension {} successfully loaded", dimension.toString());
                executeResult.set(true);
            } catch (IOException e) {
                LOGGER.error("Loading error for dimension {}", dimension, e);
                executeResult.set(false);
            }
        });

        return executeResult.get();
    }

    public static boolean copyDimension(ResourceLocation from, ResourceLocation to) {
        AtomicBoolean executeResult = new AtomicBoolean(false);
        Util.ioPool().execute(() -> {
            File fromDir = new File(currentWorld.getPath() + "/dimensions/" + from.getNamespace() + "/" + from.getPath());
            File toDir = new File(currentWorld.getPath() + "/dimensions/" + to.getNamespace() + "/" + to.getPath());

            try {
                LOGGER.debug("Copying dimension from {} to {}", from, to);
                FileUtils.copyDirectory(fromDir, toDir);

                executeResult.set(true);
            } catch (IOException e) {
                LOGGER.error("Error while copying dimension from {} to {}", from, to, e);
                executeResult.set(false);
            }
        });

        return executeResult.get();
    }

    public static void markForDelete(ResourceLocation dimension) {
        LOGGER.warn("Dimension {} marked for deletion", dimension);
        FOR_DELETE.add(dimension);
    }

    public static void unmarkForDelete(ResourceLocation dimension) {
        LOGGER.warn("Dimension {} is no longer marked for deletion", dimension);
        FOR_DELETE.remove(dimension);
    }

    private static void delete() {
        if (FOR_DELETE.isEmpty()) {
            return;
        }

        Util.ioPool().execute(() -> {
            for (ResourceLocation dimension : FOR_DELETE) {
                try {
                    LOGGER.warn("Dimension data {} has been deleted", dimension);

                    File dimensionDir = new File(currentWorld.getPath() + "/dimensions/" + dimension.getNamespace() + "/" + dimension.getPath());
                    FileUtils.deleteDirectory(dimensionDir);
                } catch (IOException e) {
                    LOGGER.error("Error while deleting dimension {}", dimension, e);
                }
            }
        });
    }
}
