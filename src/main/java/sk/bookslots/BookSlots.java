package sk.bookslots;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.List;

public class BookSlots extends JavaPlugin implements Listener {

    private static final String STRENGTH = "strength";
    private static final String REGEN = "regen";

    // Menu ma 5 slotov (hopper): 0 vypln | 1 KNIHA | 2 vypln | 3 KNIHA | 4 vypln
    private static final int[] BOOK_SLOTS = {1, 3};
    private static final int MENU_SIZE = 5;

    private NamespacedKey typeKey;
    private NamespacedKey[] storeKeys;

    /** Znacka, podla ktorej poznáme nase menu. */
    static class BookMenu implements InventoryHolder {
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    @Override
    public void onEnable() {
        typeKey = new NamespacedKey(this, "book_type");
        storeKeys = new NamespacedKey[]{
                new NamespacedKey(this, "slot_1"),
                new NamespacedKey(this, "slot_2")
        };

        Bukkit.getPluginManager().registerEvents(this, this);

        // efekty sa obnovuju kazdu sekundu
        Bukkit.getScheduler().runTaskTimer(this, this::applyEffects, 20L, 20L);
    }

    // ---------- Knizky ----------

    private ItemStack createBook(String type) {
        ItemStack item = new ItemStack(Material.BOOK);
        ItemMeta meta = item.getItemMeta();

        if (type.equals(STRENGTH)) {
            meta.displayName(Component.text("Kniha sily II", NamedTextColor.RED)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.text("Daj do menu knizkovych slotov (Shift + F)", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("Efekt: Strength II", NamedTextColor.DARK_RED)
                            .decoration(TextDecoration.ITALIC, false)));
        } else {
            meta.displayName(Component.text("Kniha regeneracie II", NamedTextColor.LIGHT_PURPLE)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.text("Daj do menu knizkovych slotov (Shift + F)", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("Efekt: Regeneration II", NamedTextColor.DARK_PURPLE)
                            .decoration(TextDecoration.ITALIC, false)));
        }

        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(typeKey, PersistentDataType.STRING, type);

        // vlastna textura z resource packu (custom_model_data retazec); bez packu ostane normalna kniha
        CustomModelDataComponent cmd = meta.getCustomModelDataComponent();
        cmd.setStrings(List.of(type + "_book"));
        meta.setCustomModelDataComponent(cmd);

        item.setItemMeta(meta);
        return item;
    }

    private String bookType(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        String t = item.getItemMeta().getPersistentDataContainer().get(typeKey, PersistentDataType.STRING);
        if (STRENGTH.equals(t) || REGEN.equals(t)) return t;
        return null;
    }

    private boolean isBook(ItemStack item) {
        return bookType(item) != null;
    }

    private boolean isEmpty(ItemStack item) {
        return item == null || item.getType().isAir();
    }

    // ---------- Ulozisko (PDC hraca) ----------

    private ItemStack getStored(Player p, int idx) {
        byte[] data = p.getPersistentDataContainer().get(storeKeys[idx], PersistentDataType.BYTE_ARRAY);
        if (data == null) return null;
        try {
            return ItemStack.deserializeBytes(data);
        } catch (Exception ex) {
            return null;
        }
    }

    private void setStored(Player p, int idx, ItemStack item) {
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        if (isEmpty(item) || !isBook(item)) {
            pdc.remove(storeKeys[idx]);
        } else {
            ItemStack one = item.clone();
            one.setAmount(1);
            pdc.set(storeKeys[idx], PersistentDataType.BYTE_ARRAY, one.serializeAsBytes());
        }
    }

    /** Ulozi aktualny stav knizkovych slotov z menu do PDC hraca. */
    private void sync(Player p, Inventory menu) {
        for (int i = 0; i < BOOK_SLOTS.length; i++) {
            setStored(p, i, menu.getItem(BOOK_SLOTS[i]));
        }
    }

    // ---------- Menu ----------

    private ItemStack filler() {
        ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = pane.getItemMeta();
        meta.displayName(Component.text(" "));
        pane.setItemMeta(meta);
        return pane;
    }

    private boolean isBookSlot(int slot) {
        for (int s : BOOK_SLOTS) if (s == slot) return true;
        return false;
    }

    private void openMenu(Player p) {
        BookMenu holder = new BookMenu();
        Inventory inv = Bukkit.createInventory(holder, InventoryType.HOPPER,
                Component.text("Kuzelne knizky", NamedTextColor.DARK_PURPLE));
        holder.inv = inv;

        ItemStack pane = filler();
        for (int i = 0; i < MENU_SIZE; i++) {
            inv.setItem(i, pane);
        }
        for (int i = 0; i < BOOK_SLOTS.length; i++) {
            inv.setItem(BOOK_SLOTS[i], getStored(p, i)); // null = prazdny slot
        }
        p.openInventory(inv);
    }

    // ---------- Efekty ----------

    private void applyEffects() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            for (int i = 0; i < BOOK_SLOTS.length; i++) {
                String type = bookType(getStored(p, i));
                if (type == null) continue;
                if (type.equals(STRENGTH)) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 60, 1, true, false, true));
                } else if (type.equals(REGEN)) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 60, 1, true, false, true));
                }
            }
        }
    }

    // ---------- Eventy ----------

    /** Shift + F otvori menu, samotne F prehadzuje do druhej ruky ako zvycajne. */
    @EventHandler
    public void onSwapHand(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        if (p.isSneaking()) {
            e.setCancelled(true);
            openMenu(p);
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder() instanceof BookMenu)) return;

        // dvojklik (zbieranie na kurzor) by mohol vytiahnut vypln
        if (e.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            e.setCancelled(true);
            return;
        }

        Inventory clicked = e.getClickedInventory();
        if (clicked == null) return; // klik mimo okna

        // --- klik v inventari hraca (dolna cast) ---
        if (clicked != top) {
            if (e.getAction() == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
                e.setCancelled(true); // shift-klik riesime sami
                ItemStack cur = e.getCurrentItem();
                if (isBook(cur)) {
                    for (int slot : BOOK_SLOTS) {
                        if (isEmpty(top.getItem(slot))) {
                            ItemStack one = cur.clone();
                            one.setAmount(1);
                            top.setItem(slot, one);

                            ItemStack rest = cur.clone();
                            rest.setAmount(cur.getAmount() - 1);
                            e.setCurrentItem(rest.getAmount() <= 0 ? null : rest);
                            break;
                        }
                    }
                    Bukkit.getScheduler().runTask(this, () -> sync(p, top));
                }
            }
            return;
        }

        // --- klik v menu (horna cast) ---
        int raw = e.getRawSlot();

        // vypln sa nesmie hybat
        if (!isBookSlot(raw)) {
            e.setCancelled(true);
            return;
        }

        ItemStack incoming = null;
        boolean placing = false;

        switch (e.getAction()) {
            case PLACE_ALL, PLACE_ONE, PLACE_SOME -> {
                incoming = e.getCursor();
                placing = true;
                // nepovolime stackovanie do obsadeneho slotu
                if (!isEmpty(e.getCurrentItem())) {
                    e.setCancelled(true);
                    return;
                }
            }
            case SWAP_WITH_CURSOR -> {
                incoming = e.getCursor();
                placing = true;
            }
            case HOTBAR_SWAP -> {
                placing = true;
                if (e.getClick() == ClickType.SWAP_OFFHAND) {
                    incoming = p.getInventory().getItemInOffHand();
                } else {
                    incoming = p.getInventory().getItem(e.getHotbarButton());
                }
            }
            case PICKUP_ALL, PICKUP_HALF, PICKUP_ONE, PICKUP_SOME,
                 MOVE_TO_OTHER_INVENTORY, DROP_ALL_SLOT, DROP_ONE_SLOT, NOTHING -> {
                // vyberanie je v poriadku
            }
            default -> {
                e.setCancelled(true);
                return;
            }
        }

        if (placing && !isEmpty(incoming)) {
            if (!isBook(incoming) || incoming.getAmount() > 1) {
                e.setCancelled(true);
                p.sendActionBar(Component.text("Sem patria iba kuzelne knizky (po jednej)!", NamedTextColor.RED));
                return;
            }
        }

        // po kazdom povolenom kliknuti ulozime stav
        Bukkit.getScheduler().runTask(this, () -> sync(p, top));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof BookMenu)) return;
        for (int s : e.getRawSlots()) {
            if (s >= 0 && s < MENU_SIZE) {
                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player p)) return;
        if (e.getInventory().getHolder() instanceof BookMenu) {
            sync(p, e.getInventory());
        }
    }

    // ---------- Prikazy ----------

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (cmd.getName().equalsIgnoreCase("knihy")) {
            if (sender instanceof Player p) {
                openMenu(p);
            } else {
                sender.sendMessage(Component.text("Tento prikaz je len pre hracov.", NamedTextColor.RED));
            }
            return true;
        }

        if (args.length < 1) {
            sender.sendMessage(Component.text("Pouzitie: /kniha <strength|regen> [hrac]", NamedTextColor.YELLOW));
            return true;
        }

        String type = args[0].equalsIgnoreCase("strength") ? STRENGTH
                : args[0].equalsIgnoreCase("regen") ? REGEN : null;
        if (type == null) {
            sender.sendMessage(Component.text("Typy: strength, regen", NamedTextColor.RED));
            return true;
        }

        Player target;
        if (args.length >= 2) {
            target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(Component.text("Hrac nie je online.", NamedTextColor.RED));
                return true;
            }
        } else if (sender instanceof Player self) {
            target = self;
        } else {
            sender.sendMessage(Component.text("Zadaj meno hraca.", NamedTextColor.RED));
            return true;
        }

        target.getInventory().addItem(createBook(type)).values()
                .forEach(left -> target.getWorld().dropItemNaturally(target.getLocation(), left));
        sender.sendMessage(Component.text("Kniha pridana pre " + target.getName() + ".", NamedTextColor.GREEN));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (!cmd.getName().equalsIgnoreCase("kniha")) return out;
        if (args.length == 1) {
            out.add("strength");
            out.add("regen");
        } else if (args.length == 2) {
            Bukkit.getOnlinePlayers().forEach(pl -> out.add(pl.getName()));
        }
        return out;
    }
}
