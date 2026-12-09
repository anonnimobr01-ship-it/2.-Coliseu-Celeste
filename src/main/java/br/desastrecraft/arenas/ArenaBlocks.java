package br.desastrecraft.arenas;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;

/** Only empty cells in the PvP field may be built in. Original blocks are never registered. */
final class ArenaBlocks implements Listener {
    private final Coliseu plugin;
    private final Map<String,String> placed = new HashMap<>();
    private final Path journal;
    private boolean healthy = true;

    ArenaBlocks(Coliseu plugin) {
        this.plugin = plugin;
        journal = plugin.getDataFolder().toPath().resolve("placed-" + plugin.world.getUID() + "-" + plugin.ox + "-" + plugin.oy + "-" + plugin.oz + ".log");
        try {
            Files.createDirectories(journal.getParent());
            if (Files.exists(journal)) {
                for (String line : Files.readAllLines(journal)) {
                    String[] p = line.split(" ", 3);
                    if (p.length < 2 || !p[1].matches("-?\\d+,-?\\d+,-?\\d+")) throw new IOException("Registro inválido");
                    if (p[0].equals("+") && p.length == 3) placed.put(p[1], p[2]);
                    else if (p[0].equals("-") && p.length == 2) placed.remove(p[1]);
                    else throw new IOException("Registro inválido");
                }
            } else Files.createFile(journal);
            plugin.getLogger().info("Proteção de blocos: " + placed.size() + " registros carregados.");
        } catch (IOException | RuntimeException e) { fail(e); }
    }
    private void fail(Exception e) {
        healthy = false;
        plugin.getLogger().severe("Proteção de blocos em modo fechado: " + e);
    }
    private String key(Block b) { return b.getX()+","+b.getY()+","+b.getZ(); }
    private Coliseu.Arena field(Block b) { return plugin.field(b.getLocation()); }
    private boolean inField(Block b) { return field(b) != null; }
    private boolean inFieldOrFloor(Block b) {
        return inField(b) || (b.getY()==plugin.oy && plugin.field(b.getLocation().add(0,1,0))!=null);
    }
    private boolean permitted(Player p, Coliseu.Arena a) {
        if (!healthy || plugin.field(p.getLocation()) != a) return false;
        Coliseu.Match m = plugin.reserved.get(a.key());
        return m == null || (m.has(p.getUniqueId()) && !m.frozen);
    }
    private boolean record(String op, Block b) {
        if (!healthy) return false;
        String k = key(b), data = b.getBlockData().getAsString();
        try {
            Files.writeString(journal, op + " " + k + (op.equals("+") ? " " + data : "") + "\n", StandardOpenOption.APPEND);
            if (op.equals("+")) placed.put(k,data); else placed.remove(k);
            return true;
        } catch (IOException | RuntimeException e) { fail(e); return false; }
    }
    // Deliberately limited to ordinary, inert building blocks, plus cobwebs.
    private boolean safe(Material m) {
        String n = m.name();
        return Set.of("STONE","COBBLESTONE","MOSSY_COBBLESTONE","STONE_BRICKS","MOSSY_STONE_BRICKS","DIRT","COARSE_DIRT","OBSIDIAN","CRYING_OBSIDIAN","SANDSTONE","RED_SANDSTONE","CUT_SANDSTONE","SMOOTH_SANDSTONE","NETHERRACK","BLACKSTONE","DEEPSLATE","COBBLED_DEEPSLATE","BRICKS","NETHER_BRICKS","RED_NETHER_BRICKS","END_STONE","END_STONE_BRICKS","QUARTZ_BLOCK","CALCITE","GLASS","COBWEB","TERRACOTTA","WHITE_TERRACOTTA","BASALT","SMOOTH_BASALT","POLISHED_BASALT","POLISHED_BLACKSTONE","POLISHED_BLACKSTONE_BRICKS","TUFF","ANDESITE","DIORITE","GRANITE","POLISHED_ANDESITE","POLISHED_DIORITE","POLISHED_GRANITE").contains(n)
            || n.endsWith("_PLANKS") || n.endsWith("_WOOL") || n.endsWith("_CONCRETE") || n.endsWith("_TERRACOTTA") || n.endsWith("_STAINED_GLASS");
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void place(BlockPlaceEvent e) {
        if (e instanceof BlockMultiPlaceEvent multi) {
            if (multi.getReplacedBlockStates().stream().anyMatch(s->inFieldOrFloor(s.getBlock()))) e.setCancelled(true);
            return;
        }
        Block b=e.getBlockPlaced(); Coliseu.Arena a=field(b);
        if (a==null) return;
        if (!e.canBuild() || !permitted(e.getPlayer(),a) || !e.getBlockReplacedState().getType().isAir() || !safe(b.getType())) {
            e.setCancelled(true); e.getPlayer().sendMessage("§cSó é permitido colocar blocos de construção autorizados em espaços vazios do campo.");
        }
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void placed(BlockPlaceEvent e) {
        if (!(e instanceof BlockMultiPlaceEvent) && inField(e.getBlockPlaced()) && e.canBuild()) record("+",e.getBlockPlaced());
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void breakBlock(BlockBreakEvent e) {
        Block b=e.getBlock(); Coliseu.Arena a=field(b);
        if (a==null) return;
        if (!permitted(e.getPlayer(),a) || !Objects.equals(placed.get(key(b)),b.getBlockData().getAsString())) {
            e.setCancelled(true); e.getPlayer().sendMessage("§cEste bloco faz parte da arena ou está protegido.");
        }
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void broken(BlockBreakEvent e) { if(inField(e.getBlock())) record("-",e.getBlock()); }

    // Block indirect changes in the field and original floor. Other regions remain under WorldGuard.
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void flow(BlockFromToEvent e) { if(inFieldOrFloor(e.getBlock())||inFieldOrFloor(e.getToBlock())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void bucket(PlayerBucketEmptyEvent e) { if(inFieldOrFloor(e.getBlock())||inFieldOrFloor(e.getBlockClicked())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void bucketFill(PlayerBucketFillEvent e) { if(inFieldOrFloor(e.getBlock())||inFieldOrFloor(e.getBlockClicked())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void pistonExtend(BlockPistonExtendEvent e) { if(inFieldOrFloor(e.getBlock())||e.getBlocks().stream().anyMatch(b->inFieldOrFloor(b)||inFieldOrFloor(b.getRelative(e.getDirection())))) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void pistonRetract(BlockPistonRetractEvent e) { if(inFieldOrFloor(e.getBlock())||e.getBlocks().stream().anyMatch(b->inFieldOrFloor(b)||inFieldOrFloor(b.getRelative(e.getDirection())))) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void explode(EntityExplodeEvent e) { e.blockList().removeIf(this::inFieldOrFloor); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void explodeBlock(BlockExplodeEvent e) { e.blockList().removeIf(this::inFieldOrFloor); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void entityChange(EntityChangeBlockEvent e) { if(inFieldOrFloor(e.getBlock())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void burn(BlockBurnEvent e) { if(inFieldOrFloor(e.getBlock())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void ignite(BlockIgniteEvent e) { if(inFieldOrFloor(e.getBlock())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void spread(BlockSpreadEvent e) { if(inFieldOrFloor(e.getBlock())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void form(BlockFormEvent e) { if(inFieldOrFloor(e.getBlock())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void fade(BlockFadeEvent e) { if(inFieldOrFloor(e.getBlock())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void grow(BlockGrowEvent e) { if(inFieldOrFloor(e.getBlock())) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void fertilize(BlockFertilizeEvent e) { if(e.getBlocks().stream().anyMatch(s->inFieldOrFloor(s.getBlock()))) e.setCancelled(true); }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void interact(PlayerInteractEvent e) {
        Block b=e.getClickedBlock();
        if(b==null || !inFieldOrFloor(b) || e.getAction()!=Action.RIGHT_CLICK_BLOCK) return;
        // Block changes via tools (stripping, tilling, pathing, waxing, etc.).
        Material item=e.getMaterial(); String n=item.name();
        if(n.endsWith("_AXE")||n.endsWith("_SHOVEL")||n.endsWith("_HOE")||n.equals("HONEYCOMB")||n.equals("BONE_MEAL")||n.equals("FLINT_AND_STEEL")||n.equals("FIRE_CHARGE")||n.equals("GLOW_INK_SAC")||n.equals("INK_SAC")) e.setUseItemInHand(Event.Result.DENY);
    }
}
