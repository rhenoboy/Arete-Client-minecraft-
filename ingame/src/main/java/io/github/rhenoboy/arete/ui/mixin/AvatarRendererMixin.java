package io.github.rhenoboy.arete.ui.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.rhenoboy.arete.ui.wear.Emote;
import io.github.rhenoboy.arete.ui.wear.Wear;
import io.github.rhenoboy.arete.ui.wear.WearLayer;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Wings, emotes and special skins on every player. */
@Mixin(AvatarRenderer.class)
abstract class AvatarRendererMixin extends LivingEntityRenderer<Avatar, AvatarRenderState, PlayerModel> {
    private AvatarRendererMixin(EntityRendererProvider.Context context, PlayerModel model, float shadow) {
        super(context, model, shadow);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void arete$wings(CallbackInfo info) {
        this.addLayer(new WearLayer(this));
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
        at = @At("TAIL"))
    private void arete$look(Avatar player, AvatarRenderState state, float partialTicks, CallbackInfo info) {
        Wear.extract(player, state);
    }

    @Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
        at = @At("TAIL"))
    private void arete$emote(AvatarRenderState state, PoseStack stack, float bodyRot, float scale, CallbackInfo info) {
        Emote.move(state, stack);
    }

    //#if 26.4
    @ModifyVariable(method = {"submitRightHand", "submitLeftHand"}, at = @At("HEAD"), argsOnly = true)
    //#else
    //$ @ModifyVariable(method = {"renderRightHand", "renderLeftHand"}, at = @At("HEAD"), argsOnly = true)
    //#endif
    private Identifier arete$hand(Identifier skin) {
        return WearLayer.hand(skin);
    }
}
