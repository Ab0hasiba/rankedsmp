package com.teamranks.service;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;

/**
 * Optional Vault economy integration. Works gracefully when Vault is not installed.
 * Uses only the public Vault Economy service interface (never server internals/NMS).
 */
public final class EconomyService {

    private final Plugin plugin;
    private Object vaultEconomy;
    private Method getBalanceMethod;
    private Method withdrawMethod;
    private Method depositMethod;
    private Method transactionSuccessMethod;

    public EconomyService(Plugin plugin) {
        this.plugin = plugin;
        hookVault();
    }

    public boolean isAvailable() {
        return vaultEconomy != null;
    }

    public void hookVault() {
        this.vaultEconomy = null;
        if (Bukkit.getPluginManager().getPlugin("Vault") == null) {
            return;
        }
        try {
            Class<?> econClass = Class.forName("net.milkbowl.vault.economy.Economy");
            var rsp = Bukkit.getServicesManager().getRegistration(econClass);
            if (rsp == null || rsp.getProvider() == null) {
                return;
            }
            Object provider = rsp.getProvider();
            this.getBalanceMethod = econClass.getMethod("getBalance", OfflinePlayer.class);
            this.withdrawMethod = econClass.getMethod("withdrawPlayer", OfflinePlayer.class, double.class);
            this.depositMethod = econClass.getMethod("depositPlayer", OfflinePlayer.class, double.class);
            Class<?> respClass = Class.forName("net.milkbowl.vault.economy.EconomyResponse");
            this.transactionSuccessMethod = respClass.getMethod("transactionSuccess");
            this.vaultEconomy = provider;
            plugin.getLogger().info("Hooked into Vault economy.");
        } catch (Exception e) {
            plugin.getLogger().warning("Vault detected, but economy hook could not be initialized: " + e.getMessage());
        }
    }

    public double getBalance(OfflinePlayer player) {
        if (!isAvailable()) return 0.0;
        try {
            Object res = getBalanceMethod.invoke(vaultEconomy, player);
            return res instanceof Number n ? n.doubleValue() : 0.0;
        } catch (Exception e) {
            return 0.0;
        }
    }

    public boolean withdraw(OfflinePlayer player, double amount) {
        if (!isAvailable() || amount <= 0) return false;
        try {
            Object resp = withdrawMethod.invoke(vaultEconomy, player, amount);
            return Boolean.TRUE.equals(transactionSuccessMethod.invoke(resp));
        } catch (Exception e) {
            return false;
        }
    }

    public boolean deposit(OfflinePlayer player, double amount) {
        if (!isAvailable() || amount <= 0) return false;
        try {
            Object resp = depositMethod.invoke(vaultEconomy, player, amount);
            return Boolean.TRUE.equals(transactionSuccessMethod.invoke(resp));
        } catch (Exception e) {
            return false;
        }
    }
}
