package com.teamranks.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Loads editable MiniMessage templates from messages.yml and renders them safely.
 */
public final class Messages {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    private final YamlConfiguration config;
    private final String prefix;

    public Messages(Path messagesFile) {
        this.config = Files.exists(messagesFile)
                ? YamlConfiguration.loadConfiguration(messagesFile.toFile())
                : new YamlConfiguration();
        this.prefix = config.getString("prefix", "<dark_gray>[<gold>TeamRanks</gold>]</dark_gray> ");
    }

    public Component parse(String raw) {
        return MM.deserialize(raw);
    }

    public Component get(String key) {
        return get(key, Map.of());
    }

    public Component get(String key, Map<String, String> placeholders) {
        String template = config.getString(key, "<red>Missing message: " + key + "</red>");
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            template = template.replace("{" + entry.getKey() + "}", escapeMiniMessage(entry.getValue()));
        }
        return MM.deserialize(prefix + template);
    }

    public Component raw(String template) {
        return MM.deserialize(prefix + template);
    }

    public void send(CommandSender sender, String key) {
        sender.sendMessage(get(key));
    }

    public void send(CommandSender sender, String key, Map<String, String> placeholders) {
        sender.sendMessage(get(key, placeholders));
    }

    public static String formatDuration(long totalSeconds) {
        if (totalSeconds <= 0) {
            return "0s";
        }
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        StringBuilder sb = new StringBuilder();
        if (hours > 0) sb.append(hours).append("h ");
        if (minutes > 0 || hours > 0) sb.append(minutes).append("m ");
        sb.append(seconds).append("s");
        return sb.toString().trim();
    }

    private static String escapeMiniMessage(String input) {
        if (input == null) return "";
        return MM.escapeTags(input);
    }
}
