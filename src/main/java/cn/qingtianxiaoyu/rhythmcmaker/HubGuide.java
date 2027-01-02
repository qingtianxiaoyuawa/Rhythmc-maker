package cn.qingtianxiaoyu.rhythmcmaker;

import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.DisplayEntity;
import net.minecraft.entity.decoration.MannequinEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.storage.NbtReadView;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.ErrorReporter;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.AffineTransformation;
import net.minecraft.util.math.BlockPos;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;
import java.util.random.RandomGenerator;

/** One runtime cast per integrated server. A mannequin never borrows the player's entity UUID. */
final class HubGuide {
    private HubGuide() {}
    static final String NAME = "qingtianxiaoyu_1";
    private static final UUID GUIDE = UUID.fromString("daf99810-d87c-4d06-a363-d49921f19869");
    static final BlockPos STAND = new BlockPos(3,65,4);
    private static DisplayEntity.ItemDisplayEntity record;
    static final List<String> TIPS = List.of(
            "手持区域编辑器，左键选 A 点，右键选 B 点。空中也能选点。",
            "想把选点伸得更远？手持区域编辑器，按住 Ctrl 滚动滚轮。",
            "手持区域编辑器时，按 R 唤出鼠标。调好参数后再按 R 回到场景。",
            "用区域编辑器生成音符时，先看预览，再按 G 应用。",
            "喜欢刚摆好的节奏型？框选音符，在自定义音符配置中把它存成预设。",
            "做镜像段落时，可以先保存一段音符配置，再勾选左右镜像放置。",
            "写随机段落前，先排除想留白的格子，给下一句留出空间。",
            "起点平台改好后，播放区域的默认平台也会同步，不用再搭一遍。",
            "想试新配色？右键大厅里的黄色羊毛，复制一套经典外观再编辑。",
            "在外观工坊里，右键第九格的白色羊毛就能打开工坊菜单。",
            "同一套外观有多种尺寸。先看自动拉伸预览，再决定要更新哪些尺寸。",
            "特效编辑器里按 B 切到正式播放预览，选中带位置的事件就能在场景里拖动。",
            "想让几行文字一起运动？把它们做成复合片段，再调整整体变换。",
            "实机测试时，第五格右键重开，第九格右键退出。",
            "AUTOPLAY 自动瞄准、点击并跟随 HOLD。结束后可自由移动，DODGE 需自行闪避。",
            "TAP 要瞄准并按节奏左键点击。先找准拍子，再追求速度。",
            "LOOK 到拍时看准目标就行，留着下一次点击给 TAP。",
            "HOLD 看的是横向站位。提前移到对应位置，别只顾着转视角。",
            "遇到 DODGE 要移动身体避开，单纯移开准星是不够的。",
            "先用鼓点对齐第一拍，再跳到歌曲末尾检查，能更快发现 BPM 偏差。",
            "连续的密集音符后留一点空拍，会让下一次重拍更有力量。",
            "检查转向时，自己玩一次。能自动瞄准的路线，手动转起来未必舒服。",
            "在谱面里输入 /hub，就能回到制谱器大厅。",
            "从一小段副歌开始试写，确定手感后再铺整首歌，返工会少很多。",
            "先听低音鼓和军鼓，再决定哪些旋律值得跟。每个声部都写满，很容易没了主次。",
            "如果整首歌都早了同样的时间，先检查起始偏移，再考虑移动音符。",
            "只有某一段开始跑拍？先听那里的速度有没有变化，再检查 BPM 事件。",
            "遇到三连音，可以把每 Beat 分数调成 3 的倍数，让落点对齐网格。",
            "写好一段后，把音乐关小试一遍。节奏型本身也应该有清楚的轻重。",
            "做难度差分时，先保留乐句重心，再删掉细碎的过渡音。",
            "手持轨道编辑器时，先确认当前轨道，再修改它的移动和旋转。",
            "想让一行字渐渐出现？选中文本展示实体，为它设置入场动画。",
            "制作歌词时，别把重点词放在准星正中，留出看清下一组音符的空间。",
            "关键帧之间用缓入缓出，动作会更柔和。打点需要干脆时，可以试试线性变化。",
            "想强调一记重拍？先让画面安静一拍，变化反而会更明显。",
            "特效叠得太多时，逐层停用查看，往往比一起调参数更容易找到遮挡。",
            "在时间轴编辑器里打开帮助，就能查看当前编辑器的快捷键。",
            "文字要换颜色？特效编辑器的帮助里有 & 颜色代码表。",
            "场景预设只需要一个起点。先看预览朝向，再按 G 放置。",
            "准备搭一组重复建筑时，先做好一栋存成预设，后面就可以直接复用。",
            "夜景里也要检查红石块和深色背景的对比，别让 DODGE 藏进布景。",
            "打击音会影响听感。打开设置试听不同套装，再挑一个不会盖住鼓点的。",
            "读谱太赶时，可以在制谱器设置里增大音符出现距离，早点看到下一拍。",
            "外观工坊里可以留空。去掉几块侧墙，看看远景能不能透出来。",
            "想把自己的轨道外观分享给朋友？在外观管理里单独导出，它不会随谱面一起走。",
            "导入前先分清歌曲文件夹和单份工程文件，避免选到上一级曲库目录。",
            "发布前导出一份，再从空白项目检查音频、谱面与场景能否一起打开。",
            "看历史成绩时，比较同一段反复失误的位置，往往比盯着总分更有用。",
            "长时间制谱后休息一下。换双耳朵再听，常能发现之前忽略的错拍。"
    );
    private record Advice(int index,int tick) {}
    private static final Map<UUID,Advice> recent = new HashMap<>();
    private static final RandomGenerator RANDOM = RandomGenerator.getDefault();
    private static final List<Entity> actors = new ArrayList<>();
    private static boolean installed;

    static int nextTip(int last, RandomGenerator random) {
        if (last<0) return random.nextInt(TIPS.size());
        int pick=random.nextInt(TIPS.size()-1);
        return pick<last ? pick : pick+1;
    }

    static boolean isGuide(Entity entity) {
        return entity instanceof MannequinEntity && GUIDE.equals(entity.getUuid());
    }

    static void register() {
        AttackEntityCallback.EVENT.register((p,w,h,target,hit) ->
                isGuide(target) ? ActionResult.FAIL : ActionResult.PASS);
        UseEntityCallback.EVENT.register((p,w,h,target,hit) -> {
            if (!isGuide(target)) return ActionResult.PASS;
            if (h==Hand.MAIN_HAND && !p.isSpectator() && p instanceof ServerPlayerEntity player && actors.contains(target)
                    && RhythmcMaker.inStyleHub(player) && !Workshop.editing(player)) {
                int now=player.getEntityWorld().getServer().getTicks();
                var previous=recent.get(player.getUuid());
                if (previous==null || now-previous.tick()>=12) {
                    int pick=nextTip(previous==null ? -1 : previous.index(),RANDOM);
                    recent.put(player.getUuid(),new Advice(pick,now));
                    player.sendMessage(Text.literal("♫ "+NAME+"  ").withColor(0xffb544)
                            .append(Text.literal(TIPS.get(pick)).withColor(0xfff6dc)),false);
                }
            }
            return ActionResult.SUCCESS;
        });
    }

    static NbtCompound profile() {
        // Mojang skin snapshot for baf8ae88-2ffd-4291-9ccd-aea6fbfbbb18. Works without a session server.
        var profile=new NbtCompound();
        profile.putString("name",NAME);
        profile.putString("texture","rhythmc_maker:qingtianxiaoyu_1");
        profile.putString("model","slim");
        return profile;
    }

    private static final class Developer extends MannequinEntity {
        Developer(ServerWorld world) {
            super(EntityType.MANNEQUIN,world);
            var data=new NbtCompound();
            data.put("profile",profile());
            data.putBoolean("immovable",true);
            data.putBoolean("hide_description",true);
            readCustomData(NbtReadView.create(ErrorReporter.EMPTY,world.getRegistryManager(),data));
            setUuid(GUIDE);
            setPosition(STAND.toBottomCenterPos());
            setYaw(143); setBodyYaw(143); setHeadYaw(143);
            setNoGravity(true);
            setInvulnerable(true);
        }
        @Override public boolean isPushable() { return false; }
        @Override public boolean shouldSave() { return false; }
    }

    private static DisplayEntity.ItemDisplayEntity artwork(ServerWorld world,String model,double y,double z,float w,float h) {
        var display=new DisplayEntity.ItemDisplayEntity(EntityType.ITEM_DISPLAY,world) {
            @Override public boolean shouldSave() { return false; }
        };
        var art=new ItemStack(Items.PAPER);
        art.set(DataComponentTypes.ITEM_MODEL,Identifier.of("rhythmc_maker",model));
        display.setItemStack(art);
        display.setPosition(.5,y,z);
        display.setTransformation(transform(0,w,h));
        return display;
    }

    private static AffineTransformation transform(float angle,float width,float height) {
        return new AffineTransformation(new Vector3f(),new Quaternionf().rotateZ(angle),
                new Vector3f(width,height,1),new Quaternionf());
    }

    private static DisplayEntity.TextDisplayEntity nameplate(ServerWorld world) {
        var display=new DisplayEntity.TextDisplayEntity(EntityType.TEXT_DISPLAY,world) {
            @Override public boolean shouldSave() { return false; }
        };
        display.setText(Text.literal(NAME).withColor(0xffffff));
        display.setLineWidth(180);
        display.setDisplayFlags((byte)0);
        display.setBackground(0x88131e33);
        display.setBillboardMode(DisplayEntity.BillboardMode.CENTER);
        display.setPosition(STAND.toBottomCenterPos().add(0,2.08,0));
        display.setTransformation(transform(0,.92f,.92f));
        return display;
    }

    static boolean start(ServerWorld world) {
        installed=HubStage.install(world);
        return installed;
    }

    static void tick(ServerWorld world) {
        if (!installed) return;
        int tick=world.getServer().getTicks();
        if (tick%4==0 && record!=null && !record.isRemoved()) {
            record.setInterpolationDuration(4);
            record.setStartInterpolation(0);
            record.setTransformation(transform((tick%1440)*(float)(Math.PI/720),12.6f,12.6f));
        }
        if (tick%20!=0) return;
        if (world.getPlayers().stream().noneMatch(p->p.squaredDistanceTo(.5,65,.5)<48*48)) {
            clear();
            return;
        }
        boolean room=world.getBlockState(STAND).isAir() && world.getBlockState(STAND.up()).isAir();
        if (actors.size()==(room ? 5 : 3) && actors.stream().noneMatch(Entity::isRemoved)) return;
        clear();

        record=artwork(world,"vinyl",71,19,12.6f,12.6f);
        actors.add(artwork(world,"orbit",71,19.3,18,18));
        actors.add(record);
        actors.add(artwork(world,"wordmark",70.25,16.5,11.6f,2.9f));
        if (room) {
            actors.add(new Developer(world));
            actors.add(nameplate(world));
        }
        for (var actor:actors) if (!world.spawnEntity(actor)) { clear(); break; }
    }

    private static void clear() {
        actors.forEach(Entity::discard);
        actors.clear();
        record=null;
    }
    static void stop() {
        clear();
        recent.clear();
        installed=false;
    }
}
