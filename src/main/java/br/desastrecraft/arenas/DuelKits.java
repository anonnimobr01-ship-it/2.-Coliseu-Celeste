package br.desastrecraft.arenas;
import java.io.*;
import java.nio.file.*;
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
    private final Map<UUID,Coliseu.Request> choices=new HashMap<>();
    private final Set<UUID> selecting=new HashSet<>();
    private static final class GUI implements InventoryHolder {
        Inventory inv; public Inventory getInventory(){return inv;}
    }
    DuelKits(Coliseu p){
        this.p=p;dir=p.getDataFolder().toPath().resolve("duel-inventories");
        Bukkit.getScheduler().runTaskTimer(p,()->{
            for(var r:new ArrayList<>(choices.values()))if(r.expiry()<System.currentTimeMillis())cancel(r.from());
        },20,20);
        for(Player player:Bukkit.getOnlinePlayers())restore(player);
    }
    Path file(UUID id){return dir.resolve(id+".yml");}
    boolean locked(UUID id){return Files.exists(file(id));}
    boolean waiting(UUID id){return choices.values().stream().anyMatch(r->r.from().equals(id)||r.to().equals(id));}
    boolean cancel(UUID id){
        var r=choices.values().stream().filter(x->x.from().equals(id)||x.to().equals(id)).findFirst().orElse(null);
        if(r==null)return false;choices.remove(r.from());p.tell(r.from(),"Seleção cancelada.");p.tell(r.to(),"Seleção cancelada.");
        Player a=p.online(r.from());if(a!=null&&a.getOpenInventory().getTopInventory().getHolder() instanceof GUI)a.closeInventory();return true;
    }
    ItemStack item(Material m,String name,String... lore){ItemStack i=new ItemStack(m);ItemMeta meta=i.getItemMeta();meta.setDisplayName(name);meta.setLore(Arrays.asList(lore));i.setItemMeta(meta);return i;}
    void choose(Coliseu.Request old){
        Player a=p.online(old.from()),b=p.online(old.to());
        if(a==null||b==null||p.busy(old.from())||p.busy(old.to()))return;
        var r=new Coliseu.Request(old.from(),old.to(),old.arena(),System.currentTimeMillis()+60000);
        choices.put(r.from(),r);GUI g=new GUI();g.inv=Bukkit.createInventory(g,27,"Coliseu • Equipamentos");
        for(int i=0;i<27;i++)g.inv.setItem(i,item(Material.BLACK_STAINED_GLASS_PANE," "));
        g.inv.setItem(11,item(Material.CHEST,"§6Itens próprios","§7Use seu inventário atual."));
        g.inv.setItem(13,item(Material.DIAMOND_SWORD,"§bKit Arena","§7Equipamentos iguais e temporários.","§aInventário original guardado."));
        g.inv.setItem(15,item(Material.BARRIER,"§cCancelar","§7Encerra o desafio."));
        a.openInventory(g.inv);p.tell(r.to(),"Aguardando escolha dos equipamentos (60 segundos).");
    }
    @EventHandler(priority=EventPriority.HIGHEST) public void click(InventoryClickEvent e){
        if(!(e.getWhoClicked() instanceof Player a))return;
        if(e.getView().getTopInventory().getHolder() instanceof GUI){
            e.setCancelled(true);int slot=e.getRawSlot();if(slot!=11&&slot!=13&&slot!=15)return;
            UUID id=a.getUniqueId();if(!selecting.add(id))return;
            Bukkit.getScheduler().runTask(p,()->{try{
                var r=choices.remove(id);a.closeInventory();if(r==null)return;
                if(slot==15||r.expiry()<System.currentTimeMillis()){p.tell(r.to(),"Desafio cancelado.");return;}
                p.start(r,slot==13);
            }finally{selecting.remove(id);}});return;
        }
        if(locked(a.getUniqueId())&&(e.getView().getTopInventory().getType()!=InventoryType.CRAFTING||e.getSlotType()==InventoryType.SlotType.CRAFTING||e.getSlotType()==InventoryType.SlotType.RESULT||e.getClick()==ClickType.DROP||e.getClick()==ClickType.CONTROL_DROP||e.getClick()==ClickType.CREATIVE||e.getRawSlot()<0))e.setCancelled(true);
    }
    @EventHandler public void close(InventoryCloseEvent e){if(e.getInventory().getHolder() instanceof GUI&&!selecting.contains(e.getPlayer().getUniqueId()))cancel(e.getPlayer().getUniqueId());}
    @EventHandler public void drag(InventoryDragEvent e){if(e.getInventory().getHolder() instanceof GUI||locked(e.getWhoClicked().getUniqueId()))e.setCancelled(true);}
    boolean save(Player a)throws IOException{
        if(locked(a.getUniqueId())||!a.getItemOnCursor().getType().isAir())return false;
        Files.createDirectories(dir);YamlConfiguration y=new YamlConfiguration();
        y.set("contents",Arrays.asList(a.getInventory().getContents()));y.set("slot",a.getInventory().getHeldItemSlot());
        Path temp=Files.createTempFile(dir,"backup-",".tmp");
        try{y.save(temp.toFile());Files.move(temp,file(a.getUniqueId()),StandardCopyOption.ATOMIC_MOVE);}finally{Files.deleteIfExists(temp);}
        return true;
    }
    boolean prepare(Player a,Player b){
        if(a.getGameMode()!=GameMode.SURVIVAL||b.getGameMode()!=GameMode.SURVIVAL)return false;
        a.closeInventory();b.closeInventory();
        try{if(!save(a))return false;if(!save(b)){restore(a);return false;}equip(a);equip(b);return true;}
        catch(Exception ex){p.getLogger().severe("Falha ao preparar kit: "+ex);restore(a);restore(b);return false;}
    }
    void equip(Player a){
        var i=a.getInventory();i.clear();i.setArmorContents(new ItemStack[4]);i.setItemInOffHand(new ItemStack(Material.AIR));
        i.setItem(0,new ItemStack(Material.DIAMOND_SWORD));i.setItem(1,new ItemStack(Material.BOW));i.setItem(2,new ItemStack(Material.ARROW,32));i.setItem(3,new ItemStack(Material.GOLDEN_APPLE,3));i.setItem(4,new ItemStack(Material.COOKED_BEEF,16));
        i.setHelmet(new ItemStack(Material.DIAMOND_HELMET));i.setChestplate(new ItemStack(Material.DIAMOND_CHESTPLATE));i.setLeggings(new ItemStack(Material.DIAMOND_LEGGINGS));i.setBoots(new ItemStack(Material.DIAMOND_BOOTS));i.setItemInOffHand(new ItemStack(Material.SHIELD));i.setHeldItemSlot(0);
    }
    void restore(Player a){
        Path f=file(a.getUniqueId());if(!Files.exists(f)||a.isDead())return;
        try{
            YamlConfiguration y=new YamlConfiguration();y.load(f.toFile());List<?> list=y.getList("contents");
            if(list==null||list.size()!=a.getInventory().getContents().length)throw new IOException("Inventário incompatível");
            ItemStack[] items=new ItemStack[list.size()];for(int j=0;j<items.length;j++){Object o=list.get(j);if(o!=null&&!(o instanceof ItemStack))throw new IOException("Item inválido");items[j]=(ItemStack)o;}
            a.closeInventory();a.setItemOnCursor(new ItemStack(Material.AIR));a.getInventory().clear();a.getInventory().setContents(items);a.getInventory().setHeldItemSlot(y.getInt("slot",0));a.saveData();Files.delete(f);a.sendMessage("§aInventário original restaurado.");
        }catch(Exception ex){p.getLogger().severe("Recuperação pendente "+a.getUniqueId()+": "+ex);a.kickPlayer("Inventário protegido. Avise um administrador.");}
    }
    boolean active(Player a){return locked(a.getUniqueId());}
    @EventHandler(priority=EventPriority.LOWEST) public void join(PlayerJoinEvent e){restore(e.getPlayer());}
    @EventHandler public void quit(PlayerQuitEvent e){cancel(e.getPlayer().getUniqueId());}
    @EventHandler(priority=EventPriority.HIGHEST) public void death(PlayerDeathEvent e){if(active(e.getEntity())){e.getDrops().clear();e.setKeepInventory(true);}}
    @EventHandler public void respawn(PlayerRespawnEvent e){if(active(e.getPlayer()))Bukkit.getScheduler().runTask(p,()->restore(e.getPlayer()));}
    @EventHandler(priority=EventPriority.HIGHEST) public void drop(PlayerDropItemEvent e){if(active(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void pickup(EntityPickupItemEvent e){if(e.getEntity() instanceof Player a&&active(a))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void open(InventoryOpenEvent e){if(e.getPlayer() instanceof Player a&&active(a))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void place(BlockPlaceEvent e){if(active(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void breakBlock(BlockBreakEvent e){if(active(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void interact(PlayerInteractEntityEvent e){if(active(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void command(PlayerCommandPreprocessEvent e){if(active(e.getPlayer())&&!e.getMessage().trim().equalsIgnoreCase("/duel sair"))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void arrow(PlayerPickupArrowEvent e){if(active(e.getPlayer()))e.setCancelled(true);}
    @EventHandler(priority=EventPriority.HIGHEST) public void shoot(EntityShootBowEvent e){if(e.getEntity() instanceof Player a&&active(a)&&e.getProjectile() instanceof AbstractArrow arrow)arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);}
}
