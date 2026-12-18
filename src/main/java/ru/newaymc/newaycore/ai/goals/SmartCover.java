package ru.newaymc.newaycore.ai.goals;


import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import ru.newaymc.newaycore.NewaycoreMod;
import ru.newaymc.newaycore.ai.entity.AbstractShooter;
import ru.newaymc.newaycore.ai.memory.Memory;
import ru.newaymc.newaycore.ai.utils.Cover;
import ru.newaymc.newaycore.ai.utils.Order;
import ru.newaymc.newaycore.ai.utils.State;

import java.util.*;

/**
 * EXPERIMENTAL REWRITE
 */
public class SmartCover extends Goal {

    private static final int SEARCH_RADIUS = 8;
    private static final int RESCAN_INTERVAL_TICKS = 10;
    private static final int MAX_COVER_STEPS = 3;
    private static final double MIN_ENEMY_DISTANCE = 5.0;
    private static final double SAFETY_MODIFIER = 0.4;
    private static final double DISTANCE_MODIFIER = 0.5;
    private static final double REACHED_DISTANCE_SQR = 1.0;

    private static final TagKey<Block> TERRAIN = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(NewaycoreMod.MODID, "terrain"));

    private final AbstractShooter shooter;

    private Cover chosenCover;
    private int lastScanTick = Integer.MIN_VALUE;
    private Vec3 targetPos;

    public SmartCover(AbstractShooter shooter) {
        this.shooter = shooter;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        Memory memory = shooter.getMemory();

        return memory.getState() != State.CALM && memory.getLastTargetPos() != null && needsCover();
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    private boolean needsCover() {
        Memory memory = shooter.getMemory();
        return shooter.getHealth() <= shooter.getMaxHealth() * 0.5f || memory.getCurrentOrder() == Order.DEFEND;
    }

    @Override
    public void start() {
        chosenCover = null;
        lastScanTick = Integer.MIN_VALUE;
    }

    @Override
    public void tick() {
        targetPos = shooter.getMemory().getLastTargetPos();
        if (targetPos == null) {
            return;
        }

        if ((chosenCover == null || reached(chosenCover))
                && shooter.tickCount - lastScanTick >= RESCAN_INTERVAL_TICKS) {
            lastScanTick = shooter.tickCount;
            chosenCover = findBestCover();                // может вернуть null — это нормально
        }
        if (chosenCover == null) {
            return;
        }

        Memory memory = shooter.getMemory();
        memory.setInCover(true);
        memory.setCurrentCover(chosenCover);
        memory.setAllowAttack(true);

        if (reached(chosenCover)) {
            shooter.getNavigation().stop();               // пришли — стоим в укрытии (без setPos-телепортации)
        } else {
            Vec3 v = chosenCover.vec3();
            shooter.getNavigation().moveTo(v.x(), v.y(), v.z(), 1.1);
        }
    }

    @Override
    public void stop() {
        chosenCover = null;                               // ОБЯЗАТЕЛЬНО сбрасываем
        shooter.getNavigation().stop();
        Memory memory = shooter.getMemory();
        memory.setAllowAttack(true);
        memory.setCurrentCover(null);
        memory.setInCover(false);
    }

    private boolean reached(Cover cover) {
        return shooter.distanceToSqr(cover.vec3()) <= REACHED_DISTANCE_SQR;
    }

    private List<Cover> findPossibleCovers() {
        Level world = shooter.level();
        BlockPos origin = shooter.blockPosition();
        Direction facing = shooter.getDirection();
        List<Cover> possible = new ArrayList<>();

        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-SEARCH_RADIUS, 0, -SEARCH_RADIUS), origin.offset(SEARCH_RADIUS, 0, SEARCH_RADIUS))) {
            if (!world.hasChunkAt(pos)) {
                continue;                                 // не догружаем чанки синхронно
            }

            if (world.getBlockState(pos).is(TERRAIN)) {
                continue;
            }

            Vec3 candidate = Vec3.atBottomCenterOf(pos);
            boolean found = false;
            for (int step = 0; step < MAX_COVER_STEPS; step++) {
                candidate = stepAwayFromFacing(candidate, facing);
                BlockPos cp = BlockPos.containing(candidate);
                if (world.hasChunkAt(cp) && world.getBlockState(cp).canOcclude()) {
                    found = true;
                    break;
                }
            }
            if (found) {
                possible.add(new Cover(candidate, shooter.distanceToSqr(candidate)));
            }
        }
        return possible;
    }

    private Cover findBestCover() {
        List<Cover> covers = findPossibleCovers();
        if (covers.isEmpty()) {
            return null;
        }

        Set<BlockPos> blocked = collectBlockedPositions();
        Cover best = null;
        double bestScore = Double.NEGATIVE_INFINITY;

        for (Cover cover : covers) {
            double score = DISTANCE_MODIFIER * cover.distance() + SAFETY_MODIFIER * evaluateSafety(cover);

            if (blocked.contains(BlockPos.containing(cover.vec3()))) {
                score = 0.0;
            }

            if (cover.vec3().distanceTo(targetPos) <= MIN_ENEMY_DISTANCE) {
                score *= 0.5;
            }

            if (shooter.getHealth() <= shooter.getMaxHealth() * 0.3f) {
                score *= 1.2;
            }

            if (score > bestScore) {
                bestScore = score;
                best = cover;
            }
        }
        return best;
    }

    private double evaluateSafety(Cover cover) {
        double distToTarget = cover.vec3().distanceTo(targetPos);
        if (distToTarget < 3.0) {
            return 0.0;
        }
        return 0.7 + 0.3 * Math.min(1.0, distToTarget / 10.0);
    }

    private Set<BlockPos> collectBlockedPositions() {
        Set<BlockPos> blocked = new HashSet<>();
        for (AbstractShooter mate : shooter.getMemory().getTeammates()) {
            Memory memory = mate.getMemory();
            if (memory.isInCover() && memory.getCurrentCover() != null) {
                blocked.add(BlockPos.containing(memory.getCurrentCover().vec3()));
            }
        }
        return blocked;
    }

    private Vec3 stepAwayFromFacing(Vec3 vec, Direction facing) {
        return switch (facing) {
            case SOUTH -> new Vec3(vec.x, vec.y, vec.z - 1);
            case NORTH -> new Vec3(vec.x, vec.y, vec.z + 1);
            case WEST  -> new Vec3(vec.x + 1, vec.y, vec.z);
            case EAST  -> new Vec3(vec.x - 1, vec.y, vec.z);
            default    -> vec;
        };
    }
}
