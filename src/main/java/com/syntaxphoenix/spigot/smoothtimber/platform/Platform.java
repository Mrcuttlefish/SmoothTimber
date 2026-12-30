package com.syntaxphoenix.spigot.smoothtimber.platform;

import org.bukkit.Location;

import com.syntaxphoenix.spigot.smoothtimber.SmoothTimber;
import com.syntaxphoenix.spigot.smoothtimber.utilities.Container;
import com.syntaxphoenix.syntaxapi.reflection.ClassCache;

public abstract class Platform {

    private static final Container<Platform> platform = Container.of();

    public static Platform getPlatform() {
        if (platform.isPresent()) {
            return platform.get();
        }
        return platform.replace(createPlatform(SmoothTimber.get())).get();
    }

    public static void shutdown() {
        final Platform platform = Platform.platform.get();
        Platform.platform.replace(null);
        platform.internalShutdown();
    }

    private static Platform createPlatform(final SmoothTimber plugin) {
        // Paper ships the event class too, only Folia has the server class
        if (ClassCache.getOptionalClass("io.papermc.paper.threadedregions.RegionizedServer").isPresent()) {
            return new FoliaPlatform(plugin);
        }
        return new SpigotPlatform(plugin);
    }

    protected abstract void internalShutdown();

    public boolean isRegional() {
        return false;
    }

    /**
     * @return true when the current thread may access the block at this location.
     */
    public abstract boolean isOwnedByCurrentThread(Location location);

    public void regionalTask(final Location location, final Runnable runnable) {
        runnable.run();
    }

    public void regionalSyncTask(final Location location, final Runnable runnable) {
        syncTask(runnable);
    }

    public void regionalSyncTaskLater(final Location location, final Runnable runnable, final long delay) {
        syncTaskLater(runnable, delay);
    }

    public void regionalAsyncTask(final Location location, final Runnable runnable) {
        asyncTask(runnable);
    }

    public void regionalAsyncTaskLater(final Location location, final Runnable runnable, final long delay) {
        asyncTaskLater(runnable, delay);
    }

    public abstract void syncTask(Runnable runnable);

    public abstract void syncTaskLater(Runnable runnable, long delay);

    public abstract void syncTaskTimer(Runnable runnable, long delay, long repeat);

    public abstract void asyncTask(Runnable runnable);

    public abstract void asyncTaskLater(Runnable runnable, long delay);

    public abstract void asyncTaskTimer(Runnable runnable, long delay, long repeat);

}