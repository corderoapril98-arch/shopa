package com.example.shop;

import com.example.shop.ShopPlugin.Section;
import com.example.shop.ShopPlugin.ShopItem;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

import static com.example.shop.ShopPlugin.c;

public class ShopGui implements Listener {

    enum Type { MAIN, SECTION, PURCHASE }

    static class Holder implements InventoryHolder {
        Type type; Section section; ShopItem item; int page = 1, qty = 1; Inventory inv;
        Holder(Type t) { type = t; }
        @Override public Inventory getInventory() { return inv; }
    }

    private final ShopPlugin pl;
    private final Set<UUID> bulk = new HashSet<>(); // players with bulk mode ON

    public ShopGui(ShopPlugin pl) { this.pl = pl; }

    private ItemStack icon(Material m, String name, String... lore) {
        ItemStack s = new ItemStack(m);
        ItemMeta im = s.getItemMeta();
        im.setDisplayName(c(name));
        if (lore.length > 0) im.setLore(Arrays.stream(lore).map(ShopPlugin::c).toList());
        s.setItemMeta(im);
        return s;
    }

    // ---------------- MAIN ----------------
    public void openMain(Player p) {
        Holder h = new Holder(Type.MAIN);
        h.inv = Bukkit.createInventory(h, 27, c("Shop"));
        for (Section s : pl.sections.values()) {
            if (s.slot < 0 || s.slot > 26) continue;
            h.inv.setItem(s.slot, icon(s.icon, s.name, "&7" + s.items.size() + " items",
                    s.sale > 0 ? "&a&lSALE " + (int) s.sale + "% OFF" : "&8", "&eClick to open"));
        }
        p.openInventory(h.inv);
    }

    // ---------------- SECTION ----------------
    public void openSection(Player p, Section sec, int page) {
        Holder h = new Holder(Type.SECTION);
        h.section = sec; h.page = page;
        h.inv = Bukkit.createInventory(h, 36, c(sec.name));
        boolean more = false;
        for (ShopItem i : sec.items.values()) {
            if (i.page > page) more = true;
            if (i.page != page || i.slot < 0 || i.slot > 26) continue;
            ItemStack s = i.stack.clone();
            ItemMeta im = s.getItemMeta();
            List<String> lore = im.hasLore() ? new ArrayList<>(im.getLore()) : new ArrayList<>();
            lore.add(c(""));
            if (sec.sale > 0) lore.add(c("&7Price: &m" + pl.money(i.price) + "&r &a" + pl.money(pl.effective(sec, i))));
            else lore.add(c("&7Price: &a" + pl.money(i.price)));
            lore.add(c("&eClick to purchase"));
            im.setLore(lore); s.setItemMeta(im);
            h.inv.setItem(i.slot, s);
        }
        if (page > 1) h.inv.setItem(27, icon(Material.ARROW, "&ePrevious page"));
        h.inv.setItem(31, icon(Material.BARRIER, "&cBack"));
        if (more) h.inv.setItem(35, icon(Material.ARROW, "&eNext page"));
        p.openInventory(h.inv);
    }

    // ---------------- PURCHASE ----------------
    public void openPurchase(Player p, Section sec, ShopItem item, int page) {
        Holder h = new Holder(Type.PURCHASE);
        h.section = sec; h.item = item; h.page = page; h.qty = Math.min(item.amount, item.stack.getMaxStackSize());
        h.inv = Bukkit.createInventory(h, 27, c("Purchase"));
        for (int s : new int[]{10, 11, 12}) h.inv.setItem(s, null);
        int[] minus = {10, 11, 12}, plus = {14, 15, 16};
        int[] steps = {64, 10, 1};
        for (int k = 0; k < 3; k++) {
            h.inv.setItem(minus[k], icon(Material.RED_STAINED_GLASS_PANE, "&c-" + steps[k]));
            h.inv.setItem(plus[k], icon(Material.LIME_STAINED_GLASS_PANE, "&a+" + steps[2 - k]));
        }
        h.inv.setItem(18, icon(Material.RED_STAINED_GLASS_PANE, "&cCancel"));
        h.inv.setItem(22, icon(Material.LIME_DYE, "&a&lConfirm"));
        refresh(p, h);
        p.openInventory(h.inv);
    }

    private int bulkStacks() { return Math.max(1, pl.getConfig().getInt("bulk-slots", 9)); }

    private void refresh(Player p, Holder h) {
        int max = h.item.stack.getMaxStackSize();
        h.qty = Math.max(1, Math.min(max, h.qty));
        boolean on = bulk.contains(p.getUniqueId());
        double unit = pl.effective(h.section, h.item);

        ItemStack disp = h.item.stack.clone();
        disp.setAmount(h.qty);
        ItemMeta im = disp.getItemMeta();
        List<String> lore = im.hasLore() ? new ArrayList<>(im.getLore()) : new ArrayList<>();
        lore.add(c("")); lore.add(c("&7Amount: &f" + h.qty));
        lore.add(c("&7Price each: &a" + pl.money(unit)));
        lore.add(c("&7Total: &a" + pl.money(unit * h.qty * (on ? bulkStacks() : 1))));
        if (on) lore.add(c("&d&lBULK x" + bulkStacks() + " stacks"));
        im.setLore(lore); disp.setItemMeta(im);
        h.inv.setItem(13, disp);

        ItemStack bag = icon(Material.BUNDLE, on ? "&a&lBulk Buy &f(&aON&f)" : "&c&lBulk Buy",
                "&7Can hold a mixed", "&7stack of items", "",
                "&fConfirm will buy &a" + (on ? bulkStacks() : 1) + "x &fthe",
                "&famount shown, per stack.", "",
                on ? "&aActive - click to turn off" : "&eClick to enable bulk mode");
        ItemMeta bm = bag.getItemMeta();
        bm.setEnchantmentGlintOverride(on);
        bag.setItemMeta(bm);
        h.inv.setItem(4, bag);
    }

    private void buy(Player p, Holder h) {
        boolean on = bulk.contains(p.getUniqueId());
        double unit = pl.effective(h.section, h.item);
        int stacks = on ? bulkStacks() : 1;

        if (on) { // limited by free inventory slots
            int free = 0;
            for (ItemStack s : p.getInventory().getStorageContents()) if (s == null || s.getType().isAir()) free++;
            stacks = Math.min(stacks, free);
        }
        // limited by money
        double perStack = unit * h.qty;
        if (perStack > 0) stacks = (int) Math.min(stacks, Math.floor(pl.eco.getBalance(p) / perStack));
        if (stacks < 1) {
            p.sendMessage(c("&cYou can't afford that or your inventory is full."));
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 1, 1);
            return;
        }
        double total = perStack * stacks;
        if (!pl.eco.withdrawPlayer(p, total).transactionSuccess()) { p.sendMessage(c("&cPayment failed.")); return; }

        int leftover = 0;
        for (int i = 0; i < stacks; i++) {
            ItemStack give = h.item.stack.clone(); give.setAmount(h.qty);
            for (ItemStack rest : p.getInventory().addItem(give).values()) leftover += rest.getAmount();
        }
        if (leftover > 0) pl.eco.depositPlayer(p, leftover * unit); // refund what didn't fit
        p.sendMessage(c("&aBought &f" + (h.qty * stacks - leftover) + "x &a" + prettyName(h.item.stack) + " for &f" + pl.money(total - leftover * unit)));
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1, 1.2f);
    }

    private String prettyName(ItemStack s) {
        ItemMeta m = s.getItemMeta();
        if (m != null && m.hasDisplayName()) return m.getDisplayName();
        return s.getType().name().toLowerCase().replace('_', ' ');
    }

    // ---------------- EVENTS ----------------
    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getInventory()) return;
        if (!(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getRawSlot();

        switch (h.type) {
            case MAIN -> {
                for (Section s : pl.sections.values()) if (s.slot == slot) { openSection(p, s, 1); return; }
            }
            case SECTION -> {
                if (slot == 27 && h.page > 1) { openSection(p, h.section, h.page - 1); return; }
                if (slot == 31) { openMain(p); return; }
                if (slot == 35 && e.getCurrentItem() != null) { openSection(p, h.section, h.page + 1); return; }
                for (ShopItem i : h.section.items.values())
                    if (i.page == h.page && i.slot == slot) { openPurchase(p, h.section, i, h.page); return; }
            }
            case PURCHASE -> {
                switch (slot) {
                    case 4 -> { if (!bulk.remove(p.getUniqueId())) bulk.add(p.getUniqueId()); }
                    case 10 -> h.qty -= 64;
                    case 11 -> h.qty -= 10;
                    case 12 -> h.qty -= 1;
                    case 14 -> h.qty += 1;
                    case 15 -> h.qty += 10;
                    case 16 -> h.qty += 64;
                    case 18 -> { openSection(p, h.section, h.page); return; }
                    case 22 -> { buy(p, h); refresh(p, h); return; }
                    default -> { return; }
                }
                refresh(p, h);
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
            }
        }
    }
}
