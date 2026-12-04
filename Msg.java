package pl.generatory;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** Pomocnik do wiadomości i przedmiotów (Adventure). */
public final class Msg {
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final LegacyComponentSerializer LEG = LegacyComponentSerializer.legacyAmpersand();
    public static final String PREFIX = "<dark_gray>[<gold>Generatory<dark_gray>] <gray>";

    private Msg() {}

    public static Component mm(String s) {
        return MM.deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    public static Component legacy(String s) {
        return LEG.deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    public static String esc(String s) {
        return MM.escapeTags(s);
    }

    public static void send(CommandSender to, String mm) {
        to.sendMessage(mm(PREFIX + mm));
    }

    public static void send(CommandSender to, Component c) {
        to.sendMessage(mm(PREFIX).append(c));
    }

    public static ItemStack item(Material m, Component name, List<Component> lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(name);
        if (lore != null) meta.lore(lore);
        it.setItemMeta(meta);
        return it;
    }

    public static ItemStack item(Material m, String nameMm, String... loreMm) {
        List<Component> lore = new ArrayList<>();
        for (String l : loreMm) lore.add(mm(l));
        return item(m, mm(nameMm), lore);
    }

    public static ItemStack filler() {
        return item(Material.GRAY_STAINED_GLASS_PANE, Component.text(" "), null);
    }
}
