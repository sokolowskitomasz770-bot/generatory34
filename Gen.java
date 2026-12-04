package pl.generatory;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;

/** Typ generatora. */
public class Gen {
    public final String id;
    public String name;
    public Material block = Material.STONE;         // blok generatora
    public Material placeholder = Material.BEDROCK; // blok w czasie odnowy
    public Material drop = Material.COBBLESTONE;    // co wypada
    public int amount = 1;                          // ile sztuk
    public int respawn = 5;                         // sekundy do odnowienia
    public double price = 1.0;                      // cena za sztukę
    public boolean sellable = true;                 // czy można sprzedawać

    public Gen(String id) {
        this.id = id;
        this.name = id;
    }

    public Component display() {
        return Msg.legacy(name);
    }
}
