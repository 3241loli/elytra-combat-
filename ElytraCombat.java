package me.elytracombat;

import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.text.Component;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class ElytraCombat extends JavaPlugin implements Listener {

    private static final int COMBAT_SECONDS = 20;

    // Player -> seconds of combat left
    private final Map<UUID, Integer> combat = new HashMap<>();

    // Marks an elytra that the previous version switched off
    private NamespacedKey disabledKey;
    private int ticks;

    @Override
    public void onEnable() {
        disabledKey = new NamespacedKey(this, "disabled");
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::tick, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(this, this::checkElytras, 1L, 1L);
    }

    @Override
    public void onDisable() {
        Bukkit.getOnlinePlayers().forEach(this::restoreAll);
    }

    private void checkElytras() {
        boolean fullSweep = ++ticks % 20 == 0;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (combat.containsKey(player.getUniqueId())) {
                disableWorn(player);
            } else if (fullSweep) {
                restoreAll(player);
            }
        }
    }

    // Takes the elytra off. Runs every tick in combat, so re-equipping does not work.
    private void disableWorn(Player player) {
        PlayerInventory inv = player.getInventory();
        ItemStack chest = inv.getChestplate();
        if (chest == null || chest.getType() != Material.ELYTRA) return;
        restore(chest); // repairs an elytra disabled by the previous version

        int slot = inv.firstEmpty();
        if (slot != -1) {
            inv.setItem(slot, chest);
            inv.setChestplate(null);
        } else {
            // Inventory full: swap places with the first item that is not an elytra
            for (int i = 0; i < 36; i++) {
                ItemStack other = inv.getItem(i);
                if (other.getType() == Material.ELYTRA) continue;
                inv.setItem(i, chest);
                inv.setChestplate(other);
                break;
            }
        }
        // Only possible if all 36 slots hold elytras
        if (inv.getChestplate() != null && inv.getChestplate().getType() == Material.ELYTRA) {
            player.getWorld().dropItem(player.getLocation(), inv.getChestplate());
            inv.setChestplate(null);
        }
        player.setGliding(false);
    }

    private boolean restore(ItemStack item) {
        if (item == null || item.getType() != Material.ELYTRA || !item.hasItemMeta()
                || !item.getItemMeta().getPersistentDataContainer().has(disabledKey)) return false;

        item.resetData(DataComponentTypes.GLIDER);
        item.editMeta(meta -> meta.getPersistentDataContainer().remove(disabledKey));
        return true;
    }

    private void restoreAll(Player player) {
        for (int i = 0; i < player.getInventory().getSize(); i++) {
            ItemStack item = player.getInventory().getItem(i);
            if (restore(item)) player.getInventory().setItem(i, item);
        }
        ItemStack cursor = player.getItemOnCursor();
        if (restore(cursor)) player.setItemOnCursor(cursor);
    }

    private void tick() {
        for (UUID id : Map.copyOf(combat).keySet()) {
            Player player = Bukkit.getPlayer(id);
            int left = combat.get(id) - 1;
            if (left <= 0) {
                combat.remove(id);
                if (player != null) {
                    player.sendActionBar(Component.text("You are no longer in combat", NamedTextColor.GREEN));
                }
            } else {
                combat.put(id, left);
                if (player != null) showTime(player, left);
            }
        }
    }

    private void showTime(Player player, int seconds) {
        player.sendActionBar(Component.text("In combat: " + seconds + "s (no elytra)", NamedTextColor.RED));
    }

    // Only direct hits and projectiles count. Fire Aspect burn ticks are a
    // different event cause (FIRE_TICK), so they never reset the timer.
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;

        DamageCause cause = event.getCause();
        if (cause != DamageCause.ENTITY_ATTACK
                && cause != DamageCause.ENTITY_SWEEP_ATTACK
                && cause != DamageCause.PROJECTILE) return;

        // getCausingEntity() is the shooter for arrows, tridents, etc.
        if (!(event.getDamageSource().getCausingEntity() instanceof Player attacker)) return;
        if (attacker.equals(victim)) return;
        if (victim.hasPermission("elytracombat.bypass")) return;

        combat.put(victim.getUniqueId(), COMBAT_SECONDS);
        victim.setGliding(false);
        disableWorn(victim);
        showTime(victim, COMBAT_SECONDS);
    }

    @EventHandler(ignoreCancelled = true)
    public void onGlide(EntityToggleGlideEvent event) {
        if (event.isGliding() && combat.containsKey(event.getEntity().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        combat.remove(event.getEntity().getUniqueId());
        event.getDrops().forEach(this::restore);
        restoreAll(event.getEntity()); // covers keepInventory
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        combat.remove(event.getPlayer().getUniqueId());
        restoreAll(event.getPlayer());
    }
}
