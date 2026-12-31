package cn.qingtianxiaoyu.rhythmcmaker.scene;

import net.minecraft.block.*;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.*;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.registry.*;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.resource.featuretoggle.FeatureSet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.*;
import net.minecraft.util.TypeFilter;
import net.minecraft.util.math.*;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.*;
import net.minecraft.world.attribute.EnvironmentAttributeAccess;
import net.minecraft.world.biome.*;
import net.minecraft.world.biome.source.BiomeAccess;
import net.minecraft.world.border.WorldBorder;
import net.minecraft.world.chunk.*;
import net.minecraft.world.dimension.DimensionType;
import net.minecraft.world.event.GameEvent;
import net.minecraft.world.tick.*;
import java.util.*;
import java.util.function.Predicate;

/** Detached flat terrain for vanilla StructurePiece generation. Never delegate mutations or chunk access. */
final class StructureCanvas implements StructureWorldAccess {
    private final ServerWorld world;
    private final Random random;
    private final PalettesFactory palettes;
    private final Map<Long,Chunk> chunks=new HashMap<>();
    final Map<BlockPos,BlockState> cells=new LinkedHashMap<>();
    int ground=64;
    boolean underground;
    StructureCanvas(ServerWorld world,long seed){
        this.world=world;
        random=Random.create(seed);
        palettes=PalettesFactory.fromRegistryManager(world.getRegistryManager());
    }
    @Override public boolean setBlockState(BlockPos p,BlockState state,int flags,int depth){
        cells.put(p.toImmutable(),state);
        return true;
    }
    @Override public boolean removeBlock(BlockPos p,boolean move){return setBlockState(p,Blocks.AIR.getDefaultState(),0,0);}
    @Override public boolean breakBlock(BlockPos p,boolean drop,Entity e,int depth){return removeBlock(p,false);}
    @Override public BlockState getBlockState(BlockPos p){
        var state=cells.get(p);
        if(state!=null)return state;
        return p.getY()<ground?(underground?Blocks.STONE:Blocks.GRASS_BLOCK).getDefaultState():Blocks.AIR.getDefaultState();
    }
    @Override public boolean testBlockState(BlockPos p,Predicate<BlockState> test){return test.test(getBlockState(p));}
    @Override public boolean testFluidState(BlockPos p,Predicate<FluidState> test){return test.test(getFluidState(p));}
    @Override public FluidState getFluidState(BlockPos p){return getBlockState(p).getFluidState();}
    @Override public BlockEntity getBlockEntity(BlockPos p){return null;}
    @Override public boolean spawnEntity(Entity e){return false;}
    @Override public void spawnEntityAndPassengers(Entity e){}
    @Override public Chunk getChunk(int x,int z,ChunkStatus status,boolean create){
        return chunks.computeIfAbsent(ChunkPos.toLong(x,z),k->new ProtoChunk(new ChunkPos(x,z),UpgradeData.NO_UPGRADE_DATA,this,palettes,null));
    }
    @Override public boolean isChunkLoaded(int x,int z){return true;}
    @Override public BlockView getChunkAsView(int x,int z){return this;}
    @Override public int getTopY(Heightmap.Type type,int x,int z){return ground;}
    @Override public net.minecraft.world.chunk.light.LightingProvider getLightingProvider(){return world.getLightingProvider();}
    @Override public float getBrightness(Direction dir,boolean shade){return 1;}
    @Override public int getAmbientDarkness(){return 0;}
    @Override public BiomeAccess getBiomeAccess(){return world.getBiomeAccess();}
    @Override public RegistryEntry<Biome> getGeneratorStoredBiome(int x,int y,int z){return world.getGeneratorStoredBiome(x,y,z);}
    @Override public int getSeaLevel(){return 63;}
    @Override public boolean isClient(){return false;}
    @Override public int getBottomY(){return -64;}
    @Override public int getHeight(){return 384;}
    @Override public DimensionType getDimension(){return world.getDimension();}
    @Override public DynamicRegistryManager getRegistryManager(){return world.getRegistryManager();}
    @Override public FeatureSet getEnabledFeatures(){return world.getEnabledFeatures();}
    @Override public EnvironmentAttributeAccess getEnvironmentAttributes(){return world.getEnvironmentAttributes();}
    @Override public WorldBorder getWorldBorder(){return world.getWorldBorder();}
    @Override public WorldProperties getLevelProperties(){return world.getLevelProperties();}
    @Override public long getSeed(){return world.getSeed();}
    @Override public ServerWorld toServerWorld(){return world;}
    @Override public MinecraftServer getServer(){return world.getServer();}
    @Override public LocalDifficulty getLocalDifficulty(BlockPos pos){return new LocalDifficulty(world.getDifficulty(),0,0,0);}
    @Override public ChunkManager getChunkManager(){throw new UnsupportedOperationException("No live chunks");}
    @Override public Random getRandom(){return random;}
    @Override public long getTickOrder(){return 0;}
    @Override public QueryableTickScheduler<Block> getBlockTickScheduler(){return EmptyTickSchedulers.getClientTickScheduler();}
    @Override public QueryableTickScheduler<Fluid> getFluidTickScheduler(){return EmptyTickSchedulers.getClientTickScheduler();}
    @Override public void playSound(Entity e,BlockPos p,SoundEvent s,SoundCategory c,float v,float pitch){}
    @Override public void addParticleClient(ParticleEffect p,double x,double y,double z,double a,double b,double c){}
    @Override public void syncWorldEvent(Entity e,int code,BlockPos pos,int d){}
    @Override public void emitGameEvent(RegistryEntry<GameEvent> e,Vec3d p,GameEvent.Emitter emitter){}
    @Override public List<Entity> getOtherEntities(Entity e,Box b,Predicate<? super Entity> test){return List.of();}
    @Override public <T extends Entity> List<T> getEntitiesByType(TypeFilter<Entity,T> type,Box b,Predicate<? super T> test){return List.of();}
    @Override public List<? extends PlayerEntity> getPlayers(){return List.of();}
}
