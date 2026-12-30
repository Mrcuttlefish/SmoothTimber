package com.syntaxphoenix.spigot.smoothtimber.compatibility.logblock;

import java.util.Map;

import org.bukkit.Location;
import org.bukkit.block.BlockState;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import com.syntaxphoenix.spigot.smoothtimber.event.AsyncPlayerChoppedTreeEvent;
import com.syntaxphoenix.spigot.smoothtimber.utilities.locate.Locator;

import de.diddiz.LogBlock.Actor;
import de.diddiz.LogBlock.Consumer;

public class LogBlockChopListener implements Listener {

    private final Consumer logblockConsumer;

    public LogBlockChopListener(final Consumer logblockConsumer) {
        this.logblockConsumer = logblockConsumer;
    }

    @EventHandler
    public void onChopEvent(final AsyncPlayerChoppedTreeEvent event) {
        final Actor actor = new Actor("#sm_" + event.getPlayer().getName());
        final Map<Location, BlockState> states = Locator.getBlockStates(event.getTreeLocation(), event.getBlockLocations());
        for (final Location location : event.getBlockLocations()) {
            final BlockState state = states.get(location);
            if (state == null) {
                continue;
            }
            logblockConsumer.queueBlockBreak(actor, location, state.getBlockData());
        }
    }

}
