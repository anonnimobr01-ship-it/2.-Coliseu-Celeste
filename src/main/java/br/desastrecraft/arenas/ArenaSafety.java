package br.desastrecraft.arenas;

import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.*;
import org.bukkit.util.Vector;

/** Local fall rescue and safe-zone/mob protection; never changes global gamerules. */
final class ArenaSafety implements Listener {
    private final Coliseu plugin;
    private final Map<UUID, Visit> visits = new HashMap<>();
    private long tick;
    private record Visit(Location destination, long expires) {}
    ArenaSafety(Coliseu plugin) {
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimer(plugin, this::check, 1L, 2L);
    }
    private boolean same(Location l) { return l != null && plugin.world.equals(l.getWorld()); }
    private Location hub() { return new Location(plugin.world,plugin.ox+.5,plugin.oy+1,plugin.oz+24.5); }
    private Location destination(Location l) {
        if (!same(l)) return null;
        double x=l.getX()-plugin.ox-.5, z=l.getZ()-plugin.oz-.5;
        if (Math.hypot(x,z)<=53) return hub();
        for (Coliseu.Arena a:plugin.arenas.values()) {
            double cx=a.x()-plugin.ox, cz=a.z()-plugin.oz, d=Math.hypot(cx,cz);
            double r=a.r()==31?78:63;
            if (Math.hypot(x-cx,z-cz)<=r) return a.warp().clone();
            double along=(x*cx+z*cz)/d, cross=Math.abs(-x*cz+z*cx)/d;
            if (along>=48 && along<=d && cross<=11) return a.warp().clone();
        }
        return null;
    }
    private boolean safe(Location l) {
        if (!same(l)) return false;
        for (Coliseu.Arena a:plugin.arenas.values()) {
            Location w=a.warp();
            if (Math.abs(l.getBlockX()-w.getBlockX())<=4 && Math.abs(l.getBlockZ()-w.getBlockZ())<=4
                    && l.getBlockY()>=plugin.oy+1 && l.getBlockY()<=plugin.oy+12) return true;
        }
        return false;
    }
    private boolean usable(Location l) {
        return same(l) && l.clone().subtract(0,1,0).getBlock().getType().isSolid()
            && l.getBlock().isEmpty() && l.clone().add(0,1,0).getBlock().isEmpty();
    }
    private void rescue(Player p, Location dest) {
        Coliseu.Match m=plugin.players.get(p.getUniqueId());
        if (m!=null) {
            plugin.finish(m,m.other(p.getUniqueId()),"queda da arena");
            p.setFallDistance(0);p.setVelocity(new Vector());return;
        }
        if (!usable(dest)) dest=hub();
        if (!usable(dest)) {plugin.getLogger().warning("Resgate sem destino livre para "+p.getName());return;}
        if (plugin.tp(p,dest)) {
            p.setVelocity(new Vector());p.setFallDistance(0);
            p.sendMessage("§a[Coliseu] Você caiu! Retornou à zona segura.");
            visits.remove(p.getUniqueId());
        }
    }
    private void check() {
        tick+=2;
        double threshold=plugin.oy+Math.min(-2,Math.max(-20,plugin.getConfig().getInt("fall-rescue-offset",-6)));
        for (Player p:plugin.world.getPlayers()) {
            UUID id=p.getUniqueId();Location l=p.getLocation();
            if (p.isDead() || p.getGameMode()==GameMode.SPECTATOR || p.isFlying()) {visits.remove(id);continue;}
            Location dest=destination(l);
            Visit previous=visits.get(id);
            // Only arm from the actual structure's horizontal footprint, at deck height or above.
            if (dest!=null && l.getY()>=plugin.oy && l.getY()<=plugin.oy+48) {
                previous=new Visit(dest,tick+300);visits.put(id,previous);
            } else if (previous!=null && (tick>previous.expires() || (p.isOnGround() && l.getY()>=threshold && dest==null))) {
                visits.remove(id);previous=null;
            }
            if (previous!=null && l.getY()<threshold) rescue(p,previous.destination().clone());
        }
        visits.entrySet().removeIf(e->e.getValue().expires()<tick);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void teleport(PlayerTeleportEvent e) {visits.remove(e.getPlayer().getUniqueId());}
    @EventHandler public void quit(PlayerQuitEvent e){visits.remove(e.getPlayer().getUniqueId());}
    @EventHandler public void death(org.bukkit.event.entity.PlayerDeathEvent e){visits.remove(e.getEntity().getUniqueId());}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void damage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (safe(p.getLocation())) {e.setCancelled(true);return;}
        Visit v=visits.get(p.getUniqueId());
        if (v!=null && same(p.getLocation()) && p.getLocation().getY()<plugin.oy &&
            (e.getCause()==EntityDamageEvent.DamageCause.FALL || e.getCause()==EntityDamageEvent.DamageCause.VOID)) {
            e.setCancelled(true);
            Bukkit.getScheduler().runTask(plugin,()->{if(p.isOnline()&&!p.isDead()&&same(p.getLocation())&&p.getLocation().getY()<plugin.oy)rescue(p,v.destination().clone());});
        }
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void spawn(CreatureSpawnEvent e) {
        Location l=e.getLocation();
        if (!same(l)) return;
        int x=l.getBlockX()-plugin.ox,y=l.getBlockY()-plugin.oy,z=l.getBlockZ()-plugin.oz;
        // Exactly the generated cc_complexo bounding region; no global mob-spawn changes.
        if (x>=-323&&x<=324&&z>=-352&&z<=284&&y>=-43&&y<=48) e.setCancelled(true);
    }
}
