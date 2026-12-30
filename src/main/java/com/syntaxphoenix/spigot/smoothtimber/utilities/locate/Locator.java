package com.syntaxphoenix.spigot.smoothtimber.utilities.locate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.function.Supplier;

import org.bukkit.Location;
import org.bukkit.block.BlockState;

import com.syntaxphoenix.spigot.smoothtimber.config.config.CutterConfig;
import com.syntaxphoenix.spigot.smoothtimber.platform.Platform;
import com.syntaxphoenix.spigot.smoothtimber.utilities.ListQueue;
import com.syntaxphoenix.spigot.smoothtimber.utilities.limit.IntCounter;
import com.syntaxphoenix.spigot.smoothtimber.utilities.task.ObjectTask;

public abstract class Locator {

    private static final long MIN_SYNC_WAIT_MILLIS = 1000L;

    private static final ThreadLocal<Boolean> OWNING_THREAD = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static volatile boolean syncDetection = false;
    private static volatile boolean asyncAccessBlocked = false;

    private static LocationResolver LOCATION_RESOLVER = DefaultResolver.INSTANCE;

    public static void setSyncBlockDetection(final boolean sync) {
        syncDetection = sync;
    }

    public static void setLocationResolver(final LocationResolver resolver) {
        LOCATION_RESOLVER = resolver == null ? DefaultResolver.INSTANCE : resolver;
    }

    public static LocationResolver getLocationResolver() {
        return LOCATION_RESOLVER;
    }

    public static BlockState getBlockState(final Location location) {
        return access(location, () -> location.getBlock().getState(), null);
    }

    /**
     * Reads all block states in one go instead of scheduling a task per block.
     */
    public static Map<Location, BlockState> getBlockStates(final Location anchor, final Collection<Location> locations) {
        return access(anchor, () -> {
            final Map<Location, BlockState> states = new HashMap<>();
            for (final Location location : locations) {
                states.put(location, location.getBlock().getState());
            }
            return states;
        }, Collections.emptyMap());
    }

    /**
     * Runs a world access on a thread that is allowed to do it.
     *
     * @return the result, or the fallback when there is none in time.
     */
    public static <T> T access(final Location location, final Supplier<T> access, final T fallback) {
        if (OWNING_THREAD.get()) {
            return orFallback(access.get(), fallback);
        }
        final Platform platform = Platform.getPlatform();
        if (platform.isOwnedByCurrentThread(location)) {
            return orFallback(access.get(), fallback);
        }
        if (!syncDetection && !asyncAccessBlocked && !platform.isRegional()) {
            try {
                return orFallback(access.get(), fallback);
            } catch (final RuntimeException ignore) {
                // The server doesn't allow async access, don't try again
                asyncAccessBlocked = true;
            }
        }
        final ObjectTask<T> task = new ObjectTask<>(access);
        platform.regionalSyncTask(location, task);
        return orFallback(task.get(Math.max(CutterConfig.GLOBAL_SYNC_TIME, MIN_SYNC_WAIT_MILLIS)), fallback);
    }

    /**
     * Runs an action whose world accesses are all known to happen on the owning
     * thread, such as inside of a block event.
     */
    public static <T> T onOwningThread(final Supplier<T> action) {
        if (OWNING_THREAD.get()) {
            return action.get();
        }
        OWNING_THREAD.set(Boolean.TRUE);
        try {
            return action.get();
        } finally {
            OWNING_THREAD.set(Boolean.FALSE);
        }
    }

    private static <T> T orFallback(final T value, final T fallback) {
        return value == null ? fallback : value;
    }

    public static void locateWood(final Location breakPoint, final List<Location> output, final int limit) {
        int roots = CutterConfig.ROOT_DEPTH;
        final int radius = CutterConfig.CHECK_RADIUS;
        final int test = CutterConfig.CHECK_RADIUS / 2;
        final IntCounter counter = new IntCounter();
        final Queue<Location> layers = new ListQueue<>();
        layers.offer(new Location(breakPoint.getWorld(), breakPoint.getBlockX(), breakPoint.getBlockY() - roots, breakPoint.getBlockZ()));
        final LocationResolver resolver = DefaultResolver.INSTANCE;
        final Queue<Location> current = new ListQueue<>();
        final ArrayList<Location> testList = new ArrayList<>();
        final IntCounter testCounter = new IntCounter();
        while (counter.get() != limit) {
            if (layers.peek() == null) {
                if (roots != -1) {
                    layers.offer(new Location(breakPoint.getWorld(), breakPoint.getBlockX(), breakPoint.getBlockY() - roots,
                        breakPoint.getBlockZ()));
                    continue;
                }
                break;
            }
            current.offer(layers.poll());
            while (current.peek() != null) {
                final List<Location> resolve = resolver.resolve(current.poll(), radius, output, counter, limit);
                if (resolve == null) {
                    continue;
                }
                for (final Location location : resolve) {
                    current.offer(location);
                    testCounter.reset();
                    testList.clear();
                    final List<Location> above = resolver.resolve(
                        new Location(location.getWorld(), location.getBlockX(), location.getBlockY() + 1, location.getBlockZ()), test,
                        testList, testCounter, -1, true);
                    for (final Location tmp : above) {
                        layers.offer(tmp);
                    }
                }
            }
            if (roots != -1) {
                roots--;
            }
        }
    }

    public static boolean isPlayerPlaced(final Location location) {
        return DefaultResolver.INSTANCE.isPlayerPlaced(location);
    }
}
