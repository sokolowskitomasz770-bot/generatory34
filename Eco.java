package pl.generatory;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.lang.reflect.Method;

/** Ekonomia przez Vault – bez zależności kompilacji (refleksja). */
public final class Eco {
    private final Object provider;
    private final Method deposit;

    private Eco(Object provider, Method deposit) {
        this.provider = provider;
        this.deposit = deposit;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Eco setup() {
        Plugin vault = Bukkit.getPluginManager().getPlugin("Vault");
        if (vault == null || !vault.isEnabled()) return null;
        try {
            Class<?> c = Class.forName("net.milkbowl.vault.economy.Economy", true, vault.getClass().getClassLoader());
            RegisteredServiceProvider rsp = Bukkit.getServicesManager().getRegistration((Class) c);
            if (rsp == null) return null;
            Method m = c.getMethod("depositPlayer", OfflinePlayer.class, double.class);
            return new Eco(rsp.getProvider(), m);
        } catch (Exception e) {
            return null;
        }
    }

    public void deposit(OfflinePlayer p, double amount) {
        try {
            deposit.invoke(provider, p, amount);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
