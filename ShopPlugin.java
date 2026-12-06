package com.example.shop;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class ShopPlugin extends JavaPlugin implements TabExecutor {

    public static class ShopItem {
        public String id; public ItemStack stack; public double price; public int page, slot, amount;
        public ShopItem(String id, ItemStack stack, double price, int page, int slot, int amount) {
            this.id = id; this.stack = stack; this.price = price; this.page = page; this.slot = slot; this.amount = amount;
        }
    }

    public static class Section {
        public String id, name; public Material icon = Material.CHEST; public int slot; public double sale; // percent
        public Map<String, ShopItem> items = new LinkedHashMap<>();
        public Section(String id) { this.id = id; this.name = id; }
    }

    public Economy eco;
    public final Map<String, Section> sections = new LinkedHashMap<>();
    private File dataFile;
    private ShopGui gui;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        RegisteredServiceProvider<Economy> rsp = getServer().getServicesManager().getRegistration(Economy.class);
        if (rsp == null) {
            getLogger().severe("Vault + an economy plugin are required!");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        eco = rsp.getProvider();
        dataFile = new File(getDataFolder(), "shop.yml");
        load();
        gui = new ShopGui(this);
        getServer().getPluginManager().registerEvents(gui, this);
        getCommand("shop").setExecutor(this);
        getCommand("shopadmin").setExecutor(this);
        getCommand("shopadmin").setTabCompleter(this);
    }

    public static String c(String s) { return ChatColor.translateAlternateColorCodes('&', s); }
    public String money(double d) { return getConfig().getString("currency-symbol", "$") + String.format("%,.2f", d); }
    public double effective(Section s, ShopItem i) { return i.price * (1 - s.sale / 100.0); }

    // ---------- storage ----------
    public void load() {
        sections.clear();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(dataFile);
        ConfigurationSection root = y.getConfigurationSection("sections");
        if (root == null) return;
        for (String id : root.getKeys(false)) {
            ConfigurationSection cs = root.getConfigurationSection(id);
            Section sec = new Section(id);
            sec.name = cs.getString("name", id);
            Material m = Material.matchMaterial(cs.getString("icon", "CHEST"));
            sec.icon = m == null ? Material.CHEST : m;
            sec.slot = cs.getInt("slot");
            sec.sale = cs.getDouble("sale");
            ConfigurationSection its = cs.getConfigurationSection("items");
            if (its != null) for (String iid : its.getKeys(false)) {
                ConfigurationSection ic = its.getConfigurationSection(iid);
                ItemStack st = ic.getItemStack("item");
                if (st == null) continue;
                sec.items.put(iid, new ShopItem(iid, st, ic.getDouble("price"), ic.getInt("page", 1), ic.getInt("slot"), ic.getInt("amount", 1)));
            }
            sections.put(id, sec);
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Section s : sections.values()) {
            String p = "sections." + s.id + ".";
            y.set(p + "name", s.name); y.set(p + "icon", s.icon.name());
            y.set(p + "slot", s.slot); y.set(p + "sale", s.sale);
            for (ShopItem i : s.items.values()) {
                String ip = p + "items." + i.id + ".";
                y.set(ip + "item", i.stack); y.set(ip + "price", i.price);
                y.set(ip + "page", i.page); y.set(ip + "slot", i.slot); y.set(ip + "amount", i.amount);
            }
        }
        try { getDataFolder().mkdirs(); y.save(dataFile); } catch (IOException e) { e.printStackTrace(); }
    }

    // ---------- commands ----------
    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] a) {
        if (cmd.getName().equalsIgnoreCase("shop")) {
            if (!(sender instanceof Player p)) return true;
            if (a.length > 0 && sections.containsKey(a[0].toLowerCase())) gui.openSection(p, sections.get(a[0].toLowerCase()), 1);
            else gui.openMain(p);
            return true;
        }
        if (a.length == 0 || a[0].equalsIgnoreCase("help")) { help(sender); return true; }
        switch (a[0].toLowerCase()) {
            case "addhanditem" -> addHand(sender, a);
            case "createsection" -> createSection(sender, a);
            case "groups" -> {
                sender.sendMessage(c("&6Sections:"));
                sections.values().forEach(s -> sender.sendMessage(c("&e" + s.id + " &7(" + s.name + "&7) slot " + s.slot + " items: " + s.items.size() + (s.sale > 0 ? " &aSALE " + s.sale + "%" : ""))));
            }
            case "prices" -> {
                for (Section s : sections.values()) {
                    if (a.length > 1 && !s.id.equalsIgnoreCase(a[1])) continue;
                    sender.sendMessage(c("&6" + s.id + ":"));
                    s.items.values().forEach(i -> sender.sendMessage(c("&e " + i.id + " &7- " + money(effective(s, i)) + " (p" + i.page + " s" + i.slot + ")")));
                }
            }
            case "setprice" -> {
                if (a.length < 4) { sender.sendMessage(c("&c/shopadmin setprice <section> <id> <price>")); return true; }
                Section s = sections.get(a[1].toLowerCase());
                ShopItem i = s == null ? null : s.items.get(a[2].toLowerCase());
                if (i == null) { sender.sendMessage(c("&cUnknown section/item.")); return true; }
                try { i.price = Double.parseDouble(a[3]); } catch (NumberFormatException e) { sender.sendMessage(c("&cInvalid price.")); return true; }
                save(); sender.sendMessage(c("&aPrice set to " + money(i.price)));
            }
            case "sale" -> {
                if (a.length < 3) { sender.sendMessage(c("&c/shopadmin sale <section|all> <percent (0 = off)>")); return true; }
                double pct;
                try { pct = Math.max(0, Math.min(100, Double.parseDouble(a[2]))); } catch (NumberFormatException e) { sender.sendMessage(c("&cInvalid percent.")); return true; }
                for (Section s : sections.values()) if (a[1].equalsIgnoreCase("all") || s.id.equalsIgnoreCase(a[1])) s.sale = pct;
                save(); sender.sendMessage(c("&aSale set to " + pct + "%"));
            }
            case "import" -> doImport(sender, a);
            case "reload" -> { reloadConfig(); load(); sender.sendMessage(c("&aShop reloaded.")); }
            default -> help(sender);
        }
        return true;
    }

    private void help(CommandSender s) {
        s.sendMessage(c("&6&lShopAdmin"));
        for (String l : new String[]{
                "addhanditem <section> <id> <price> <page> <slot> [amount]",
                "createsection <id> <slot> [display name]  &7(held item = icon)",
                "groups", "prices [section]", "setprice <section> <id> <price>",
                "sale <section|all> <percent>", "import <section>  &7(reads plugins/ColvionShop/import.yml: MATERIAL: price)",
                "reload", "help"})
            s.sendMessage(c("&e/shopadmin &f" + l));
    }

    private void addHand(CommandSender sender, String[] a) {
        if (!(sender instanceof Player p)) return;
        if (a.length < 6) { p.sendMessage(c("&c/shopadmin addhanditem <section> <id> <price> <page> <slot> [amount]")); return; }
        Section s = sections.get(a[1].toLowerCase());
        if (s == null) { p.sendMessage(c("&cUnknown section. Use /shopadmin createsection")); return; }
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) { p.sendMessage(c("&cHold an item.")); return; }
        try {
            double price = Double.parseDouble(a[3]);
            int page = Integer.parseInt(a[4]), slot = Integer.parseInt(a[5]);
            int amt = a.length > 6 ? Integer.parseInt(a[6]) : 1;
            if (slot < 0 || slot > 26 || page < 1) { p.sendMessage(c("&cSlot must be 0-26, page >= 1.")); return; }
            ItemStack one = hand.clone(); one.setAmount(1);
            s.items.put(a[2].toLowerCase(), new ShopItem(a[2].toLowerCase(), one, price, page, slot, Math.max(1, amt)));
            save(); p.sendMessage(c("&aAdded &e" + a[2] + " &ato " + s.id + " for " + money(price)));
        } catch (NumberFormatException e) { p.sendMessage(c("&cInvalid number.")); }
    }

    private void createSection(CommandSender sender, String[] a) {
        if (!(sender instanceof Player p)) return;
        if (a.length < 3) { p.sendMessage(c("&c/shopadmin createsection <id> <slot> [display name]")); return; }
        Section s = new Section(a[1].toLowerCase());
        try { s.slot = Integer.parseInt(a[2]); } catch (NumberFormatException e) { p.sendMessage(c("&cInvalid slot.")); return; }
        s.name = a.length > 3 ? String.join(" ", Arrays.copyOfRange(a, 3, a.length)) : a[1];
        ItemStack hand = p.getInventory().getItemInMainHand();
        s.icon = hand.getType().isAir() ? Material.CHEST : hand.getType();
        sections.put(s.id, s); save();
        p.sendMessage(c("&aSection created: " + s.id));
    }

    private void doImport(CommandSender sender, String[] a) {
        if (a.length < 2) { sender.sendMessage(c("&c/shopadmin import <section>")); return; }
        Section s = sections.get(a[1].toLowerCase());
        if (s == null) { sender.sendMessage(c("&cUnknown section.")); return; }
        File f = new File(getDataFolder(), "import.yml");
        if (!f.exists()) { sender.sendMessage(c("&cimport.yml not found in plugin folder.")); return; }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        int n = 0, idx = s.items.size();
        for (String key : y.getKeys(false)) {
            Material m = Material.matchMaterial(key);
            if (m == null || !m.isItem()) continue;
            s.items.put(key.toLowerCase(), new ShopItem(key.toLowerCase(), new ItemStack(m), y.getDouble(key), 1 + idx / 27, idx % 27, 1));
            idx++; n++;
        }
        save(); sender.sendMessage(c("&aImported " + n + " items."));
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) out.addAll(List.of("addhanditem", "createsection", "groups", "help", "import", "prices", "reload", "sale", "setprice"));
        else if (a.length == 2 && !a[0].equalsIgnoreCase("createsection")) { out.addAll(sections.keySet()); if (a[0].equalsIgnoreCase("sale")) out.add("all"); }
        else if (a.length == 3 && a[0].equalsIgnoreCase("setprice") && sections.containsKey(a[1].toLowerCase())) out.addAll(sections.get(a[1].toLowerCase()).items.keySet());
        String last = a[a.length - 1].toLowerCase();
        out.removeIf(x -> !x.toLowerCase().startsWith(last));
        return out;
    }
}
