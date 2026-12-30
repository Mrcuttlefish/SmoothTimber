package com.syntaxphoenix.spigot.smoothtimber.enchant;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.Tag;

/**
 * Reads {@code enchantments.timber.enabled} straight from the config file.
 *
 * <p>
 * Enchantments can only be registered while the server bootstraps, which is
 * long before {@code CutterConfig} can be loaded. Only the YAML nodes are read,
 * so nothing in the file is turned into Bukkit types that don't exist yet.
 */
final class TimberEnchantToggle {

    private static final String[] PATH = {
        "enchantments",
        "timber",
        "enabled"
    };

    private TimberEnchantToggle() {
    }

    /**
     * @return false only when the file turns the enchantment off. Enabled is the
     *         default, the same as in {@code CutterConfig}.
     */
    static boolean isEnabled(final File file) throws IOException {
        if (!file.isFile()) {
            return true;
        }

        Node node;
        try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            node = new Yaml().compose(reader);
        }

        for (final String key : PATH) {
            node = child(node, key);
        }

        if (!(node instanceof ScalarNode) || !Tag.BOOL.equals(node.getTag())) {
            return true;
        }

        final String value = ((ScalarNode) node).getValue().toLowerCase();
        return !value.equals("false") && !value.equals("no") && !value.equals("off");
    }

    private static Node child(final Node node, final String key) {
        if (node instanceof MappingNode) {
            for (final NodeTuple tuple : ((MappingNode) node).getValue()) {
                if (tuple.getKeyNode() instanceof ScalarNode && key.equals(((ScalarNode) tuple.getKeyNode()).getValue())) {
                    return tuple.getValueNode();
                }
            }
        }
        return null;
    }

}
