package ru.newaymc.newaycore.register;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import ru.newaymc.newaycore.ai.entity.AbstractShooter;
import ru.newaymc.newaycore.ai.utils.TeamRole;
import ru.newaymc.newaycore.worlds.DimensionLoader;
import ru.newaymc.newaycore.worlds.build.WorldRegister;
import ru.newaymc.newaycore.worlds.build.WorldTemplate;

import java.util.Optional;

@EventBusSubscriber
public class ModCommand {

    @SubscribeEvent
    public static void registerCommand(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();

        dispatcher.register(Commands.literal("newaycore").requires(s -> s.hasPermission(4))
                .then(Commands.literal("world")
                        .then(Commands.literal("prepare")
                                .then(Commands.argument("worldId", ResourceLocationArgument.id())
                                        .executes(ModCommand.WorldArgs::prepare)))

                        .then(Commands.literal("load")
                                .then(Commands.argument("worldId", ResourceLocationArgument.id())
                                        .executes(ModCommand.WorldArgs::load)))

                        .then(Commands.literal("teleport").then(Commands.argument("autoLoad", BoolArgumentType.bool())
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .then(Commands.argument("worldId", ResourceLocationArgument.id())
                                                .executes(ModCommand.WorldArgs::teleport)))))

                        .then(Commands.literal("copy").then(Commands.argument("from", ResourceLocationArgument.id())
                                .then(Commands.argument("to", ResourceLocationArgument.id())
                                        .executes(ModCommand.WorldArgs::copy))))

                        .then(Commands.literal("delete")
                                .then(Commands.literal("add")
                                        .then(Commands.argument("location", ResourceLocationArgument.id()).executes(ModCommand.WorldArgs::markForDelete)))
                                .then(Commands.literal("remove")
                                        .then(Commands.argument("location", ResourceLocationArgument.id()).executes(ModCommand.WorldArgs::unmarkForDelete)))))

                .then(Commands.literal("ai").then(Commands.literal("squad").executes(ModCommand.AiArgs::spawnSquad)))
        );
    }

    private static class WorldArgs {

        private static int prepare(CommandContext<CommandSourceStack> context) {
            ResourceLocation dimension = ResourceLocationArgument.getId(context, "worldId");

            Optional<WorldTemplate> worldTemplate = WorldRegister.findDimension(dimension);
            if (worldTemplate.isEmpty()) {
                context.getSource().sendFailure(Component.literal("Dimension not found").withColor(0x990000));
                return 0;
            }
            DimensionLoader.archiveDimension(worldTemplate.get().getDimensionId());

            context.getSource().sendSuccess(() -> Component.literal("Prepare completed"), false);
            return 1;
        }

        private static int load(CommandContext<CommandSourceStack> context) {
            ResourceLocation dimension = ResourceLocationArgument.getId(context, "worldId");

            Optional<WorldTemplate> worldTemplate = WorldRegister.findDimension(dimension);
            if (worldTemplate.isEmpty()) {
                context.getSource().sendFailure(Component.literal("Dimension not found").withColor(0x990000));
                return 0;
            }

            DimensionLoader.loadDimension(worldTemplate.get().getDimensionId());

            context.getSource().sendSuccess(() -> Component.literal("Load completed"), false);
            return 1;
        }

        private static int teleport(CommandContext<CommandSourceStack> context) {
            boolean autoLoad = BoolArgumentType.getBool(context, "autoLoad");
            ResourceLocation dimension = ResourceLocationArgument.getId(context, "worldId");
            Vec3 pos = BlockPosArgument.getBlockPos(context, "coordinates").getCenter();

            Player player = context.getSource().getPlayer();
            if (player == null) {
                context.getSource().sendFailure(Component.literal("Player is null").withColor(0x990000));
                return 0;
            }

            Optional<WorldTemplate> worldTemplate = WorldRegister.findDimension(dimension);
            if (worldTemplate.isEmpty()) {
                context.getSource().sendFailure(Component.literal("Dimension not found").withColor(0x990000));
                return 0;
            }

            DimensionLoader.teleportToWorld(player, pos, worldTemplate.get().getDimensionId(), autoLoad);

            context.getSource().sendSuccess(() -> Component.literal("Teleportation"), false);
            return 1;
        }

        private static int copy(CommandContext<CommandSourceStack> context) {
            ResourceLocation fromDimension = ResourceLocationArgument.getId(context, "from");
            ResourceLocation toDimension = ResourceLocationArgument.getId(context, "to");

            Optional<WorldTemplate> fromWorldTemplate = WorldRegister.findDimension(fromDimension);
            if (fromWorldTemplate.isEmpty()) {
                context.getSource().sendFailure(Component.literal("Dimension " + fromDimension + "not found").withColor(0x990000));
                return 0;
            }

            Optional<WorldTemplate> toWorldTemplate = WorldRegister.findDimension(toDimension);
            if (toWorldTemplate.isEmpty()) {
                context.getSource().sendFailure(Component.literal("Dimension " + toDimension + "not found").withColor(0x990000));
                return 0;
            }

            if (!DimensionLoader.copyDimension(fromDimension, toDimension)) {
                context.getSource().sendFailure(Component.literal("Error while copying dimension").withColor(0x990000));
                return 0;
            }

            context.getSource().sendSuccess(() -> Component.literal("Copying dimension successful"), false);
            return 1;
        }

        private static int markForDelete(CommandContext<CommandSourceStack> context) {
            ResourceLocation dimension = ResourceLocationArgument.getId(context, "location");

            Optional<WorldTemplate> worldTemplate = WorldRegister.findDimension(dimension);
            if (worldTemplate.isEmpty()) {
                return 0;
            }

            DimensionLoader.markForDelete(dimension);
            return 1;
        }

        private static int unmarkForDelete(CommandContext<CommandSourceStack> context) {
            ResourceLocation dimension = ResourceLocationArgument.getId(context, "location");

            Optional<WorldTemplate> worldTemplate = WorldRegister.findDimension(dimension);
            if (worldTemplate.isEmpty()) {
                return 0;
            }

            DimensionLoader.unmarkForDelete(dimension);
            return 1;
        }
    }

    private static class AiArgs {

        private static int spawnSquad(CommandContext<CommandSourceStack> context) {
            ServerLevel level = context.getSource().getLevel();
            BlockPos base = BlockPos.containing(context.getSource().getPosition()).above();

            AbstractShooter commander = ModEntities.SHOOTER_AI_ENTITY.get().spawn(level, base, MobSpawnType.COMMAND);
            if (commander == null) {
                context.getSource().sendFailure(Component.literal("Failed to spawn commander").withColor(0x990000));
                return 0;
            }

            commander.getMemory().setRole(TeamRole.COMMANDER);
            commander.setCustomName(Component.literal("Commander"));
            commander.setCustomNameVisible(true);

            for (int i = 0; i < 4; i++) {
                double angle = Math.PI / 2 * i;
                BlockPos at = base.offset((int) Math.round(Math.cos(angle) * 2), 0, (int) Math.round(Math.sin(angle) * 2));

                AbstractShooter shooter = ModEntities.SHOOTER_AI_ENTITY.get().spawn(level, at, MobSpawnType.COMMAND);
                if (shooter == null) {
                    context.getSource().sendFailure(Component.literal("Failed to spawn shooter #" + (i + 1)).withColor(0x990000));
                    return 0;
                }

                shooter.setCustomName(Component.literal("Soldier " + (i + 1)));
                shooter.setCustomNameVisible(true);
            }

            context.getSource().sendSuccess(() -> Component.literal("Squad spawned"), true);
            return 1;
        }
    }
}
