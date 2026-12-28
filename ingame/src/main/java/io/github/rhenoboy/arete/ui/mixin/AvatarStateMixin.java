package io.github.rhenoboy.arete.ui.mixin;

import io.github.rhenoboy.arete.ui.wear.Wear;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(AvatarRenderState.class)
abstract class AvatarStateMixin implements Wear.Carrier {
    @Unique
    private final Wear.Look arete$look = new Wear.Look();

    @Override
    public Wear.Look arete$look() {
        return this.arete$look;
    }
}
