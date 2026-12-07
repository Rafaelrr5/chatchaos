package io.github.rafaelrr5.chatchaos.dev.mixin;

import io.github.rafaelrr5.chatchaos.dev.ChaosDev;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Dev only: grab finished frames (world + overlay) while the killcam plays. */
@Mixin(GameRenderer.class)
abstract class DevGameRendererMixin {
	@Inject(method = "render", at = @At("TAIL"))
	private void chaosdev$afterFrame(DeltaTracker delta, boolean renderLevel, CallbackInfo ci) {
		ChaosDev.afterFrame();
	}
}
