package pl.generatory;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class Commands implements CommandExecutor, TabCompleter {

    private static final List<String> SUB = Arrays.asList("wand", "typ", "postaw", "usunregion", "cofnij",
            "utworz", "usun", "edytuj", "lista", "reload", "pomoc");
    private static final List<String> OPTS = Arrays.asList("nazwa", "blok", "zastepczy", "drop", "ilosc",
            "czas", "cena", "sprzedaz");

    private final GeneratoryPlugin pl;
    private final Listeners ui;

    public Commands(GeneratoryPlugin pl, Listeners ui) {
        this.pl = pl;
        this.ui = ui;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] a) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Tylko dla graczy.");
            return true;
        }

        String name = cmd.getName().toLowerCase(Locale.ROOT);
        if (name.equals("ustawienia")) { ui.openSettings(p); return true; }
        if (name.equals("sprzedaj")) { pl.sellAll(p); return true; }

        if (!p.hasPermission("generatory.admin")) {
            Msg.send(p, "<red>Brak uprawnień.");
            return true;
        }
        if (a.length == 0) { ui.openList(p); return true; }

        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "wand" -> {
                p.getInventory().addItem(pl.wand());
                Msg.send(p, "<green>Otrzymano różdżkę. <yellow>LPM <green>= punkt 1, <yellow>PPM <green>= punkt 2 (od razu stawia generatory).");
            }
            case "typ" -> {
                Gen g = a.length < 2 ? null : pl.types.get(a[1].toLowerCase(Locale.ROOT));
                if (g == null) { Msg.send(p, "<red>Użycie: /ag typ <id>"); return true; }
                pl.sel(p).type = g.id;
                Msg.send(p, Msg.mm("<green>Wybrano typ: ").append(g.display()));
            }
            case "postaw" -> pl.doFill(p, pl.sel(p));
            case "usunregion" -> {
                Selection s = pl.sel(p);
                if (!s.complete()) { Msg.send(p, "<red>Najpierw zaznacz region różdżką."); return true; }
                Msg.send(p, "<green>Usunięto generatorów: <yellow>" + pl.clear(p, s) + " <dark_gray>(/ag cofnij)");
            }
            case "cofnij" -> {
                int n = pl.undo(p);
                if (n < 0) Msg.send(p, "<red>Nie ma czego cofać.");
                else Msg.send(p, "<green>Cofnięto <yellow>" + n + " <green>bloków.");
            }
            case "utworz" -> create(p, a);
            case "usun" -> {
                Gen g = a.length < 2 ? null : pl.types.get(a[1].toLowerCase(Locale.ROOT));
                if (g == null) { Msg.send(p, "<red>Użycie: /ag usun <id>"); return true; }
                int n = pl.removeType(g.id);
                Msg.send(p, "<green>Usunięto typ wraz z <yellow>" + n + " <green>generatorami.");
            }
            case "edytuj" -> edit(p, a);
            case "lista" -> {
                if (pl.types.isEmpty()) Msg.send(p, "<gray>Brak typów.");
                for (Gen g : pl.types.values()) {
                    Component line = Msg.mm("<yellow>" + g.id + " <gray>- ").append(g.display())
                            .append(Msg.mm(" <gray>| " + g.block + " -> " + g.amount + "x " + g.drop + " | "
                                    + g.respawn + "s | " + g.price + "$ | sprzedaż: " + g.sellable));
                    p.sendMessage(line);
                }
            }
            case "reload" -> {
                pl.reloadConfig();
                pl.loadTypes();
                pl.restoreBlocks();
                Msg.send(p, "<green>Przeładowano konfigurację.");
            }
            default -> help(p);
        }
        return true;
    }

    private void help(Player p) {
        Msg.send(p, "<yellow>Komendy admina:");
        p.sendMessage(Msg.mm("<gray>/ag <dark_gray>- GUI (LPM wybierz, PPM edytuj)"));
        p.sendMessage(Msg.mm("<gray>/ag wand <dark_gray>- różdżka"));
        p.sendMessage(Msg.mm("<gray>/ag typ <id> <dark_gray>- wybierz typ do różdżki"));
        p.sendMessage(Msg.mm("<gray>/ag postaw | usunregion | cofnij"));
        p.sendMessage(Msg.mm("<gray>/ag utworz <id> <blok> <drop>"));
        p.sendMessage(Msg.mm("<gray>/ag edytuj <id> <opcja> <wartość> <dark_gray>(nazwa, blok, zastepczy, drop, ilosc, czas, cena, sprzedaz)"));
        p.sendMessage(Msg.mm("<gray>/ag usun <id> | lista | reload"));
    }

    private void create(Player p, String[] a) {
        if (a.length < 4) { Msg.send(p, "<red>Użycie: /ag utworz <id> <blok> <drop>"); return; }
        String id = a[1].toLowerCase(Locale.ROOT);
        if (!id.matches("[a-z0-9_]+")) { Msg.send(p, "<red>ID: tylko małe litery, cyfry i _"); return; }
        if (pl.types.containsKey(id)) { Msg.send(p, "<red>Taki typ już istnieje."); return; }
        Material block = Material.matchMaterial(a[2]);
        Material drop = Material.matchMaterial(a[3]);
        if (block == null || !block.isBlock() || drop == null || !drop.isItem()) {
            Msg.send(p, "<red>Nieprawidłowy blok lub drop (np. COAL_ORE COAL).");
            return;
        }
        Gen g = new Gen(id);
        g.block = block;
        g.drop = drop;
        pl.types.put(id, g);
        pl.saveTypes();
        Msg.send(p, "<green>Utworzono typ <yellow>" + id + "<green>. Dopracuj go w GUI: <yellow>/ag <green>(PPM na typie).");
    }

    private void edit(Player p, String[] a) {
        if (a.length < 4) {
            Msg.send(p, "<red>Użycie: /ag edytuj <id> <opcja> <wartość>");
            Msg.send(p, "<gray>Opcje: " + String.join(", ", OPTS));
            return;
        }
        Gen g = pl.types.get(a[1].toLowerCase(Locale.ROOT));
        if (g == null) { Msg.send(p, "<red>Nie ma takiego typu."); return; }
        String opt = a[2].toLowerCase(Locale.ROOT);
        String val = a[3];
        try {
            switch (opt) {
                case "nazwa" -> g.name = String.join(" ", Arrays.copyOfRange(a, 3, a.length));
                case "blok" -> {
                    Material m = Material.matchMaterial(val);
                    if (m == null || !m.isBlock()) { Msg.send(p, "<red>To nie jest blok."); return; }
                    g.block = m;
                    pl.refreshType(g);
                }
                case "zastepczy" -> {
                    Material m = Material.matchMaterial(val);
                    if (m == null || !m.isBlock()) { Msg.send(p, "<red>To nie jest blok."); return; }
                    g.placeholder = m;
                }
                case "drop" -> {
                    Material m = Material.matchMaterial(val);
                    if (m == null || !m.isItem()) { Msg.send(p, "<red>To nie jest przedmiot."); return; }
                    g.drop = m;
                }
                case "ilosc" -> g.amount = Math.max(1, Integer.parseInt(val));
                case "czas" -> g.respawn = Math.max(1, Integer.parseInt(val));
                case "cena" -> g.price = Math.max(0, Double.parseDouble(val.replace(',', '.')));
                case "sprzedaz" -> g.sellable = val.equalsIgnoreCase("true") || val.equalsIgnoreCase("tak");
                default -> {
                    Msg.send(p, "<red>Nieznana opcja. Dostępne: " + String.join(", ", OPTS));
                    return;
                }
            }
        } catch (NumberFormatException ex) {
            Msg.send(p, "<red>Podaj poprawną liczbę.");
            return;
        }
        pl.saveTypes();
        Msg.send(p, "<green>Zapisano: <yellow>" + g.id + " <gray>-> <white>" + opt + " = " + Msg.esc(String.join(" ", Arrays.copyOfRange(a, 3, a.length))));
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        List<String> out = new ArrayList<>();
        if (!cmd.getName().equalsIgnoreCase("ageneratory")) return out;
        String last = a[a.length - 1].toLowerCase(Locale.ROOT);
        if (a.length == 1) {
            for (String x : SUB) if (x.startsWith(last)) out.add(x);
        } else if (a.length == 2 && Arrays.asList("typ", "usun", "edytuj").contains(a[0].toLowerCase(Locale.ROOT))) {
            for (String id : pl.types.keySet()) if (id.startsWith(last)) out.add(id);
        } else if (a.length == 3 && a[0].equalsIgnoreCase("edytuj")) {
            for (String x : OPTS) if (x.startsWith(last)) out.add(x);
        } else if (a.length == 4 && a[0].equalsIgnoreCase("edytuj") && a[2].equalsIgnoreCase("sprzedaz")) {
            out.addAll(Arrays.asList("true", "false"));
        }
        return out;
    }
}
