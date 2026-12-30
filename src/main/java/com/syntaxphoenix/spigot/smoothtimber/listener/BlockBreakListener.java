package com.syntaxphoenix.spigot.smoothtimber.listener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.plugin.Plugin;

import com.syntaxphoenix.spigot.smoothtimber.SmoothTimber;
import com.syntaxphoenix.spigot.smoothtimber.config.Message;
import com.syntaxphoenix.spigot.smoothtimber.config.config.CutterConfig;
import com.syntaxphoenix.spigot.smoothtimber.enchant.TimberEnchantment;
import com.syntaxphoenix.spigot.smoothtimber.event.AsyncPlayerTreeFallEvent;
import com.syntaxphoenix.spigot.smoothtimber.platform.Platform;
import com.syntaxphoenix.spigot.smoothtimber.utilities.PlayerState;
import com.syntaxphoenix.spigot.smoothtimber.utilities.PluginUtils;
import com.syntaxphoenix.spigot.smoothtimber.utilities.TreeReplanter;
import com.syntaxphoenix.spigot.smoothtimber.utilities.cooldown.CooldownHelper;
import com.syntaxphoenix.spigot.smoothtimber.utilities.limit.Limiter;
import com.syntaxphoenix.spigot.smoothtimber.utilities.locate.DefaultResolver;
import com.syntaxphoenix.spigot.smoothtimber.utilities.locate.LocationResolver;
import com.syntaxphoenix.spigot.smoothtimber.utilities.locate.Locator;
import com.syntaxphoenix.spigot.smoothtimber.version.manager.VersionChanger;
import com.syntaxphoenix.spigot.smoothtimber.version.manager.WoodType;
import com.syntaxphoenix.syntaxapi.random.NumberGeneratorType;
import com.syntaxphoenix.syntaxapi.random.RandomNumberGenerator;

public class BlockBreakListener implements Listener {

    private volatile boolean warnedEmptyScan = false;
    private volatile boolean warnedFailedLookup = false;

    private final RandomNumberGenerator generator = NumberGeneratorType.MURMUR.create(System.currentTimeMillis() >> 3);

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBlockBreak(final BlockBreakEvent event) {
        if (event.isCancelled()) {
            return;
        }

        final VersionChanger change = PluginUtils.CHANGER;
        if (!change.isWoodBlock(event.getBlock().getState())) {
            return;
        }

        final Player player = event.getPlayer();

        if (!PlayerState.isPermitted(player)) {
            return;
        }

        if (CutterConfig.ENABLE_WORLD) {
            final boolean contains = CutterConfig.WORLD_LIST.contains(event.getBlock().getWorld().getName());
            if (CutterConfig.ENABLE_WORLD_BLACKLIST == contains) {
                return;
            }
        }

        if (CutterConfig.SNEAK.test(() -> player.isSneaking()) || CutterConfig.TOGGLEABLE.test(() -> SmoothTimber.STORAGE.hasToggled(player.getUniqueId()))) {
            return;
        }

        if (CutterConfig.ENABLE_COOLDOWN && CooldownHelper.isTriggered(player.getUniqueId())) {
            final String time = CooldownHelper.getFormattedTime(player.getUniqueId());

            player.sendMessage(Message.GLOBAL_PREFIX.colored() + ' ' + Message.COOLDOWN_WAIT.colored(new String[] {
                "%time%",
                time
            }));

            event.setCancelled(true);
            return;
        }

        if (change.hasCuttingItemInHand(player)) {
            final ItemStack tool = change.getItemInHand(player);
            if (CutterConfig.TIMBER_ENCHANTMENT_ENABLED && TimberEnchantment.isRegistered()
                && !TimberEnchantment.hasTimber(tool)) {
                return;
            }

            if (!change.hasPermissionForCuttingItem(player, tool)) {
                return;
            }

            final Location location = event.getBlock().getLocation();
            if (Locator.onOwningThread(() -> Locator.isPlayerPlaced(location))) {
                return;
            }

            final int limit = Limiter.getLimit(player);
            final ArrayList<Location> woodBlocks = new ArrayList<>();
            final Map<Location, BlockState> states = new HashMap<>();
            try {
                Locator.onOwningThread(() -> {
                    Locator.locateWood(location, woodBlocks, limit);
                    for (final Location woodBlock : woodBlocks) {
                        states.put(woodBlock, woodBlock.getBlock().getState());
                    }
                    return null;
                });
            } catch (final RuntimeException exception) {
                PluginUtils.sendConsoleError("Failed to locate the tree, the block is broken normally instead", exception);
                return;
            }

            if (woodBlocks.isEmpty()) {
                if (!warnedEmptyScan) {
                    warnedEmptyScan = true;
                    Bukkit.getLogger().warning("[SmoothTimber] The tree detection found no wood at " + location + " (block: "
                        + event.getBlock().getType() + ", platform: " + Platform.getPlatform().getClass().getSimpleName() + ", radius: "
                        + CutterConfig.CHECK_RADIUS + ", depth: " + CutterConfig.ROOT_DEPTH + ", limit: " + limit
                        + "). The block is broken normally instead.");
                }
                return;
            }

            event.setCancelled(true);
            CooldownHelper.trigger(player);

            Platform.getPlatform().asyncTask((Runnable) () -> {
                final int maxItems = CutterConfig.ENABLE_LUCK ? change.getMaxDropCount(tool) : 1;
                final LocationResolver resolver = Locator.getLocationResolver();
                final String check = CutterConfig.LOGGING_PLUGIN_CHECK;
                if (!(resolver instanceof DefaultResolver) && !"none".equals(check)) {
                    if (isLoggedAsPlayerPlaced(resolver, location, states.get(location))) {
                        CooldownHelper.reset(player);
                        breakNormally(location, change, tool);
                        return;
                    }
                    if ("all".equals(check)) {
                        woodBlocks.removeIf(woodBlock -> !woodBlock.equals(location)
                            && isLoggedAsPlayerPlaced(resolver, woodBlock, states.get(woodBlock)));
                    }
                    if (woodBlocks.isEmpty()) {
                        CooldownHelper.reset(player);
                        breakNormally(location, change, tool);
                        return;
                    }
                }

                if (SmoothTimber.triggerChopEvent(player, location, change, tool, woodBlocks, limit)) {
                    CooldownHelper.reset(player);
                    return;
                }

                SmoothTimber.triggerChoppedEvent(player, location, change, tool, woodBlocks, limit);

                Platform.getPlatform().regionalSyncTask(location, new Runnable() {
                    @Override
                    public void run() {
                        final AsyncPlayerTreeFallEvent event = SmoothTimber.buildFallEvent(player, location, change, tool);
                        final boolean animated = CutterConfig.ENABLE_ANIMATION;
                        final boolean collect = CutterConfig.INSTANT_COLLECT;
                        final Plugin plugin = SmoothTimber.get();
                        final Map<Location, Material> felledLogs = new LinkedHashMap<>();
                        for (final Location woodBlock : woodBlocks) {
                            final Block block = woodBlock.getBlock();
                            final WoodType wood = change.getWoodTypeFromBlock(block);
                            if (wood != null && block != null && change.hasPermissionForWoodType(player, wood)) {
                                if (player.getGameMode() != GameMode.CREATIVE && change.removeDurabilityFromItem(tool) == null) {
                                    if (CutterConfig.PREVENT_TOOL_BREAK && tool.getAmount() > 0) {
                                        player.sendMessage(Message.GLOBAL_PREFIX.colored() + ' ' + Message.TOOL_ALMOST_BROKEN.colored());
                                    }
                                    break;
                                }

                                event.add(wood);

                                felledLogs.put(woodBlock, block.getType());

                                final int amount = maxItems <= 1 ? maxItems : generateAmount(maxItems);
                                if (animated) {
                                    final Entity entity = change.toFallingBlock(block);
                                    entity.setMetadata("STAnimate", new FixedMetadataValue(plugin, amount));
                                    if (collect) {
                                        entity.setMetadata("STCollect", new FixedMetadataValue(plugin, player.getUniqueId().toString()));
                                    }
                                    continue;
                                }

                                if (collect) {
                                    final ItemStack stack = change.getItemFromBlock(block);
                                    stack.setAmount(amount);
                                    player.getInventory().addItem(stack);
                                    continue;
                                }

                                change.dropItemByBlock(block, amount);
                            }
                        }

                        if (CutterConfig.AUTO_SAPLING_ENABLED && CutterConfig.AUTO_SAPLING_REPLANT && !felledLogs.isEmpty()) {
                            TreeReplanter.replant(player, felledLogs);
                        }

                        Platform.getPlatform().asyncTask(() -> SmoothTimber.triggerFallEvent(event));
                    }

                    private int generateAmount(final int max) {
                        int drop = 1;
                        final float more = 1f / (max + 1);
                        float previous = more * 2f;
                        float next = more * 3f;
                        final float chance = generator.nextFloat() * (float) CutterConfig.LUCK_MULTIPLIER;

                        while (true) {
                            if ((previous >= chance) || (chance <= next)) {
                                if (previous < chance && chance < next) {
                                    drop++;
                                }
                                break;
                            }

                            drop++;
                            previous = next;
                            next += more;
                        }

                        return Math.min(drop, 64);
                    }

                });
            });
        }

    }

    private boolean isLoggedAsPlayerPlaced(final LocationResolver resolver, final Location location, final BlockState state) {
        if (state == null) {
            return false;
        }
        try {
            return resolver.isLoggedAsPlayerPlaced(location, state);
        } catch (final RuntimeException exception) {
            if (!warnedFailedLookup) {
                warnedFailedLookup = true;
                PluginUtils.sendConsoleError("Failed to check if a block was placed by a player using "
                    + resolver.getClass().getSimpleName() + ", such blocks are treated as natural (only reported once)", exception);
            }
            return false;
        }
    }

    private void breakNormally(final Location location, final VersionChanger change, final ItemStack tool) {
        Platform.getPlatform().regionalSyncTask(location, () -> {
            final Block block = location.getBlock();
            if (change.isWoodBlock(block.getState())) {
                block.breakNaturally(tool);
            }
        });
    }

}
