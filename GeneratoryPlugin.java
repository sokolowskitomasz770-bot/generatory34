package pl.generatory;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class GeneratoryPlugin extends JavaPlugin {

    /** Zapamiętana operacja do cofnięcia (/ag cofnij). */
    public record Undo(World world, List<int[]> pos, List<BlockData> old, List<String> oldGen) {}

    public final Map<String, Gen> types = new LinkedHashMap<>();
    public final Map<String, String> placed = new HashMap<>();   // "świat;x;y;z" -> id typu
    private final Map<UUID, PlayerSettings> settings = new HashMap<>();
    private final Map<UUID, Selection> selections = new HashMap<>();
    private final Map<UUID, Undo> undo = new HashMap<>();

    private Eco eco;
    private File typesFile, dataFile, playersFile;
    private YamlConfiguration playersCfg;
    private NamespacedKey wandKey;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        typesFile = new File(getDataFolder(), "generators.yml");
        dataFile = new File(getDataFolder(), "data.yml");
        playersFile = new File(getDataFolder(), "players.yml");
        if (!typesFile.exists()) saveResource("generators.yml", false);
        playersCfg = YamlConfiguration.loadConfiguration(playersFile);
        wandKey = new NamespacedKey(this, "wand");

        loadTypes();
        loadData();

        Listeners ui = new Listeners(this);
        getServer().getPluginManager().registerEvents(ui, this);
        Commands cmd = new Commands(this, ui);
        getCommand("ageneratory").setExecutor(cmd);
        getCommand("ageneratory").setTabCompleter(cmd);
        getCommand("ustawienia").setExecutor(cmd);
        getCommand("sprzedaj").setExecutor(cmd);

        Bukkit.getScheduler().runTask(this, this::restoreBlocks);
        getLogger().info("Wczytano " + types.size() + " typów i " + placed.size() + " generatorów.");
    }

    @Override
    public void onDisable() {
        restoreBlocks(); // nie zostawiaj bedrocka w trakcie odnowy
        saveData();
    }

    // ---------------------------------------------------------------- ekonomia

    public boolean hasEco() {
        if (eco == null) eco = Eco.setup();
        return eco != null;
    }

    // ---------------------------------------------------------------- typy

    public void loadTypes() {
        types.clear();
        YamlConfiguration c = YamlConfiguration.loadConfiguration(typesFile);
        ConfigurationSection sec = c.getConfigurationSection("generators");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(id);
            if (s == null) continue;
            Gen g = new Gen(id.toLowerCase());
            g.name = s.getString("name", id);
            g.block = mat(s.getString("block"), Material.STONE);
            g.placeholder = mat(s.getString("placeholder"), Material.BEDROCK);
            g.drop = mat(s.getString("drop"), Material.COBBLESTONE);
            g.amount = Math.max(1, s.getInt("amount", 1));
            g.respawn = Math.max(1, s.getInt("respawn", 5));
            g.price = s.getDouble("price", 1.0);
            g.sellable = s.getBoolean("sellable", true);
            types.put(g.id, g);
        }
    }

    public void saveTypes() {
        YamlConfiguration c = new YamlConfiguration();
        c.set("generators", null);
        for (Gen g : types.values()) {
            String p = "generators." + g.id + ".";
            c.set(p + "name", g.name);
            c.set(p + "block", g.block.name());
            c.set(p + "placeholder", g.placeholder.name());
            c.set(p + "drop", g.drop.name());
            c.set(p + "amount", g.amount);
            c.set(p + "respawn", g.respawn);
            c.set(p + "price", g.price);
            c.set(p + "sellable", g.sellable);
        }
        try {
            c.save(typesFile);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public static Material mat(String s, Material def) {
        if (s == null) return def;
        Material m = Material.matchMaterial(s);
        return m == null ? def : m;
    }

    // ---------------------------------------------------------------- dane

    private void loadData() {
        placed.clear();
        YamlConfiguration c = YamlConfiguration.loadConfiguration(dataFile);
        for (String line : c.getStringList("placed")) {
            String[] p = line.split(";");
            if (p.length == 5) placed.put(p[0] + ";" + p[1] + ";" + p[2] + ";" + p[3], p[4]);
        }
    }

    public void saveData() {
        YamlConfiguration c = new YamlConfiguration();
        List<String> list = new ArrayList<>(placed.size());
        for (Map.Entry<String, String> e : placed.entrySet()) list.add(e.getKey() + ";" + e.getValue());
        c.set("placed", list);
        try {
            c.save(dataFile);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public String key(Block b) {
        return b.getWorld().getName() + ";" + b.getX() + ";" + b.getY() + ";" + b.getZ();
    }

    private Block blockFromKey(String key) {
        String[] p = key.split(";");
        World w = Bukkit.getWorld(p[0]);
        if (w == null) return null;
        return w.getBlockAt(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
    }

    public void restoreBlocks() {
        for (Map.Entry<String, String> e : new ArrayList<>(placed.entrySet())) {
            Gen g = types.get(e.getValue());
            Block b = blockFromKey(e.getKey());
            if (g != null && b != null) b.setBlockData(g.block.createBlockData(), false);
        }
    }

    /** Po zmianie bloku typu – odśwież już postawione generatory. */
    public void refreshType(Gen g) {
        BlockData d = g.block.createBlockData();
        for (Map.Entry<String, String> e : placed.entrySet()) {
            if (!e.getValue().equals(g.id)) continue;
            Block b = blockFromKey(e.getKey());
            if (b != null) b.setBlockData(d, false);
        }
    }

    /** Usuwa typ razem z jego postawionymi generatorami. */
    public int removeType(String id) {
        int n = 0;
        Iterator<Map.Entry<String, String>> it = placed.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, String> e = it.next();
            if (!e.getValue().equals(id)) continue;
            Block b = blockFromKey(e.getKey());
            if (b != null) b.setType(Material.AIR, false);
            it.remove();
            n++;
        }
        types.remove(id);
        saveTypes();
        saveData();
        return n;
    }

    // ---------------------------------------------------------------- region

    /** @return liczba postawionych bloków, -1 gdy region za duży */
    public int fill(Player admin, Selection s, Gen g) {
        if (s.volume() > getConfig().getInt("max-blocks", 100000)) return -1;
        World w = s.p1.getWorld();
        int x1 = Math.min(s.p1.getBlockX(), s.p2.getBlockX()), x2 = Math.max(s.p1.getBlockX(), s.p2.getBlockX());
        int y1 = Math.min(s.p1.getBlockY(), s.p2.getBlockY()), y2 = Math.max(s.p1.getBlockY(), s.p2.getBlockY());
        int z1 = Math.min(s.p1.getBlockZ(), s.p2.getBlockZ()), z2 = Math.max(s.p1.getBlockZ(), s.p2.getBlockZ());
        boolean onlyAir = getConfig().getBoolean("fill-only-air", false);
        BlockData data = g.block.createBlockData();

        List<int[]> pos = new ArrayList<>();
        List<BlockData> old = new ArrayList<>();
        List<String> oldGen = new ArrayList<>();
        for (int x = x1; x <= x2; x++)
            for (int y = y1; y <= y2; y++)
                for (int z = z1; z <= z2; z++) {
                    Block b = w.getBlockAt(x, y, z);
                    if (onlyAir && !b.getType().isAir()) continue;
                    String k = key(b);
                    pos.add(new int[]{x, y, z});
                    old.add(b.getBlockData());
                    oldGen.add(placed.get(k));
                    b.setBlockData(data, false);
                    placed.put(k, g.id);
                }
        undo.put(admin.getUniqueId(), new Undo(w, pos, old, oldGen));
        saveData();
        return pos.size();
    }

    /** Usuwa generatory z zaznaczonego regionu. */
    public int clear(Player admin, Selection s) {
        World w = s.p1.getWorld();
        int x1 = Math.min(s.p1.getBlockX(), s.p2.getBlockX()), x2 = Math.max(s.p1.getBlockX(), s.p2.getBlockX());
        int y1 = Math.min(s.p1.getBlockY(), s.p2.getBlockY()), y2 = Math.max(s.p1.getBlockY(), s.p2.getBlockY());
        int z1 = Math.min(s.p1.getBlockZ(), s.p2.getBlockZ()), z2 = Math.max(s.p1.getBlockZ(), s.p2.getBlockZ());

        List<int[]> pos = new ArrayList<>();
        List<BlockData> old = new ArrayList<>();
        List<String> oldGen = new ArrayList<>();
        for (int x = x1; x <= x2; x++)
            for (int y = y1; y <= y2; y++)
                for (int z = z1; z <= z2; z++) {
                    Block b = w.getBlockAt(x, y, z);
                    String id = placed.remove(key(b));
                    if (id == null) continue;
                    pos.add(new int[]{x, y, z});
                    old.add(b.getBlockData());
                    oldGen.add(id);
                    b.setType(Material.AIR, false);
                }
        undo.put(admin.getUniqueId(), new Undo(w, pos, old, oldGen));
        saveData();
        return pos.size();
    }

    /** @return liczba przywróconych bloków, -1 gdy nie ma czego cofać */
    public int undo(Player admin) {
        Undo u = undo.remove(admin.getUniqueId());
        if (u == null) return -1;
        for (int i = 0; i < u.pos().size(); i++) {
            int[] p = u.pos().get(i);
            Block b = u.world().getBlockAt(p[0], p[1], p[2]);
            String og = u.oldGen().get(i);
            String k = key(b);
            if (og == null) {
                placed.remove(k);
                b.setBlockData(u.old().get(i), false);
            } else {
                placed.put(k, og);
                Gen g = types.get(og);
                b.setBlockData(g != null ? g.block.createBlockData() : u.old().get(i), false);
            }
        }
        saveData();
        return u.pos().size();
    }

    public void doFill(Player p, Selection s) {
        if (!s.complete()) {
            Msg.send(p, "<red>Zaznacz oba punkty w tym samym świecie (LPM = punkt 1, PPM = punkt 2).");
            return;
        }
        Gen g = s.type == null ? null : types.get(s.type);
        if (g == null) {
            Msg.send(p, "<red>Najpierw wybierz typ: <yellow>/ag <red>(kliknij typ w GUI) lub <yellow>/ag typ <id>");
            return;
        }
        int n = fill(p, s, g);
        if (n < 0) {
            Msg.send(p, "<red>Region jest za duży (limit: " + getConfig().getInt("max-blocks", 100000) + " bloków).");
        } else {
            Msg.send(p, Msg.mm("<green>Postawiono <yellow>" + n + " <green>generator(ów): ").append(g.display())
                    .append(Msg.mm(" <dark_gray>(/ag cofnij)")));
        }
    }

    // ---------------------------------------------------------------- gracze

    public Selection sel(Player p) {
        return selections.computeIfAbsent(p.getUniqueId(), k -> new Selection());
    }

    public PlayerSettings settings(Player p) {
        return settings.computeIfAbsent(p.getUniqueId(), id -> {
            PlayerSettings s = new PlayerSettings();
            ConfigurationSection c = playersCfg.getConfigurationSection(id.toString());
            if (c != null) {
                s.autopickup = c.getBoolean("autopickup", true);
                s.autosell = c.getBoolean("autosell", false);
                s.sellFull = c.getBoolean("sell-when-full", false);
                s.messages = c.getBoolean("messages", true);
                s.sounds = c.getBoolean("sounds", true);
            } else {
                s.autopickup = getConfig().getBoolean("defaults.autopickup", true);
                s.autosell = getConfig().getBoolean("defaults.autosell", false);
                s.sellFull = getConfig().getBoolean("defaults.sell-when-full", false);
                s.messages = getConfig().getBoolean("defaults.messages", true);
                s.sounds = getConfig().getBoolean("defaults.sounds", true);
            }
            return s;
        });
    }

    public void saveSettings(Player p) {
        PlayerSettings s = settings(p);
        String k = p.getUniqueId() + ".";
        playersCfg.set(k + "autopickup", s.autopickup);
        playersCfg.set(k + "autosell", s.autosell);
        playersCfg.set(k + "sell-when-full", s.sellFull);
        playersCfg.set(k + "messages", s.messages);
        playersCfg.set(k + "sounds", s.sounds);
        try {
            playersCfg.save(playersFile);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    // ---------------------------------------------------------------- drop / sprzedaż

    /** Wydaje drop z generatora wg ustawień gracza. */
    public void give(Player p, Gen g, Block b) {
        PlayerSettings s = settings(p);
        boolean canSell = g.sellable && hasEco();

        if (canSell && s.autosell) {
            sell(p, s, g, g.amount);
            return;
        }
        if (s.autopickup) {
            Map<Integer, ItemStack> left = p.getInventory().addItem(new ItemStack(g.drop, g.amount));
            if (!left.isEmpty()) {
                int rest = 0;
                for (ItemStack l : left.values()) rest += l.getAmount();
                if (canSell && s.sellFull) {
                    sell(p, s, g, rest);
                } else {
                    for (ItemStack l : left.values())
                        b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 1, 0.5), l);
                    if (s.messages) p.sendActionBar(Msg.mm("<red>Ekwipunek pełny!"));
                }
            }
            if (s.sounds) p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.3f, 1f);
        } else {
            b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 1, 0.5), new ItemStack(g.drop, g.amount));
        }
    }

    private void sell(Player p, PlayerSettings s, Gen g, int amount) {
        double money = amount * g.price;
        eco.deposit(p, money);
        if (s.messages) {
            p.sendActionBar(Msg.mm("<green>+" + String.format(Locale.US, "%.2f", money) + "$ <gray>(" + amount + "x ")
                    .append(g.display()).append(Msg.mm("<gray>)")));
        }
        if (s.sounds) p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.4f, 1.3f);
    }

    /** Sprzedaje z ekwipunku wszystkie dropy z generatorów (bez nazwanych/zaklętych przedmiotów). */
    public void sellAll(Player p) {
        if (!hasEco()) {
            Msg.send(p, "<red>Sprzedaż jest niedostępna (brak Vault / pluginu ekonomii).");
            return;
        }
        Map<Material, Double> prices = new HashMap<>();
        for (Gen g : types.values()) if (g.sellable) prices.merge(g.drop, g.price, Math::max);

        ItemStack[] c = p.getInventory().getStorageContents();
        double total = 0;
        int count = 0;
        for (int i = 0; i < c.length; i++) {
            ItemStack it = c[i];
            if (it == null || it.hasItemMeta()) continue;
            Double price = prices.get(it.getType());
            if (price == null) continue;
            total += price * it.getAmount();
            count += it.getAmount();
            c[i] = null;
        }
        if (count == 0) {
            Msg.send(p, "<red>Nie masz nic do sprzedania.");
            return;
        }
        p.getInventory().setStorageContents(c);
        eco.deposit(p, total);
        Msg.send(p, "<green>Sprzedano <yellow>" + count + " <green>przedmiotów za <yellow>"
                + String.format(Locale.US, "%.2f", total) + "$<green>.");
        if (settings(p).sounds) p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.2f);
    }

    // ---------------------------------------------------------------- różdżka

    public ItemStack wand() {
        ItemStack it = Msg.item(Material.BLAZE_ROD, "<gold><bold>Różdżka generatorów",
                "<gray>LPM <white>- punkt 1",
                "<gray>PPM <white>- punkt 2 <gray>(od razu stawia generatory)",
                "<gray>Typ wybierasz w <yellow>/ag");
        ItemMeta m = it.getItemMeta();
        m.getPersistentDataContainer().set(wandKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    public boolean isWand(ItemStack it) {
        if (it == null || it.getType() != Material.BLAZE_ROD || !it.hasItemMeta()) return false;
        return it.getItemMeta().getPersistentDataContainer().has(wandKey, PersistentDataType.BYTE);
    }
}
