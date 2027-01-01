package me.elytracombat;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class ElytraCombat extends JavaPlugin implements Listener {

    private static final int COMBAT_SECONDS = 20;

    // Player -> seconds of combat left
    private final Map<UUID, Integer> combat = new HashMap<>();

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::tick, 20L, 20L);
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
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        combat.remove(event.getPlayer().getUniqueId());
    }
}
