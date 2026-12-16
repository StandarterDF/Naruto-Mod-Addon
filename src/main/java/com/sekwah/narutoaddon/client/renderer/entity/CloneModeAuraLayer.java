package com.sekwah.narutoaddon.client.renderer.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sekwah.narutoaddon.client.renderer.ModeAura;
import com.sekwah.narutoaddon.client.renderer.ModeAuraLayer;
import com.sekwah.narutoaddon.entity.ShadowCloneEntity;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

/**
 * The caster's stance, drawn on their shadow clone.
 *
 * <p>A clone is a copy of the body, so it should wear what the body is wearing - the gates, a cloak,
 * sage mode. The shell itself is the same one real players get ({@link ModeAuraLayer#drawShell}), and
 * the only difference is where the answer comes from.</p>
 *
 * <p>A player's aura is worked out on the client from the capability, but that cannot work for a
 * clone: the addon's state (gate count, open stances) is synced only to the caster's own client, so a
 * viewer - and every client when the clone belongs to somebody else - has nothing to read. The server
 * therefore stamps a {@link ModeAura#codeOf code} on the clone whenever the aura beat runs
 * ({@code CloneModes#shareAura}), and this layer only unpacks it. That keeps the decision where the
 * state is, and means a clone looks the same to everyone who can see it.</p>
 */
public class CloneModeAuraLayer extends RenderLayer<ShadowCloneEntity, PlayerModel<ShadowCloneEntity>> {

    public CloneModeAuraLayer(RenderLayerParent<ShadowCloneEntity, PlayerModel<ShadowCloneEntity>> renderer) {
        super(renderer);
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                       ShadowCloneEntity clone,
                       float limbSwing, float limbSwingAmount, float partialTick,
                       float ageInTicks, float netHeadYaw, float headPitch) {
        ModeAura aura = ModeAura.fromCode(clone.getAuraCode());
        if (aura == null || !CloneRenderLod.showAura(clone)) {
            return;
        }
        ModeAuraLayer.drawShell(this.getParentModel(), poseStack, buffer, aura,
                aura.alphaAt(ageInTicks), ageInTicks, CloneRenderLod.fullAura(clone));
    }
}
