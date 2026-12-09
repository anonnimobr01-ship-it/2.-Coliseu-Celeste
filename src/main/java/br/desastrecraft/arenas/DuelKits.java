package br.desastrecraft.arenas;
import java.io.*;
import java.nio.file.*;
import java.nio.channels.FileChannel;
import org.bukkit.command.CommandSender;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;

final class DuelKits implements Listener {
    private final Coliseu p;
    private final Path dir;
    private final KitCatalog catalog;
    private final NamespacedKey tag;
    private final Map<UUID,Set<UUID>> projectiles=new HashMap<>();
    private final Map<UUID,Coliseu.Request> choices=new HashMap<>();
    private final Set<UUID> selecting=new HashSet<>();
    private static final class GUI implements InventoryHolder {
        Inventory inv; final boolean list; final Map<Integer,String> slots=new HashMap<>(); GUI(boolean list){this.list=list;} public Inventory getInventory(){return inv;}
    }
    DuelKits(Coliseu p){
        this.p=p;dir=p.getDataFolder().toPath().resolve("duel-inventories");tag=new NamespacedKey(p,"arena-temporary");catalog=new KitCatalog(p,this);
        Bukkit.getScheduler().runTaskTimer(p,()->{
            for(var r:new ArrayList<>(choices.values()))if(r.expiry()<System.currentTimeMillis())cancel(r.from());
        },20,20);
        for(Player player:Bukkit.getOnlinePlayers())recover(player);
    }
    Path file(UUID id){return dir.resolve(id+".yml");}
    boolean locked(UUID id){return Files.exists(file(id));}
    String name(String id){return catalog.name(id);}
    boolean admin(CommandSender s,String[] a){return catalog.command(s,a);}
    boolean arenaWaiting(String key){return choices.values().stream().anyMatch(r->r.arena().key().equals(key));}
    void shutdown(){for(var r:new ArrayList<>(choices.values()))cancel(r.from());}
    List<String> backups(){try(var f=Files.list(dir)){return f.filter(x->x.toString().endsWith(".yml")).map(x->x.getFileName().toString()).toList();}catch(IOException ex){return List.of();}}
    boolean waiting(UUID id){return choices.values().stream().anyMatch(r->r.from().equals(id)||r.to().equals(id));}
    boolean cancel(UUID id){
        var r=choices.values().stream().filter(x->x.from().equals(id)||x.to().equals(id)).findFirst().orElse(null);
        if(r==null)return false;choices.remove(r.from());p.tell(r.from(),"Seleção cancelada.");p.tell(r.to(),"Seleção cancelada.");
        Player a=p.online(r.from());if(a!=null&&a.getOpenInventory().getTopInventory().getHolder() instanceof GUI)a.closeInventory();return true;
    }
    ItemStack item(Material m,String name,String... lore){ItemStack i=new ItemStack(m);ItemMeta meta=i.getItemMeta();meta.setDisplayName(name);meta.setLore(Arrays.asList(lore));i.setItemMeta(meta);return i;}
    void choose(Coliseu.Request old){
        Player a=p.online(old.from()),b=p.online(old.to());
        if(a==null||b==null||p.busy(old.from())||p.busy(old.to())||p.reserved.containsKey(old.arena().key())||arenaWaiting(old.arena().key())){p.tell(old.from(),"Arena ou jogador indisponível.");p.tell(old.to(),"Arena ou jogador indisponível.");return;}
        int seconds=Math.max(10,p.getConfig().getInt("duels.selection-seconds",60));
        var r=new Coliseu.Request(old.from(),old.to(),old.arena(),System.currentTimeMillis()+seconds*1000L);
        choices.put(r.from(),r);show(a,false,0);p.tell(r.to(),"Aguardando escolha dos equipamentos ("+seconds+" segundos).");
    }
    void show(Player a,boolean list,int page){
        GUI g=new GUI(list);g.inv=Bukkit.createInventory(g,list?54:27,list?"Coliseu • Kits de Arena":"Coliseu • Equipamentos");
        for(int i=0;i<g.inv.getSize();i++)g.inv.setItem(i,item(i%2==0?Material.BLACK_STAINED_GLASS_PANE:Material.PURPLE_STAINED_GLASS_PANE," "));
        if(!list){
            g.inv.setItem(11,item(Material.CHEST,"§6Itens próprios","§7Use seu inventário atual."));
            g.inv.setItem(13,item(Material.DIAMOND_SWORD,"§bKits de Arena","§7Equipamentos iguais e temporários.","§aInventário original guardado."));
            g.inv.setItem(15,item(Material.BARRIER,"§cCancelar","§7Encerra o desafio."));
        }else{
            var ids=catalog.ids(true);int[] slots={10,11,12,13,14,15,16,19,20,21,22,23,24,25,28,29,30,31,32,33,34};
            for(int i=0;i<slots.length&&i+page*slots.length<ids.size();i++){String id=ids.get(i+page*slots.length);g.slots.put(slots[i],id);g.inv.setItem(slots[i],catalog.icon(id));}
            g.inv.setItem(49,item(Material.ARROW,"§6Voltar"));
            if(page>0){g.slots.put(45,"@"+(page-1));g.inv.setItem(45,item(Material.ARROW,"§eAnterior"));}
            if((page+1)*slots.length<ids.size()){g.slots.put(53,"@"+(page+1));g.inv.setItem(53,item(Material.ARROW,"§ePróxima"));}
        }a.openInventory(g.inv);
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void click(InventoryClickEvent e){
        if(!(e.getWhoClicked() instanceof Player a))return;
        if(catalog.click(e,a))return;
        if(e.getView().getTopInventory().getHolder() instanceof GUI g){
            e.setCancelled(true);int slot=e.getRawSlot();String id=g.slots.get(slot);
            if(g.list?(slot!=49&&id==null):(slot!=11&&slot!=13&&slot!=15))return;
            UUID u=a.getUniqueId();if(!selecting.add(u))return;
            Bukkit.getScheduler().runTask(p,()->{try{
                var r=choices.get(u);if(r==null)return;
                if(r.expiry()<System.currentTimeMillis()){cancel(u);return;}
                a.playSound(a.getLocation(),"minecraft:ui.button.click",1f,1f);
                if(!g.list&&slot==13){show(a,true,0);return;}
                if(g.list&&slot==49){show(a,false,0);return;}
                if(g.list&&id.startsWith("@")){show(a,true,Integer.parseInt(id.substring(1)));return;}
                if(!g.list&&slot==15){cancel(u);return;}
                if(g.list&&!catalog.enabled(id)){show(a,true,0);return;}
                choices.remove(u);a.closeInventory();p.start(r,g.list?id:null);
            }finally{selecting.remove(u);}});return;
        }
        if(locked(a.getUniqueId())&&(e.getView().getTopInventory().getType()!=InventoryType.CRAFTING||e.getSlotType()==InventoryType.SlotType.CRAFTING||e.getSlotType()==InventoryType.SlotType.RESULT||e.getClick()==ClickType.DROP||e.getClick()==ClickType.CONTROL_DROP||e.getClick()==ClickType.CREATIVE||e.getRawSlot()<0))e.setCancelled(true);
    }
    @EventHandler public void close(InventoryCloseEvent e){if(e.getInventory().getHolder() instanceof GUI&&!selecting.contains(e.getPlayer().getUniqueId()))cancel(e.getPlayer().getUniqueId());}
    @EventHandler public void drag(InventoryDragEvent e){if(catalog.isMenu(e.getInventory())||e.getInventory().getHolder() instanceof GUI||locked(e.getWhoClicked().getUniqueId()))e.setCancelled(true);}
    boolean save(Player a,Location destination)throws IOException{
        if(locked(a.getUniqueId())||!a.getItemOnCursor().getType().isAir())return false;
        Files.createDirectories(dir);YamlConfiguration y=new YamlConfiguration();
        y.set("contents",Arrays.asList(a.getInventory().getContents()));y.set("slot",a.getInventory().getHeldItemSlot());
        y.set("health",a.getHealth());y.set("food",a.getFoodLevel());y.set("saturation",(double)a.getSaturation());y.set("exhaustion",(double)a.getExhaustion());y.set("level",a.getLevel());y.set("exp",(double)a.getExp());y.set("total-exp",a.getTotalExperience());y.set("effects",new ArrayList<>(a.getActivePotionEffects()));y.set("fire",a.getFireTicks());y.set("absorption",a.getAbsorptionAmount());y.set("destination",destination);
        Path temp=Files.createTempFile(dir,"backup-",".tmp");
        try{y.save(temp.toFile());try(FileChannel ch=FileChannel.open(temp,StandardOpenOption.WRITE)){ch.force(true);}Files.move(temp,file(a.getUniqueId()),StandardCopyOption.ATOMIC_MOVE);}finally{Files.deleteIfExists(temp);}
        return true;
    }
    boolean prepare(Player a,Player b,String id,Location destination){
        if(a.getGameMode()!=GameMode.SURVIVAL||b.getGameMode()!=GameMode.SURVIVAL)return false;
        try{if(!catalog.enabled(id)||!catalog.safe(catalog.contents(id)))return false;}catch(Exception ex){return false;}
        a.closeInventory();b.closeInventory();
        try{if(!save(a,destination))return false;if(!save(b,destination)){restore(a);return false;}equip(a,id);equip(b,id);return true;}
        catch(Exception ex){p.getLogger().severe("Falha ao preparar kit: "+ex);restore(a);restore(b);return false;}
    }
    void equip(Player a,String id){
        ItemStack[] items=catalog.contents(id);
        if(items.length!=a.getInventory().getContents().length)throw new IllegalStateException("Tamanho do kit inválido");
        for(int j=0;j<items.length;j++)if(items[j]!=null&&!items[j].getType().isAir()){
            ItemMeta m=items[j].getItemMeta();m.getPersistentDataContainer().set(tag,PersistentDataType.BYTE,(byte)1);items[j].setItemMeta(m);
        }
        a.getInventory().setContents(items);a.getInventory().setHeldItemSlot(0);
        for(PotionEffect e:a.getActivePotionEffects())a.removePotionEffect(e.getType());
        a.setHealth(a.getMaxHealth());a.setFoodLevel(20);a.setSaturation(5);a.setExhaustion(0);a.setFireTicks(0);a.setAbsorptionAmount(0);
        a.setLevel(0);a.setExp(0);a.setTotalExperience(0);a.saveData();
    }
    void recover(Player a){
        if(!locked(a.getUniqueId()))return;
        Location dest=YamlConfiguration.loadConfiguration(file(a.getUniqueId()).toFile()).getLocation("destination");
        restore(a);if(!locked(a.getUniqueId())&&dest!=null)Bukkit.getScheduler().runTask(p,()->{if(a.isOnline())p.tp(a,dest);});
    }
    void restore(Player a){
        Path f=file(a.getUniqueId());if(!Files.exists(f)||a.isDead())return;
        try{
            YamlConfiguration y=new YamlConfiguration();y.load(f.toFile());List<?> list=y.getList("contents");
            if(list==null||list.size()!=a.getInventory().getContents().length)throw new IOException("Inventário incompatível");
            ItemStack[] items=new ItemStack[list.size()];for(int j=0;j<items.length;j++){Object o=list.get(j);if(o!=null&&!(o instanceof ItemStack))throw new IOException("Item inválido");items[j]=(ItemStack)o;}
            a.closeInventory();a.setItemOnCursor(new ItemStack(Material.AIR));a.getInventory().clear();a.getInventory().setContents(items);a.getInventory().setHeldItemSlot(y.getInt("slot",0));
            if(y.contains("health")){
                for(PotionEffect e:a.getActivePotionEffects())a.removePotionEffect(e.getType());
                List<?> effects=y.getList("effects");if(effects!=null)for(Object effect:effects)if(effect instanceof PotionEffect pe)a.addPotionEffect(pe);
                a.setHealth(Math.max(0.1,Math.min(a.getMaxHealth(),y.getDouble("health"))));a.setFoodLevel(y.getInt("food"));a.setSaturation((float)y.getDouble("saturation"));a.setExhaustion((float)y.getDouble("exhaustion"));a.setLevel(y.getInt("level"));a.setExp((float)y.getDouble("exp"));a.setTotalExperience(y.getInt("total-exp"));a.setFireTicks(y.getInt("fire"));a.setAbsorptionAmount(y.getDouble("absorption"));
            }a.saveData();Files.delete(f);a.sendMessage("§aInventário original restaurado.");
        }catch(Exception ex){p.getLogger().severe("Recuperação pendente "+a.getUniqueId()+": "+ex);a.kickPlayer("Inventário protegido. Avise um administrador.");}
    }
    boolean active(Player a){return locked(a.getUniqueId());}
    @EventHandler(priority=EventPriority.LOWEST) public void join(PlayerJoinEvent e){recover(e.getPlayer());}
    @EventHandler public void quit(PlayerQuitEvent e){cancel(e.getPlayer().getUniqueId());}
    @EventHandler(priority=EventPriority.LOWEST) public void death(PlayerDeathEvent e){if(active(e.getEntity())){e.getDrops().clear();e.setKeepInventory(true);e.setDroppedExp(0);e.setKeepLevel(true);}}
    @EventHandler public void respawn(PlayerRespawnEvent e){if(active(e.getPlayer()))Bukkit.getScheduler().runTask(p,()->recover(e.getPlayer()));}
    @EventHandler(priority=EventPriority.HIGHEST) public void drop(PlayerDropItemEvent e){if(active(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void pickup(EntityPickupItemEvent e){if(e.getEntity() instanceof Player a&&active(a))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void open(InventoryOpenEvent e){if(e.getPlayer() instanceof Player a&&active(a))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void place(BlockPlaceEvent e){if(active(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void breakBlock(BlockBreakEvent e){if(active(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void interact(PlayerInteractEntityEvent e){if(active(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void command(PlayerCommandPreprocessEvent e){if(active(e.getPlayer())&&!e.getMessage().trim().equalsIgnoreCase("/duel sair"))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void arrow(PlayerPickupArrowEvent e){if(active(e.getPlayer()))e.setCancelled(true);}
    void cleanup(UUID id){Set<UUID> ids=projectiles.remove(id);if(ids!=null)for(UUID x:ids){Entity entity=Bukkit.getEntity(x);if(entity!=null)entity.remove();}}
    boolean tagged(ItemStack i){return i!=null&&i.hasItemMeta()&&i.getItemMeta().getPersistentDataContainer().has(tag,PersistentDataType.BYTE);}
    @EventHandler(priority=EventPriority.HIGHEST) public void spawn(ItemSpawnEvent e){if(tagged(e.getEntity().getItemStack()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void launch(ProjectileLaunchEvent e){if(e.getEntity().getShooter() instanceof Player a&&active(a)){projectiles.computeIfAbsent(a.getUniqueId(),x->new HashSet<>()).add(e.getEntity().getUniqueId());if(e.getEntity() instanceof AbstractArrow arrow)arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);}}
    @EventHandler(priority=EventPriority.HIGHEST) public void bucket(PlayerBucketEmptyEvent e){if(active(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void bucketFill(PlayerBucketFillEvent e){if(active(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void mode(PlayerGameModeChangeEvent e){if(active(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void shoot(EntityShootBowEvent e){if(e.getEntity() instanceof Player a&&active(a)&&e.getProjectile() instanceof AbstractArrow arrow)arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);}
}
