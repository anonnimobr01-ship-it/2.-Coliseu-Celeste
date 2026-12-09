package br.desastrecraft.arenas;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.potion.*;

final class KitCatalog {
    private final Coliseu p;private final DuelKits d;private final File file;private YamlConfiguration y;
    private static final class Menu implements InventoryHolder {
        Inventory inv;String id;int page;Map<Integer,String> slots=new HashMap<>();
        Menu(String id,int page){this.id=id;this.page=page;}public Inventory getInventory(){return inv;}
    }
    KitCatalog(Coliseu p,DuelKits d){this.p=p;this.d=d;file=new File(p.getDataFolder(),"kits.yml");y=YamlConfiguration.loadConfiguration(file);
        if(!file.exists()){
            preset("classico","Clássico","IRON",Material.IRON_SWORD,false);
            preset("diamante","Diamante","DIAMOND",Material.DIAMOND_SWORD,false);
            preset("netherite","Netherite","NETHERITE",Material.NETHERITE_SWORD,false);
            preset("arqueiro","Arqueiro","IRON",Material.BOW,true);
            preset("machado","Machado","IRON",Material.DIAMOND_AXE,false);
            preset("pocoes","Poções","DIAMOND",Material.DIAMOND_SWORD,false);
            preset("uhc","UHC","DIAMOND",Material.DIAMOND_SWORD,true);
            preset("personalizado","Personalizado","IRON",Material.IRON_SWORD,false);
            ItemStack[] arr=contents("pocoes");ItemStack potion=new ItemStack(Material.POTION);PotionMeta pm=(PotionMeta)potion.getItemMeta();pm.setBasePotionType(PotionType.HEALING);potion.setItemMeta(pm);arr[5]=potion;arr[6]=potion.clone();y.set("kits.pocoes.items",Arrays.asList(arr));save();
        }
    }
    String key(String id){return "kits."+id+".";}
    boolean exists(String id){return y.isConfigurationSection("kits."+id);}
    String name(String id){return y.getString(key(id)+"name",id);}
    boolean enabled(String id){return exists(id)&&y.getBoolean(key(id)+"enabled",true);}
    List<String> ids(boolean active){var c=y.getConfigurationSection("kits");if(c==null)return List.of();return c.getKeys(false).stream().filter(x->!active||enabled(x)).sorted().toList();}
    ItemStack[] contents(String id){
        List<?> list=y.getList(key(id)+"items");if(list==null||list.size()!=41)throw new IllegalStateException("Kit inválido: "+id);
        ItemStack[] arr=new ItemStack[41];for(int i=0;i<41;i++){Object x=list.get(i);if(x!=null&&!(x instanceof ItemStack))throw new IllegalStateException("Item inválido");if(x instanceof ItemStack it)arr[i]=it.clone();}return arr;
    }
    boolean safe(ItemStack[] items){for(ItemStack it:items)if(it!=null&&!it.getType().isAir()){
        String m=it.getType().name();if(d.tagged(it)||!(m.endsWith("_SWORD")||m.endsWith("_AXE")||m.endsWith("_HELMET")||m.endsWith("_CHESTPLATE")||m.endsWith("_LEGGINGS")||m.endsWith("_BOOTS")||Set.of("SHIELD","BOW","CROSSBOW","ARROW","SPECTRAL_ARROW","TIPPED_ARROW","POTION","SPLASH_POTION","GOLDEN_APPLE","COOKED_BEEF","COOKED_PORKCHOP","BREAD","CARROT","GOLDEN_CARROT").contains(m)))return false;
        }return true;}
    void preset(String id,String title,String armor,Material weapon,boolean bow){
        ItemStack[] a=new ItemStack[41];a[0]=new ItemStack(weapon);if(bow){a[1]=new ItemStack(Material.BOW);a[2]=new ItemStack(Material.ARROW,48);}a[3]=new ItemStack(Material.GOLDEN_APPLE,id.equals("uhc")?8:3);a[4]=new ItemStack(Material.COOKED_BEEF,16);
        a[36]=new ItemStack(Material.valueOf(armor+"_BOOTS"));a[37]=new ItemStack(Material.valueOf(armor+"_LEGGINGS"));a[38]=new ItemStack(Material.valueOf(armor+"_CHESTPLATE"));a[39]=new ItemStack(Material.valueOf(armor+"_HELMET"));a[40]=new ItemStack(Material.SHIELD);
        y.set(key(id)+"name",title);y.set(key(id)+"enabled",true);y.set(key(id)+"icon",weapon.name());y.set(key(id)+"description","Equipamentos temporários • gratuitos");y.set(key(id)+"items",Arrays.asList(a));
    }
    boolean save(){try{Files.createDirectories(file.toPath().getParent());Path t=Files.createTempFile(file.toPath().getParent(),"kits-",".tmp");try{y.save(t.toFile());Files.move(t,file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(t);}return true;}catch(IOException ex){p.getLogger().severe("Falha ao salvar kits: "+ex);y=YamlConfiguration.loadConfiguration(file);return false;}}
    ItemStack icon(String id){Material m=Material.matchMaterial(y.getString(key(id)+"icon","CHEST"));if(m==null||!m.isItem()||m.isAir())m=Material.CHEST;List<String> lore=new ArrayList<>();lore.add("§7"+y.getString(key(id)+"description",""));lore.add(enabled(id)?"§aAtivo":"§cDesativado");try{for(ItemStack i:contents(id))if(i!=null&&!i.getType().isAir()&&lore.size()<14)lore.add("§b"+i.getAmount()+"x §f"+i.getType().name());}catch(Exception ex){lore.add("§cKit inválido");}return d.item(m,"§6"+name(id),lore.toArray(String[]::new));}
    boolean isMenu(Inventory i){return i.getHolder() instanceof Menu;}
    void show(Player a,String id,int page){
        Menu m=new Menu(id,page);m.inv=Bukkit.createInventory(m,54,id==null?"Coliseu • Administração":"Editar • "+name(id));
        for(int i=0;i<54;i++)m.inv.setItem(i,d.item(i%2==0?Material.BLACK_STAINED_GLASS_PANE:Material.PURPLE_STAINED_GLASS_PANE," "));
        if(id==null){var list=ids(false);for(int i=0;i<45&&page*45+i<list.size();i++){String k=list.get(page*45+i);m.slots.put(i,k);m.inv.setItem(i,icon(k));}m.inv.setItem(49,d.item(Material.BOOK,"§6Backups pendentes","§7"+d.backups().size()+" registros"));m.inv.setItem(48,d.item(Material.EMERALD,"§aCriar kit","§7/arenakit criar <nome>"));if(page>0)m.inv.setItem(45,d.item(Material.ARROW,"§eAnterior"));if((page+1)*45<list.size())m.inv.setItem(53,d.item(Material.ARROW,"§ePróxima"));}
        else{ItemStack[] a1=contents(id);for(int i=0;i<41;i++)m.inv.setItem(i,a1[i]);m.inv.setItem(45,d.item(Material.ARROW,"§eVoltar"));m.inv.setItem(46,d.item(Material.CHEST,"§6Copiar inventário atual"));m.inv.setItem(47,d.item(Material.LEVER,"§bAtivar/desativar"));m.inv.setItem(48,d.item(Material.BARRIER,"§cExcluir","§7Shift + clique direito"));m.inv.setItem(49,d.item(Material.BOOK,"§eEditar metadados","§7/arenakit nome <id> <texto>","§7/arenakit descricao <id> <texto>","§7/arenakit icone <id> <material>"));m.inv.setItem(53,d.item(Material.EMERALD,"§aSalvar alterações","§7Clique no seu item para selecionar","§7Clique no espaço para copiar","§7Direito no espaço para remover"));}
        a.openInventory(m.inv);
    }
    private final Map<UUID,ItemStack> picked=new HashMap<>();
    boolean click(InventoryClickEvent e,Player a){
        if(!(e.getView().getTopInventory().getHolder() instanceof Menu m))return false;e.setCancelled(true);if(!a.hasPermission("coliseu.kits.admin")||d.locked(a.getUniqueId())||p.busy(a.getUniqueId()))return true;int i=e.getRawSlot();if(i<0)return true;
        if(m.id!=null&&i>=54){ItemStack item=e.getCurrentItem();if(item!=null&&!item.getType().isAir())picked.put(a.getUniqueId(),item.clone());return true;}
        if(m.id!=null&&i<41){if(e.isRightClick())m.inv.setItem(i,null);else{ItemStack it=picked.get(a.getUniqueId());if(it!=null)m.inv.setItem(i,it.clone());}return true;}
        Bukkit.getScheduler().runTask(p,()->{if(!a.isOnline()||!a.hasPermission("coliseu.kits.admin")||p.busy(a.getUniqueId()))return;
            if(m.id==null){if(m.slots.containsKey(i))show(a,m.slots.get(i),0);else if(i==45&&m.page>0)show(a,null,m.page-1);else if(i==53&&(m.page+1)*45<ids(false).size())show(a,null,m.page+1);else if(i==49){a.closeInventory();a.sendMessage(d.backups().toString());}else if(i==48){a.closeInventory();a.sendMessage("/arenakit criar <nome>");}}
            else if(exists(m.id)){if(i==45)show(a,null,0);else if(i==46){if(store(a,m.id,a.getInventory().getContents()))show(a,m.id,0);}else if(i==47){y.set(key(m.id)+"enabled",!enabled(m.id));save();show(a,m.id,0);}else if(i==48&&e.isShiftClick()&&e.isRightClick()){y.set("kits."+m.id,null);save();show(a,null,0);}else if(i==53){ItemStack[] arr=new ItemStack[41];for(int j=0;j<41;j++)arr[j]=m.inv.getItem(j);if(store(a,m.id,arr))show(a,m.id,0);}else if(i==49){a.closeInventory();a.sendMessage("/arenakit nome|descricao|icone <id> <valor>");}}
        });return true;
    }
    boolean store(CommandSender s,String id,ItemStack[] a){if(a.length!=41||!safe(a)){s.sendMessage("§cKit inválido: use somente equipamentos, comida e poções autorizados.");return false;}y.set(key(id)+"items",Arrays.asList(a));boolean ok=save();if(ok)p.getLogger().info(s.getName()+" salvou kit "+id);return ok;}
    boolean command(CommandSender s,String[] args){
        if(!s.hasPermission("coliseu.kits.admin")){s.sendMessage("§cSem permissão.");return true;}
        Player a=s instanceof Player player?player:null;if(a!=null&&p.busy(a.getUniqueId())){s.sendMessage("Saia do duelo primeiro.");return true;}
        String op=args.length==0?"admin":args[0].toLowerCase(Locale.ROOT),id=args.length>1?args[1].toLowerCase(Locale.ROOT):"";
        if(op.equals("admin")){if(a!=null)show(a,null,0);else s.sendMessage("Use no jogo.");return true;}
        if(op.equals("lista")){s.sendMessage(ids(false).toString());return true;}
        if(op.equals("backups")){s.sendMessage(d.backups().toString());return true;}
        if(op.equals("reload")){if(!p.players.isEmpty()){s.sendMessage("Há duelos ativos.");return true;}try{YamlConfiguration n=new YamlConfiguration();n.load(file);y=n;s.sendMessage("Kits recarregados.");}catch(Exception ex){s.sendMessage("Falha ao ler kits.");}return true;}
        if(op.equals("recuperar")){Player target=Bukkit.getPlayerExact(args.length>1?args[1]:"");if(target==null||p.players.containsKey(target.getUniqueId())||!d.locked(target.getUniqueId())||target.isDead()){s.sendMessage("Jogador offline, em duelo, morto ou sem backup.");return true;}d.recover(target);p.getLogger().info(s.getName()+" solicitou recuperação de "+target.getUniqueId());return true;}
        if(!id.matches("[a-z0-9_-]{1,32}")){s.sendMessage("Use um ID de 1 a 32 letras ASCII, números, _ ou -.");return true;}
        if(op.equals("criar")){if(exists(id)){s.sendMessage("Kit já existe.");return true;}preset(id,id,"IRON",Material.IRON_SWORD,false);y.set(key(id)+"enabled",false);save();if(a!=null)show(a,id,0);return true;}
        if(!exists(id)){s.sendMessage("Kit desconhecido.");return true;}
        switch(op){
            case "editar" -> {if(a!=null)show(a,id,0);}
            case "salvar" -> {if(a!=null)store(s,id,a.getInventory().getContents());}
            case "excluir" -> {y.set("kits."+id,null);save();}
            case "ativar","desativar" -> {y.set(key(id)+"enabled",op.equals("ativar"));save();}
            case "nome","descricao","icone" -> {if(args.length<3)return true;String v=String.join(" ",Arrays.copyOfRange(args,2,args.length));if(op.equals("icone")){Material mat=Material.matchMaterial(v);if(mat==null||!mat.isItem()||mat.isAir()){s.sendMessage("Material inválido.");return true;}v=mat.name();}y.set(key(id)+(op.equals("nome")?"name":op.equals("descricao")?"description":"icon"),v);save();}
            default -> {s.sendMessage("/arenakit admin|criar|editar|salvar|excluir|lista|recuperar|backups|reload");return true;}
        }p.getLogger().info(s.getName()+" executou "+op+" "+id);return true;
    }
}
