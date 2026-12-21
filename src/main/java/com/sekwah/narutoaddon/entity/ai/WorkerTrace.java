package com.sekwah.narutoaddon.entity.ai;

import com.sekwah.narutoaddon.config.NarutoConfig;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;

/**
 * Diagnostic trace for every clone: worker shifts and combat copies alike.
 *
 * <p>Every clone reports what it is doing through this class. The latest state and detail are
 * always stored on the clone (in a transient {@link Data} block, not saved to NBT) so
 * {@code /naruto debug clones} (or its legacy alias {@code /naruto debug workers}) can dump what
 * every live clone is thinking even while the verbose log is off. When
 * {@link NarutoConfig#workerDebugLog} is on (it is on by default), state changes, failures,
 * technique/action events and a periodic heartbeat are written to the {@code narutoaddon} server
 * logger, so a bad clone is readable straight from {@code run/logs/latest.log} with the
 * {@code [CloneTrace]} prefix. Every line carries the world game time as {@code t=<ticks>}.</p>
 *
 * <p>Chat output is separate: it only happens when {@link NarutoConfig#cloneDebugChat} is enabled,
 * and is off by default so normal players do not get a wall of clone text.</p>
 *
 * <p>The trace is strictly observational: calling it never changes AI decisions.</p>
 */
public final class WorkerTrace {

    private static final Logger LOGGER = LoggerFactory.getLogger("narutoaddon");

    /** How often an unchanged state repeats as a heartbeat, in ticks. */
    public static final int HEARTBEAT_TICKS = 100;

    /** Ticks between ordinary state-change lines for one clone, so a busy fight stays readable. */
    public static final int MIN_STATE_INTERVAL = 10;

    private WorkerTrace() {
    }

    /** Per-clone transient trace fields, owned by {@link ShadowCloneEntity} and never saved. */
    public static final class Data {
        public String state = "";
        public String detail = "";
        public String loggedState = "";
        public String loggedDetail = "";
        public int lastLogTick = -1000;
    }

    /**
     * Records the clone's current state and logs it when it changed or when the heartbeat is due.
     * The detail should be stable for the duration of a state (coordinates of the chosen target,
     * not a per-tick countdown), otherwise every tick would look like a transition.
     */
    public static void state(ShadowCloneEntity clone, String state, String detail) {
        if (clone == null) {
            return;
        }
        String nextState = clean(state);
        String nextDetail = clean(detail);
        Data data = clone.getWorkerTraceData();
        boolean changed = !nextState.equals(data.loggedState) || !nextDetail.equals(data.loggedDetail);
        data.state = nextState;
        data.detail = nextDetail;
        if (clone.level().isClientSide || !NarutoConfig.workerDebugLog) {
            return;
        }
        int now = clone.tickCount;
        if (!changed) {
            if (now - data.lastLogTick >= HEARTBEAT_TICKS) {
                emit(clone, data, nextState, nextDetail, ChatFormatting.YELLOW, false);
            }
            return;
        }
        if (now - data.lastLogTick < MIN_STATE_INTERVAL && data.lastLogTick >= 0) {
            return;
        }
        emit(clone, data, nextState, nextDetail, ChatFormatting.YELLOW, false);
    }

    /** Logs a one-off event (spawn, pop, catch, technique used, plan made...) immediately. */
    public static void event(ShadowCloneEntity clone, String state, String detail) {
        if (clone == null) {
            return;
        }
        String nextState = clean(state);
        String nextDetail = clean(detail);
        Data data = clone.getWorkerTraceData();
        data.state = nextState;
        data.detail = nextDetail;
        if (clone.level().isClientSide || !NarutoConfig.workerDebugLog) {
            return;
        }
        emit(clone, data, nextState, nextDetail, ChatFormatting.GOLD, false);
    }

    /** Logs a problem the clone ran into: no tool, stuck target, no water, broken path... */
    public static void fail(ShadowCloneEntity clone, String state, String detail) {
        if (clone == null) {
            return;
        }
        String nextState = clean(state);
        String nextDetail = clean(detail);
        Data data = clone.getWorkerTraceData();
        data.state = nextState;
        data.detail = nextDetail;
        if (clone.level().isClientSide || !NarutoConfig.workerDebugLog) {
            return;
        }
        emit(clone, data, nextState, nextDetail, ChatFormatting.RED, true);
    }

    /** Logs a state change even if the per-clone transition throttle has not elapsed yet. */
    public static void important(ShadowCloneEntity clone, String state, String detail) {
        if (clone == null) {
            return;
        }
        String nextState = clean(state);
        String nextDetail = clean(detail);
        Data data = clone.getWorkerTraceData();
        data.state = nextState;
        data.detail = nextDetail;
        if (clone.level().isClientSide || !NarutoConfig.workerDebugLog) {
            return;
        }
        emit(clone, data, nextState, nextDetail, ChatFormatting.YELLOW, false);
    }

    /** @return compact kind/job/role label shared by log lines and dumps. */
    private static String kindLabel(ShadowCloneEntity clone) {
        if (clone.isWorker()) {
            return "Worker/" + clone.getWorkerJob().name();
        }
        if (clone.isMeditating()) {
            return "Meditating";
        }
        return "Combat/" + CloneCombatAI.effectiveRole(clone).name();
    }

    private static void emit(ShadowCloneEntity clone, Data data, String state, String detail,
                             ChatFormatting color, boolean warning) {
        data.loggedState = state;
        data.loggedDetail = detail;
        data.lastLogTick = clone.tickCount;
        String kind = kindLabel(clone);
        String ownerName = safeOwnerName(clone);
        long gameTime = clone.level().getGameTime();
        String suffix = describePositionAndBody(clone);
        String detailPart = detail.isEmpty() ? "" : " " + detail;
        String traceId = clone.getTraceId();
        String plain = "[CloneTrace " + kind + "#" + clone.getId()
                + " trace=" + traceId + " owner=" + ownerName + "] "
                + state + detailPart + " | t=" + gameTime + " " + suffix;
        if (warning) {
            LOGGER.warn(plain);
        } else {
            LOGGER.info(plain);
        }
        if (!NarutoConfig.cloneDebugChat) {
            return;
        }
        Player owner = clone.getOwner();
        if (owner == null) {
            return;
        }
        MutableComponent line = Component.literal("[Clone " + kind + "#" + clone.getId()
                        + " trace=" + traceId + "] ")
                .withStyle(ChatFormatting.DARK_GRAY)
                .append(Component.literal(state).withStyle(color));
        if (!detail.isEmpty()) {
            line.append(Component.literal(" " + detail).withStyle(ChatFormatting.GRAY));
        }
        line.append(Component.literal(" | t=" + gameTime + " " + suffix)
                .withStyle(ChatFormatting.DARK_GRAY));
        owner.displayClientMessage(line, false);
    }

    private static String clean(String text) {
        return text == null ? "" : text.trim();
    }

    /** Compact one-line snapshot used by {@code /naruto debug clones} and {@code ... workers}. */
    public static String describe(ShadowCloneEntity clone) {
        Data data = clone.getWorkerTraceData();
        String state = data.state.isEmpty() ? "UNKNOWN" : data.state;
        String detail = data.detail.isEmpty() ? "" : " detail=" + data.detail;
        return "#" + clone.getId()
                + " trace=" + clone.getTraceId()
                + " kind=" + kindLabel(clone)
                + " owner=" + safeOwnerName(clone)
                + " state=" + state
                + detail
                + " | t=" + clone.level().getGameTime()
                + " " + describePositionAndBody(clone);
    }

    private static String safeOwnerName(ShadowCloneEntity clone) {
        String name = clone.getOwnerName();
        return name == null || name.isEmpty() ? "?" : name;
    }

    /** Shared suffix: position, remaining life, health, held tool, torches, bag, chakra. */
    public static String describePositionAndBody(ShadowCloneEntity clone) {
        BlockPos pos = clone.blockPosition();
        StringBuilder suffix = new StringBuilder();
        suffix.append("pos=(").append(pos.getX()).append(", ").append(pos.getY()).append(", ")
                .append(pos.getZ()).append(')');
        int lifeTicks = Math.max(0, clone.remainingLifetimeTicks());
        suffix.append(" life=").append(lifeTicks / 20).append('s');
        suffix.append(" hp=").append(String.format(Locale.ROOT, "%.1f", clone.getHealth()));
        suffix.append(" hand=").append(describeHand(clone.getMainHandItem()));
        suffix.append(" torches=").append(clone.getWorkerTorches());
        suffix.append(" bag=").append(clone.getWorkerBagStacks());
        suffix.append(" chakra=").append(String.format(Locale.ROOT, "%.1f/%.1f",
                clone.getCloneChakra(), clone.getMaxCloneChakra()));
        return suffix.toString();
    }

    private static String describeHand(ItemStack stack) {
        if (stack.isEmpty()) {
            return "empty";
        }
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        if (stack.isDamageableItem()) {
            int left = Math.max(0, stack.getMaxDamage() - stack.getDamageValue());
            return id + "[" + left + "/" + stack.getMaxDamage() + "]";
        }
        return id + "x" + stack.getCount();
    }
}
