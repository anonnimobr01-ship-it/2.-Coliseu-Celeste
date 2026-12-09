package br.desastrecraft.arenas;

import java.util.*;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.scheduler.BukkitTask;

public final class Coliseu extends JavaPlugin implements Listener {
    record Arena(String key,String name,Material icon,int x,int z,int r,Location warp,Location a,Location b,Location observe) {
        boolean contains(Location l) { return l!=null && l.getWorld().equals(warp.getWorld()) && l.getBlockX()>=x-r && l.getBlockX()<=x+r && l.getBlockZ()>=z-r && l.getBlockZ()<=z+r && l.getBlockY()>=warp.getBlockY() && l.getBlockY()<=warp.getBlockY()+15; }
    }
    record Request(UUID from,UUID to,Arena arena,long expiry) {}
    static final class Match {
        final UUID a,b; final Arena arena; boolean frozen=true; BukkitTask timer,timeout;
        Match(UUID a,UUID b,Arena arena){this.a=a;this.b=b;this.arena=arena;}
        boolean has(UUID u){return a.equals(u)||b.equals(u);}
        UUID other(UUID u){return a.equals(u)?b:a;}
    }
    static final class Menu implements InventoryHolder {
        final UUID target; Inventory inv; Menu(UUID t){target=t;} public Inventory getInventory(){return inv;}
    }
    final Map<String,Arena> arenas=new LinkedHashMap<>();
    final Map<UUID,Request> incoming=new HashMap<>();
    final Map<UUID,Match> players=new HashMap<>();
    final Map<String,Match> reserved=new HashMap<>();
    final Set<UUID> internal=new HashSet<>();
    final Map<UUID,Request> loadingDuels=new HashMap<>();
    final Map<UUID,Location> pendingReturn=new HashMap<>();
    int ox,oy,oz; World world; DuelKits kits;
    @Override public void onEnable(){
        saveDefaultConfig(); world=Bukkit.getWorld(getConfig().getString("world","world"));
        if(world==null){getLogger().severe("Mundo nao encontrado; ajuste config.yml");getServer().getPluginManager().disablePlugin(this);return;}
        ox=getConfig().getInt("origin.x");oy=getConfig().getInt("origin.y");oz=getConfig().getInt("origin.z");
        var section=getConfig().getConfigurationSection("arenas");
        if(section==null){getServer().getPluginManager().disablePlugin(this);return;}
        for(String k:section.getKeys(false)){
            String p="arenas."+k+".";List<Integer> c=getConfig().getIntegerList(p+"center");
            Material icon=Material.matchMaterial(getConfig().getString(p+"icon","STONE"));
            arenas.put(k,new Arena(k,getConfig().getString(p+"name",k),icon==null?Material.STONE:icon,ox+c.get(0),oz+c.get(1),getConfig().getInt(p+"radius"),loc(p+"warp"),loc(p+"a"),loc(p+"b"),loc(p+"observe")));
        }
        kits=new DuelKits(this); getServer().getPluginManager().registerEvents(kits,this);
        getServer().getPluginManager().registerEvents(this,this);
        getServer().getPluginManager().registerEvents(new ArenaBlocks(this),this);
        getServer().getPluginManager().registerEvents(new ArenaSafety(this),this);
        Bukkit.getScheduler().runTaskTimer(this,()->incoming.values().removeIf(r->r.expiry()<System.currentTimeMillis()),20,20);
    }
    Location loc(String path){List<Integer> p=getConfig().getIntegerList(path);return new Location(world,ox+p.get(0)+.5,oy+p.get(1),oz+p.get(2)+.5);}
    Player online(UUID u){return Bukkit.getPlayer(u);}
    void tell(UUID u,String s){Player p=online(u);if(p!=null)p.sendMessage("§6[Coliseu] §f"+s);}
    boolean tp(Player p,Location l){internal.add(p.getUniqueId());try{return p.teleport(l);}finally{internal.remove(p.getUniqueId());}}
    boolean busy(UUID u){return loadingDuels.containsKey(u)||kits.locked(u)||kits.waiting(u)||players.containsKey(u)||incoming.containsKey(u)||incoming.values().stream().anyMatch(r->r.from().equals(u));}
    Arena field(Location l){for(Arena a:arenas.values())if(a.contains(l))return a;return null;}
    int count(Arena a){return (int)world.getPlayers().stream().filter(p->Math.hypot(p.getLocation().getX()-a.x(),p.getLocation().getZ()-a.z()) < (a.r()==31?100:85) && Math.abs(p.getLocation().getY()-oy)<50).count();}
    void menu(Player p,UUID target){Menu m=new Menu(target);m.inv=Bukkit.createInventory(m,27,target==null?"Coliseu • Arenas":"Escolher arena do duelo");int slot=11;for(Arena a:arenas.values()){
        ItemStack it=new ItemStack(a.icon());ItemMeta meta=it.getItemMeta();meta.setDisplayName("§6"+a.name());meta.setLore(List.of("§7Tema: "+a.name(),"§7Jogadores na área: "+count(a),reserved.containsKey(a.key())?"§cReservada":"§aDisponível","§7PvP somente no campo", "§eClique para "+(target==null?"visitar":"desafiar")));it.setItemMeta(meta);m.inv.setItem(slot++,it);
    }p.openInventory(m.inv);}
    @Override public boolean onCommand(CommandSender s,Command cmd,String label,String[] args){
        String c=cmd.getName();
        if(c.equals("arena")&&args.length==3&&args[0].equalsIgnoreCase("enviar")&&s.hasPermission("coliseu.npc")){
            Player p=Bukkit.getPlayerExact(args[1]);Arena a=arenas.get(args[2]);if(p!=null&&a!=null&&!players.containsKey(p.getUniqueId())&&!kits.locked(p.getUniqueId()))tp(p,a.warp());else s.sendMessage("Jogador/arena indisponível.");return true;
        }
        if(!(s instanceof Player p)){s.sendMessage("Use como jogador.");return true;}UUID u=p.getUniqueId();
        switch(c){
            case "arena": if(players.containsKey(u)||kits.locked(u)){tell(u,"Saia do duelo antes.");return true;}if(args.length==0)menu(p,null);else {Arena a=arenas.get(args[0]);if(a!=null)tp(p,a.warp());else tell(u,"Arena desconhecida.");}break;
            case "duel":
                if(args.length!=1){tell(u,"/duel <nick> ou /duel sair");break;}
                if(args[0].equalsIgnoreCase("sair")){Match m=players.get(u);if(m!=null)finish(m,m.other(u),"desistência");else cancel(u);break;}
                Player q=Bukkit.getPlayerExact(args[0]);if(q==null||q.equals(p)||busy(u)||busy(q.getUniqueId())){tell(u,"Jogador indisponível ou desafio pendente.");break;}menu(p,q.getUniqueId());break;
            case "duelaccept": accept(u);break;
            case "dueldeny": {Request r=incoming.remove(u);if(r!=null){tell(r.from(),"Desafio recusado.");tell(u,"Desafio recusado.");}else tell(u,"Sem desafios.");break;}
            case "duelcancel": cancel(u);break;
            default: return false;
        }return true;
    }
    @EventHandler public void click(InventoryClickEvent e){if(!(e.getView().getTopInventory().getHolder() instanceof Menu m))return;e.setCancelled(true);if(!(e.getWhoClicked() instanceof Player p))return;int i=e.getRawSlot()-11;if(i<0||i>=arenas.size())return;Arena a=new ArrayList<>(arenas.values()).get(i);p.closeInventory();UUID u=p.getUniqueId();if(m.target==null){if(!players.containsKey(u))tp(p,a.warp());return;}
        if(busy(u)||busy(m.target)||online(m.target)==null||reserved.containsKey(a.key())){tell(u,"Desafio indisponível.");return;}incoming.put(m.target,new Request(u,m.target,a,System.currentTimeMillis()+60_000));tell(u,"Desafio enviado por 60 segundos.");tell(m.target,p.getName()+" desafiou você em "+a.name()+". /duelaccept ou /dueldeny");}
    @EventHandler public void drag(InventoryDragEvent e){if(e.getView().getTopInventory().getHolder() instanceof Menu)e.setCancelled(true);}
    void cancel(UUID u){if(cancelLoading(u))return;if(kits.cancel(u))return;Request r=incoming.values().stream().filter(x->x.from().equals(u)).findFirst().orElse(null);if(r!=null){incoming.remove(r.to());tell(r.to(),"Desafio cancelado.");tell(u,"Desafio cancelado.");}else tell(u,"Sem desafio enviado.");}
    void accept(UUID u){Request r=incoming.remove(u);if(r==null||r.expiry()<System.currentTimeMillis()){tell(u,"Nenhum desafio válido.");return;}kits.choose(r);}
    boolean cancelLoading(UUID u){
        Request r=loadingDuels.get(u);
        if(r==null)return false;
        loadingDuels.remove(r.from(),r);loadingDuels.remove(r.to(),r);
        tell(r.from(),"Preparação do duelo cancelada.");tell(r.to(),"Preparação do duelo cancelada.");
        return true;
    }
    void start(Request r,boolean kit){
        Player a=online(r.from()),b=online(r.to());
        if(a==null||b==null||a.isDead()||b.isDead()||busy(r.from())||busy(r.to())||
           reserved.containsKey(r.arena().key())||r.expiry()<System.currentTimeMillis()){
            tell(r.from(),"Arena ou jogador indisponível.");tell(r.to(),"Arena ou jogador indisponível.");return;
        }
        loadingDuels.put(r.from(),r);loadingDuels.put(r.to(),r);
        tell(r.from(),"Carregando a arena...");tell(r.to(),"Carregando a arena...");
        try {
            java.util.concurrent.CompletableFuture.allOf(
                world.getChunkAtAsync(r.arena().a()),world.getChunkAtAsync(r.arena().b())
            ).orTimeout(15,java.util.concurrent.TimeUnit.SECONDS).whenComplete((ignored,error)->{
                if(!isEnabled())return;
                Bukkit.getScheduler().runTask(this,()->{
                    if(loadingDuels.get(r.from())!=r||loadingDuels.get(r.to())!=r)return;
                    loadingDuels.remove(r.from(),r);loadingDuels.remove(r.to(),r);
                    if(error!=null||online(r.from())!=a||online(r.to())!=b||r.expiry()<System.currentTimeMillis()){
                        tell(r.from(),"Duelo cancelado: arena ou jogador indisponível.");
                        tell(r.to(),"Duelo cancelado: arena ou jogador indisponível.");return;
                    }
                    startLoaded(r,kit);
                });
            });
        }catch(RuntimeException ex){
            cancelLoading(r.from());getLogger().warning("Falha ao carregar arena: "+ex.getMessage());
        }
    }
    void startLoaded(Request r,boolean kit){UUID u=r.to();Player a=online(r.from()),b=online(u);Arena ar=r.arena();
        if(a==null||b==null||players.containsKey(r.from())||players.containsKey(u)||reserved.containsKey(ar.key())||a.isDead()||b.isDead()){tell(u,"Arena ou jogador indisponível.");tell(r.from(),"Desafio expirou.");return;}
        for(Player p:world.getPlayers())if(ar.contains(p.getLocation())&&!p.equals(a)&&!p.equals(b)){tell(u,"Campo ocupado; tente quando estiver livre.");tell(r.from(),"Campo ocupado.");return;}
        if(kits.locked(r.from())||kits.locked(u)){tell(u,"Inventário pendente de recuperação.");return;}
        if(kit&&!kits.prepare(a,b)){tell(u,"Não foi possível guardar os inventários.");tell(r.from(),"Duelo cancelado por segurança.");return;}
        Match m=new Match(r.from(),u,ar);reserved.put(ar.key(),m);players.put(m.a,m);players.put(m.b,m);
        Location la=ar.a().clone(),lb=ar.b().clone();la.setYaw(-90);lb.setYaw(90);
        if(!tp(a,la)||!tp(b,lb)){finish(m,null,"teleporte falhou");return;}
        a.setVelocity(new org.bukkit.util.Vector());b.setVelocity(new org.bukkit.util.Vector());
        m.timer=Bukkit.getScheduler().runTaskTimer(this,new Runnable(){int n=5;public void run(){if(!reserved.containsValue(m))return;for(UUID id:List.of(m.a,m.b)){Player p=online(id);if(p==null){finish(m,m.other(id),"desconexão");return;}p.sendTitle(n>0?"§e"+n:"§aLUTEM!","",0,20,5);p.playSound(p.getLocation(),n>0?"minecraft:block.note_block.pling":"minecraft:entity.experience_orb.pickup",1f,n>0?1f:1.5f);}if(n--==0){m.frozen=false;m.timer.cancel();}}},0,20);
        m.timeout=Bukkit.getScheduler().runTaskLater(this,()->finish(m,null,"tempo limite"),20L*getConfig().getInt("max-duel-seconds",600));
    }
    void finish(Match m,UUID winner,String reason){if(reserved.get(m.arena.key())!=m)return;reserved.remove(m.arena.key());players.remove(m.a);players.remove(m.b);if(m.timer!=null)m.timer.cancel();if(m.timeout!=null)m.timeout.cancel();String result=winner==null?"Duelo encerrado":("Vencedor: "+Bukkit.getOfflinePlayer(winner).getName());for(Player spectator:world.getPlayers())if(!m.has(spectator.getUniqueId())&&Math.hypot(spectator.getLocation().getX()-m.arena.x(),spectator.getLocation().getZ()-m.arena.z())<95)tell(spectator.getUniqueId(),m.arena.name()+": "+result);for(UUID id:List.of(m.a,m.b)){tell(id,result+" ("+reason+")");Player p=online(id);if(p!=null&&!p.isDead())kits.restore(p);if(p==null||p.isDead())pendingReturn.put(id,m.arena.warp());else if(!tp(p,m.arena.warp()))pendingReturn.put(id,m.arena.warp());}}
    boolean denied(Player p,Location to){UUID u=p.getUniqueId();if(internal.contains(u))return false;Match m=players.get(u);if(m!=null&&(m.frozen||!m.arena.contains(to)))return true;Arena a=field(to);return a!=null&&reserved.containsKey(a.key())&&!reserved.get(a.key()).has(u);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void move(PlayerMoveEvent e){if(e instanceof PlayerTeleportEvent||e.getTo()==null)return;Location a=e.getFrom(),b=e.getTo();if(a.getX()==b.getX()&&a.getY()==b.getY()&&a.getZ()==b.getZ())return;Match m=players.get(e.getPlayer().getUniqueId());if(m!=null&&!m.frozen&&b.getY()<oy+0.5){m.frozen=true;e.setTo(a);Bukkit.getScheduler().runTask(this,()->finish(m,m.other(e.getPlayer().getUniqueId()),"queda da arena"));return;}if(denied(e.getPlayer(),b)){Location back=a.clone();back.setYaw(b.getYaw());back.setPitch(b.getPitch());e.setTo(back);}}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void teleport(PlayerTeleportEvent e){if(internal.contains(e.getPlayer().getUniqueId()))return;if(players.containsKey(e.getPlayer().getUniqueId())||denied(e.getPlayer(),e.getTo()))e.setCancelled(true);}
    Player attacker(Entity ent){if(ent instanceof Player p)return p;if(ent instanceof Projectile pr){ProjectileSource s=pr.getShooter();if(s instanceof Player p)return p;}if(ent instanceof Tameable t&&t.getOwner() instanceof Player p)return p;return null;}
    boolean allowed(Player source,Player victim){Arena va=field(victim.getLocation()),sa=source==null?null:field(source.getLocation());Match vm=players.get(victim.getUniqueId()),sm=source==null?null:players.get(source.getUniqueId());if(vm!=null||sm!=null)return vm!=null&&vm==sm&&!vm.frozen&&va==vm.arena&&sa==vm.arena&&!source.equals(victim);if(va==null&&sa==null)return true;return va!=null&&va==sa&&!reserved.containsKey(va.key());}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void damageBy(EntityDamageByEntityEvent e){if(e.getEntity() instanceof Player v){Player a=attacker(e.getDamager());if((a!=null||players.containsKey(v.getUniqueId()))&&!allowed(a,v))e.setCancelled(true);}}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void damage(EntityDamageEvent e){if(!(e.getEntity() instanceof Player p))return;Match m=players.get(p.getUniqueId());if(m==null)return;if(m.frozen){e.setCancelled(true);return;}if(e instanceof EntityDamageByEntityEvent by&&!allowed(attacker(by.getDamager()),p)){e.setCancelled(true);return;}if(e.getFinalDamage()>=p.getHealth()){e.setCancelled(true);Bukkit.getScheduler().runTask(this,()->finish(m,m.other(p.getUniqueId()),"vitória"));m.frozen=true;}}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void splash(PotionSplashEvent e){Player a=attacker(e.getPotion());for(LivingEntity le:e.getAffectedEntities())if(le instanceof Player p&&(players.containsKey(p.getUniqueId())||a!=null)&&!allowed(a,p))e.setIntensity(p,0);}
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void cloud(AreaEffectCloudApplyEvent e){var source=e.getEntity().getSource();Player a=source instanceof Player p?p:null;e.getAffectedEntities().removeIf(le->le instanceof Player p&&(players.containsKey(p.getUniqueId())||a!=null)&&!allowed(a,p));}
    @EventHandler public void quit(PlayerQuitEvent e){UUID u=e.getPlayer().getUniqueId();cancelLoading(u);Match m=players.get(u);if(m!=null){finish(m,m.other(u),"desconexão");pendingReturn.put(u,m.arena.warp());}incoming.values().removeIf(r->r.from().equals(u)||r.to().equals(u));}
    @EventHandler public void death(PlayerDeathEvent e){UUID u=e.getEntity().getUniqueId();Match m=players.get(u);if(m!=null)finish(m,m.other(u),"morte");}
    @EventHandler public void respawn(PlayerRespawnEvent e){Location l=pendingReturn.remove(e.getPlayer().getUniqueId());if(l!=null)e.setRespawnLocation(l);}
    @EventHandler public void join(PlayerJoinEvent e){Location l=pendingReturn.remove(e.getPlayer().getUniqueId());if(l!=null)Bukkit.getScheduler().runTask(this,()->tp(e.getPlayer(),l));else {Arena a=field(e.getPlayer().getLocation());if(a!=null&&reserved.containsKey(a.key()))Bukkit.getScheduler().runTask(this,()->tp(e.getPlayer(),a.warp()));}}
    @Override public void onDisable(){loadingDuels.clear();for(Match m:new ArrayList<>(reserved.values()))finish(m,null,"plugin desligado");}
}
