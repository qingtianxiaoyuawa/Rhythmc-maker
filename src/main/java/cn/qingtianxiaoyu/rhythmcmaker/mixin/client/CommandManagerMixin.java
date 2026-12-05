package cn.qingtianxiaoyu.rhythmcmaker.mixin.client;

import cn.qingtianxiaoyu.rhythmcmaker.RhythmcMaker;
import com.mojang.brigadier.ParseResults;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CommandManager.class)
abstract class CommandManagerMixin {
    @Inject(method = "execute(Lcom/mojang/brigadier/ParseResults;Ljava/lang/String;)V", at = @At("HEAD"), cancellable = true)
    private void blockCommandsWhileEnteringChart(ParseResults<ServerCommandSource> parse, String command, CallbackInfo ci) {
        var player = parse.getContext().getSource().getPlayer();
        if (player == null) return;
        boolean entering = RhythmcMaker.isEnteringChart(player.getUuid());
        if (!entering && !RhythmcMaker.isSwitchingEditorTrack(player)) return;
        player.sendMessage(Text.literal(entering ? "正在预加载谱面，暂不能执行命令" : "正在切换轨道，暂不能执行命令"), false);
        ci.cancel();
    }
}
