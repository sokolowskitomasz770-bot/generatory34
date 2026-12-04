package pl.generatory;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class Listeners implements Listener {

    private final GeneratoryPlugin pl;

    public Listeners(GeneratoryPlugin pl) {
        this.pl = pl;
    }

    public enum Kind { LIST, EDIT, SETTINGS }

    /** Holder do rozpoznawania naszych GUI. */
    public static class Holder implements InventoryHolder {
        final Kind kind;
        final String genId;
        Inventory inv;

        Holder(Kind kind, String genId) {
            this.kind = kind;
            this.genId = genId;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    // ------------------------------------------------------------ łamanie generatora

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBreak(BlockBreakEvent e) {
        final Block b = e.getBlock();
        final String k = pl.key(b);
        final String id = pl.placed.get(k);
        if (id == null) return;

        Player p = e.getPlayer();
        // admin w trybie kreatywnym może normalnie usunąć generator
        if (p.getGameMode() == GameMode.CREATIVE && p.hasPermission("generatory.admin")) {
            pl.placed.remove(k);
            pl.saveData();
            e.setCancelled(false);
            Msg.send(p, "<yellow>Usunięto generator z tego miejsca.");
            return;
        }

        if (e.isCancelled() && !pl.getConfig().getBoolean("ignore-protection", true)) return;
        e.setCancelled(true);
        e.setDropItems(false);

        final Gen g = pl.types.get(id);
        if (g == null) {
            pl.placed.remove(k);
            b.setType(Material.AIR);
            return;
        }
        if (b.getType() != g.block) return; // w trakcie odnowy

        b.setBlockData(g.placeholder.createBlockData(), false);
        pl.give(p, g, b);

        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (!id.equals(pl.placed.get(k))) return;
            Gen cur = pl.types.get(id);
            if (cur != null) b.setBlockData(cur.block.createBlockData(), false);
        }, Math.max(1, g.respawn) * 20L);
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> pl.placed.containsKey(pl.key(b)));
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(b -> pl.placed.containsKey(pl.key(b)));
    }

    @EventHandler(ignoreCancelled = true)
    public void onPiston(BlockPistonExtendEvent e) {
        for (Block b : e.getBlocks()) if (pl.placed.containsKey(pl.key(b))) { e.setCancelled(true); return; }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPiston(BlockPistonRetractEvent e) {
        for (Block b : e.getBlocks()) if (pl.placed.containsKey(pl.key(b))) { e.setCancelled(true); return; }
    }

    // ------------------------------------------------------------ różdżka

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Action a = e.getAction();
        if (a != Action.LEFT_CLICK_BLOCK && a != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (!pl.isWand(p.getInventory().getItemInMainHand())) return;
        e.setCancelled(true);
        if (!p.hasPermission("generatory.admin")) return;

        Selection s = pl.sel(p);
        Location loc = e.getClickedBlock().getLocation();
        String pos = loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ();
        if (a == Action.LEFT_CLICK_BLOCK) {
            s.p1 = loc;
            Msg.send(p, "<green>Punkt 1: <yellow>" + pos + (s.complete() ? " <gray>(" + s.volume() + " bloków)" : ""));
        } else {
            s.p2 = loc;
            Msg.send(p, "<green>Punkt 2: <yellow>" + pos + (s.complete() ? " <gray>(" + s.volume() + " bloków)" : ""));
            if (s.complete() && pl.getConfig().getBoolean("auto-fill", true)) pl.doFill(p, s);
        }
    }

    // ------------------------------------------------------------ GUI: lista typów (admin)

    public void openList(Player p) {
        Holder h = new Holder(Kind.LIST, null);
        int size = Math.min(54, Math.max(9, ((pl.types.size() + 8) / 9) * 9));
        h.inv = Bukkit.createInventory(h, size, Msg.mm("<dark_gray>Generatory <gray>- wybierz typ"));
        fillList(h.inv, p);
        p.openInventory(h.inv);
    }

    private void fillList(Inventory inv, Player p) {
        inv.clear();
        String active = pl.sel(p).type;
        int i = 0;
        for (Gen g : pl.types.values()) {
            if (i >= inv.getSize()) break;
            Material icon = g.block.isItem() ? g.block : Material.STONE;
            List<Component> lore = new ArrayList<>();
            lore.add(Msg.mm("<gray>Blok: <white>" + g.block.name()));
            lore.add(Msg.mm("<gray>Drop: <white>" + g.amount + "x " + g.drop.name()));
            lore.add(Msg.mm("<gray>Odnowa: <white>" + g.respawn + "s"));
            lore.add(Msg.mm("<gray>Cena: <white>" + fmt(g.price) + "$ <gray>Sprzedaż: " + (g.sellable ? "<green>tak" : "<red>nie")));
            lore.add(Component.empty());
            lore.add(Msg.mm(g.id.equals(active) ? "<green>► WYBRANY do różdżki" : "<yellow>LPM <gray>- wybierz do różdżki"));
            lore.add(Msg.mm("<yellow>PPM <gray>- edytuj"));
            Component name = g.display().append(Msg.mm(" <dark_gray>(" + g.id + ")"));
            inv.setItem(i++, Msg.item(icon, name, lore));
        }
    }

    // ------------------------------------------------------------ GUI: edycja typu (admin)

    public void openEdit(Player p, Gen g) {
        Holder h = new Holder(Kind.EDIT, g.id);
        h.inv = Bukkit.createInventory(h, 27, Msg.mm("<dark_gray>Edycja: ").append(g.display()));
        fillEdit(h.inv, g);
        p.openInventory(h.inv);
    }

    private void fillEdit(Inventory inv, Gen g) {
        inv.clear();
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, Msg.filler());
        inv.setItem(10, Msg.item(icon(g.block), "<yellow>Blok generatora",
                "<gray>Aktualnie: <white>" + g.block.name(), "", "<gray>Weź blok na kursor i kliknij tutaj"));
        inv.setItem(11, Msg.item(icon(g.placeholder), "<yellow>Blok w czasie odnowy",
                "<gray>Aktualnie: <white>" + g.placeholder.name(), "", "<gray>Weź blok na kursor i kliknij tutaj"));
        inv.setItem(12, Msg.item(icon(g.drop), "<yellow>Drop",
                "<gray>Aktualnie: <white>" + g.drop.name(), "", "<gray>Weź przedmiot na kursor i kliknij tutaj"));
        inv.setItem(14, Msg.item(Material.CHEST, "<yellow>Ilość dropu",
                "<gray>Aktualnie: <white>" + g.amount, "", "<gray>LPM <white>+1  <gray>PPM <white>-1",
                "<gray>SHIFT <white>±10"));
        inv.setItem(15, Msg.item(Material.CLOCK, "<yellow>Czas odnowy",
                "<gray>Aktualnie: <white>" + g.respawn + "s", "", "<gray>LPM <white>+1s  <gray>PPM <white>-1s",
                "<gray>SHIFT <white>±10s"));
        inv.setItem(16, Msg.item(Material.GOLD_INGOT, "<yellow>Cena za sztukę",
                "<gray>Aktualnie: <white>" + fmt(g.price) + "$", "", "<gray>LPM <white>+0.5  <gray>PPM <white>-0.5",
                "<gray>SHIFT <white>±5"));
        inv.setItem(20, Msg.item(g.sellable ? Material.LIME_DYE : Material.GRAY_DYE,
                (g.sellable ? "<green>" : "<red>") + "Sprzedaż: " + (g.sellable ? "TAK" : "NIE"),
                "<gray>Czy ten drop można sprzedawać", "", "<gray>Kliknij, aby przełączyć"));
        inv.setItem(22, Msg.item(Material.ARROW, "<yellow>Wróć do listy"));
        inv.setItem(24, Msg.item(Material.TNT, "<red>Usuń typ",
                "<gray>Usuwa typ i wszystkie jego generatory", "", "<red>SHIFT + PPM <gray>aby potwierdzić"));
    }

    private Material icon(Material m) {
        return m.isItem() ? m : Material.STONE;
    }

    private String fmt(double d) {
        return String.format(Locale.US, "%.2f", d);
    }

    // ------------------------------------------------------------ GUI: ustawienia gracza

    public void openSettings(Player p) {
        Holder h = new Holder(Kind.SETTINGS, null);
        h.inv = Bukkit.createInventory(h, 27, Msg.mm("<dark_gray>Ustawienia generatorów"));
        fillSettings(h.inv, p);
        p.openInventory(h.inv);
    }

    private void fillSettings(Inventory inv, Player p) {
        PlayerSettings s = pl.settings(p);
        boolean vault = pl.hasEco();
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, Msg.filler());
        inv.setItem(10, toggle(Material.HOPPER, "Auto-zbieranie do EQ", s.autopickup,
                "<gray>Drop z generatora trafia od razu do ekwipunku."));
        inv.setItem(11, toggle(Material.EMERALD, "Auto-sprzedaż", s.autosell,
                vault ? "<gray>Drop jest od razu sprzedawany." : "<red>Brak Vault / ekonomii na serwerze."));
        inv.setItem(12, toggle(Material.CHEST, "Sprzedaj gdy EQ pełne", s.sellFull,
                vault ? "<gray>Nadmiar sprzedaje się, gdy nie mieści się w EQ." : "<red>Brak Vault / ekonomii na serwerze."));
        inv.setItem(13, toggle(Material.PAPER, "Komunikaty (actionbar)", s.messages,
                "<gray>Pokazuje zarobek i ostrzeżenia."));
        inv.setItem(14, toggle(Material.NOTE_BLOCK, "Dźwięki", s.sounds,
                "<gray>Dźwięk przy zbieraniu i sprzedaży."));
        inv.setItem(16, Msg.item(Material.EMERALD_BLOCK, "<green>Sprzedaj wszystko teraz",
                "<gray>Sprzedaje wszystkie dropy z generatorów", "<gray>z Twojego ekwipunku.", "", "<yellow>Kliknij, aby sprzedać"));
    }

    private ItemStack toggle(Material icon, String name, boolean on, String desc) {
        return Msg.item(icon, (on ? "<green>" : "<red>") + name,
                desc, "", "<gray>Stan: " + (on ? "<green>WŁĄCZONE" : "<red>WYŁĄCZONE"), "<yellow>Kliknij, aby przełączyć");
    }

    // ------------------------------------------------------------ obsługa kliknięć

    private int delta(ClickType ct) {
        switch (ct) {
            case LEFT: return 1;
            case RIGHT: return -1;
            case SHIFT_LEFT: return 10;
            case SHIFT_RIGHT: return -10;
            default: return 0;
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (e.getRawSlot() < 0 || e.getRawSlot() >= e.getInventory().getSize()) return;
        Player p = (Player) e.getWhoClicked();
        int slot = e.getRawSlot();
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.4f, 1f);

        switch (h.kind) {
            case LIST -> clickList(e, p, slot);
            case EDIT -> clickEdit(e, p, h, slot);
            case SETTINGS -> clickSettings(e, p, slot);
        }
    }

    private void clickList(InventoryClickEvent e, Player p, int slot) {
        if (!p.hasPermission("generatory.admin")) return;
        List<Gen> list = new ArrayList<>(pl.types.values());
        if (slot >= list.size()) return;
        Gen g = list.get(slot);
        if (e.getClick() == ClickType.RIGHT || e.getClick() == ClickType.SHIFT_RIGHT) {
            openEdit(p, g);
            return;
        }
        pl.sel(p).type = g.id;
        Msg.send(p, Msg.mm("<green>Wybrano typ: ").append(g.display()));
        fillList(e.getInventory(), p);
    }

    private void clickEdit(InventoryClickEvent e, Player p, Holder h, int slot) {
        if (!p.hasPermission("generatory.admin")) return;
        Gen g = pl.types.get(h.genId);
        if (g == null) { p.closeInventory(); return; }
        ClickType ct = e.getClick();
        int d = delta(ct);
        ItemStack cur = e.getCursor();
        boolean hasCursor = cur != null && !cur.getType().isAir();

        switch (slot) {
            case 10, 11 -> {
                if (!hasCursor) { Msg.send(p, "<gray>Weź blok na kursor i kliknij w ten slot."); return; }
                Material m = cur.getType();
                if (!m.isBlock()) { Msg.send(p, "<red>To nie jest blok."); return; }
                if (slot == 10) { g.block = m; pl.refreshType(g); } else g.placeholder = m;
            }
            case 12 -> {
                if (!hasCursor) { Msg.send(p, "<gray>Weź przedmiot na kursor i kliknij w ten slot."); return; }
                g.drop = cur.getType();
            }
            case 14 -> { if (d == 0) return; g.amount = Math.max(1, g.amount + d); }
            case 15 -> { if (d == 0) return; g.respawn = Math.max(1, g.respawn + d); }
            case 16 -> {
                if (d == 0) return;
                g.price = Math.max(0, Math.round((g.price + d * 0.5) * 100.0) / 100.0);
            }
            case 20 -> g.sellable = !g.sellable;
            case 22 -> { openList(p); return; }
            case 24 -> {
                if (ct != ClickType.SHIFT_RIGHT) { Msg.send(p, "<red>Przytrzymaj SHIFT i kliknij PPM, aby usunąć."); return; }
                int n = pl.removeType(g.id);
                Msg.send(p, "<green>Usunięto typ wraz z <yellow>" + n + " <green>generatorami.");
                openList(p);
                return;
            }
            default -> { return; }
        }
        pl.saveTypes();
        fillEdit(e.getInventory(), g);
    }

    private void clickSettings(InventoryClickEvent e, Player p, int slot) {
        PlayerSettings s = pl.settings(p);
        switch (slot) {
            case 10 -> s.autopickup = !s.autopickup;
            case 11 -> s.autosell = !s.autosell;
            case 12 -> s.sellFull = !s.sellFull;
            case 13 -> s.messages = !s.messages;
            case 14 -> s.sounds = !s.sounds;
            case 16 -> { pl.sellAll(p); return; }
            default -> { return; }
        }
        pl.saveSettings(p);
        fillSettings(e.getInventory(), p);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }
}
